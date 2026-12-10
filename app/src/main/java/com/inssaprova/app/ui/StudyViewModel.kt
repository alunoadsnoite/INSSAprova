package com.inssaprova.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.datastore.preferences.core.edit
import com.inssaprova.app.confidenceReviewGrade
import com.inssaprova.app.ThemeMode
import com.inssaprova.app.themePreferences
import com.inssaprova.app.themeModeKey
import kotlinx.coroutines.Dispatchers
import java.io.IOException
import com.inssaprova.app.Discipline
import com.inssaprova.app.disciplineFor
import com.inssaprova.app.data.BASIC_ITEMS
import com.inssaprova.app.data.SPECIFIC_ITEMS
import com.inssaprova.app.data.Attempt
import com.inssaprova.app.data.Question
import com.inssaprova.app.data.RANDOM_QUESTION_TITLE
import com.inssaprova.app.data.StudyRepository
import com.inssaprova.app.data.StudySession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal const val DAY_MILLIS = 86_400_000L

private data class ReviewState(
    val repetitions: Int = 0,
    val interval: Int = 1,
    val ease: Double = 2.5,
    val due: Long = 0,
)

internal fun reviewSchedule(attempts: List<Attempt>): Map<Int, Long> {
    val states = mutableMapOf<Int, ReviewState>()
    for (attempt in attempts.asReversed()) {
        val previous = states[attempt.questionId] ?: ReviewState()
        // With binary feedback, map correct to SM-2 grade 5 and wrong to grade 2.
        val grade = confidenceReviewGrade(attempt.correct, attempt.confidence)
        val gap = 5 - grade
        val ease = (previous.ease + 0.1 - gap * (0.08 + gap * 0.02)).coerceAtLeast(1.3)
        val repetitions = if (grade >= 4) previous.repetitions + 1 else 0
        val scheduled = when (repetitions) {
            0, 1 -> 1
            2 -> 6
            else -> (previous.interval * previous.ease).roundToInt().coerceAtMost(365)
        }
        // Acerto com dúvida é conhecimento instável: volta em no máximo 3 dias,
        // mesmo que o SM-2 já tivesse espaçado a questão.
        val days = if (grade == 4) scheduled.coerceAtMost(3) else scheduled
        states[attempt.questionId] = ReviewState(repetitions, days, ease, attempt.createdAt + days * DAY_MILLIS)
    }
    return states.mapValues { it.value.due }
}

class StudyViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = StudyRepository(app)
    internal val catalog = repository.questions.map(::QuestionCatalog).flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, QuestionCatalog(emptyList()))
    val attempts = repository.attempts.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    internal val studyAttempts = combine(catalog, attempts) { currentCatalog, history ->
        currentCatalog.combineHistory(history)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    internal val schedule = studyAttempts.map(::reviewSchedule).flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
    private val settings = app.themePreferences
    internal val themeMode = settings.data
        .map { ThemeMode.fromStored(it[themeModeKey]) }
        .catch { error -> if (error is IOException) emit(ThemeMode.SYSTEM) else throw error }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ThemeMode.SYSTEM)

    val session = repository.session.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val _status = MutableStateFlow<String?>(null)
    val status = _status.asStateFlow()

    init { runOperation { repository.initialize() } }

    internal fun checkQuestionBank() = runOperation {
        repository.checkQuestionBank(force = false)
    }

    internal fun setTheme(theme: ThemeMode) = runOperation {
        settings.edit { it[themeModeKey] = theme.name }
    }

    fun start(
        title: String, pool: List<Question>, size: Int, minutes: Int?, correct: Int, wrong: Int,
        replace: Boolean, ordered: Boolean = false, fullExam: Boolean = false,
    ) = runOperation {
        val selected = when {
            fullExam -> {
                val (specific, basic) = pool.partition { disciplineFor(it.subject) == Discipline.PREVIDENCIARIO }
                val grouped = basic.groupBy { disciplineFor(it.subject) }
                // Include each available basic discipline, then fill any remaining slots from the basic pool.
                val quota = BASIC_ITEMS / grouped.size.coerceAtLeast(1)
                val assigned = grouped.values.flatMap { it.shuffled().take(quota) }
                val assignedIds = assigned.mapTo(hashSetOf()) { it.id }
                val basics = assigned + basic.filterNot { it.id in assignedIds }
                    .shuffled().take(BASIC_ITEMS - assigned.size)
                basics.shuffled() + specific.shuffled().take(SPECIFIC_ITEMS)
            }
            ordered -> pool
            else -> pool.shuffled()
        }
        val questions = selected.take(size)
        val penalty = if (minutes != null && questions.any { it.options != listOf("Certo", "Errado") }) 0 else wrong
        repository.start(title, questions.map { it.id }, minutes, correct, penalty, replace, fullExam = fullExam)
    }

    private var randomPoolIds: Set<Int>? = null

    fun nextRandomQuestion(pool: List<Question>, previous: StudySession?) =
        startRandomQuestion(randomPoolIds?.let { ids -> pool.filter { it.id in ids } } ?: pool, previous)

    fun startRandomQuestion(pool: List<Question>, previous: StudySession?, replace: Boolean = false) =
        runOperation {
            val previousId = previous?.takeIf { it.isRandomQuestion }?.questionIds()?.singleOrNull()
            val candidates = if (pool.size > 1) pool.filter { it.id != previousId } else pool
            val question = candidates.randomOrNull() ?: return@runOperation
            randomPoolIds = pool.mapTo(mutableSetOf()) { it.id }
            repository.start(
                RANDOM_QUESTION_TITLE, listOf(question.id), null, 1, -1, replace,
                expectedRunId = previous?.runId,
            )
        }

    internal fun reviewExamErrors(session: StudySession) = runOperation {
        repository.startExamErrorReview(session.runId)
    }

    fun choose(s: StudySession, question: Question, index: Int?, durationMillis: Long? = null, confidence: Int? = null) =
        runOperation { repository.choose(s.runId, s.position, question, index, durationMillis, confidence) }

    fun move(s: StudySession, to: Int) = runOperation { repository.move(s.runId, s.position, to) }
    fun setFlag(s: StudySession, marked: Boolean) =
        runOperation { repository.setFlag(s.runId, s.position, marked) }

    fun complete(s: StudySession, confidences: Map<Int, Int> = emptyMap()) = runOperation {
        repository.complete(s.runId, confidences)
        repository.applyDeferredQuestionBank()
    }
    fun expire(s: StudySession, confidences: Map<Int, Int> = emptyMap()) = runOperation {
        repository.expire(s.runId, confidences)
        repository.applyDeferredQuestionBank()
    }

    internal suspend fun exportHistory(uri: android.net.Uri) = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val app = getApplication<Application>()
        val root = org.json.JSONObject(repository.exportHistory())
        val preferences = org.json.JSONObject()
            .put("theme", ThemeMode.fromStored(settings.data.first()[themeModeKey]).name)
            .put("effects", app.getSharedPreferences("study_effects", 0).getString("mode", "balanced"))
            .put("dailyGoal", app.getSharedPreferences("study_missions", 0).getInt("daily_goal", 10))
            .put("examDate", app.getSharedPreferences("study_planning", 0).getLong("exam_date", 0L))
            .put("pomodoroDuration", app.getSharedPreferences("study_pomodoro", 0).getInt("duration", 25))
        preferences.put("appFont", app.getSharedPreferences("study_fonts", 0).getInt("app", 100))
        preferences.put("questionFont", app.getSharedPreferences("study_fonts", 0).getInt("question", 100))
        root.put("preferences", preferences)
        BackupPreferences.addTo(root, app)
        val raw = root.toString()
        require(raw.length <= 32_000_000)
        val resolver = getApplication<Application>().contentResolver
        requireNotNull(resolver.openOutputStream(uri, "wt")).bufferedWriter(Charsets.UTF_8).use { it.write(raw) }
    }

    internal suspend fun readHistory(uri: android.net.Uri): Pair<String, Int> = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val resolver = getApplication<Application>().contentResolver
        val raw = requireNotNull(resolver.openInputStream(uri)).bufferedReader(Charsets.UTF_8).use { reader ->
            val result = StringBuilder()
            val buffer = CharArray(8192)
            while (true) {
                val count = reader.read(buffer)
                if (count < 0) break
                require(result.length + count <= 32_000_000)
                result.append(buffer, 0, count)
            }
            result.toString()
        }
        val root = org.json.JSONObject(raw)
        validatedPreferences(root)
        BackupPreferences.from(root)
        raw to repository.validateHistory(raw)
    }

    private fun validatedPreferences(root: org.json.JSONObject): org.json.JSONObject? {
        if (!root.has("preferences")) return null
        val p = root.getJSONObject("preferences")
        require(ThemeMode.entries.any { it.name == p.getString("theme") })
        require(p.getString("effects") in listOf("focus", "balanced", "full"))
        require(p.getInt("dailyGoal") > 0)
        require(p.getLong("examDate") in 0L..100_000L)
        require(p.getInt("pomodoroDuration") in 5..60)
        require(p.optInt("appFont", 100) in 85..150)
        require(p.optInt("questionFont", 100) in 85..180)
        return p
    }

    internal suspend fun restoreHistory(raw: String) = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val root = org.json.JSONObject(raw)
        val p = validatedPreferences(root)
        val extraPreferences = BackupPreferences.from(root)
        check(
            com.inssaprova.app.StudyAccount.linkedUid(
                getApplication<Application>()
            ) == null
        ) {
            "A restauração está temporariamente indisponível para históricos vinculados."
        }

        repository.restoreHistory(raw)
        val app = getApplication<Application>()
        app.getSharedPreferences("study_session_xp", 0).edit().clear().apply()
        extraPreferences.restore(app)
        if (p != null) {
            val fonts = app.getSharedPreferences("study_fonts", 0).edit()
            if (p.has("appFont")) fonts.putInt("app", p.getInt("appFont"))
            if (p.has("questionFont")) fonts.putInt("question", p.getInt("questionFont"))
            fonts.apply()
            settings.edit { it[themeModeKey] = p.getString("theme") }
            app.getSharedPreferences("study_effects", 0).edit().putString("mode", p.getString("effects")).apply()
            app.getSharedPreferences("study_missions", 0).edit().putInt("daily_goal", p.getInt("dailyGoal")).apply()
            app.getSharedPreferences("study_planning", 0).edit().putLong("exam_date", p.getLong("examDate")).apply()
            app.getSharedPreferences("study_pomodoro", 0).edit().putInt("duration", p.getInt("pomodoroDuration")).putLong("remaining", p.getInt("pomodoroDuration") * 60L).putLong("deadline", 0L).apply()
        }
    }

    private fun runOperation(action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
                _status.value = null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _status.value = "Não foi possível salvar ou carregar o estudo. Tente novamente."
            }
        }
    }
}
