package com.inssaprova.app.data

import android.content.Context
import android.util.JsonReader
import com.inssaprova.app.BuildConfig
import androidx.room.withTransaction
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

class StudyRepository(private val context: Context) {
    private val db = StudyDatabase.get(context)
    private val dao = db.dao()
    val questions = dao.questions()
    val attempts = dao.attempts()
    val session = dao.session()

    suspend fun exportHistory(): String = withContext(Dispatchers.IO) {
        db.withTransaction {
            val entries = JSONArray()
            dao.backupAttempts().forEach { attempt ->
                entries.put(org.json.JSONObject()
                    .put("id", attempt.id)
                    .put("questionId", attempt.questionId)
                    .put("selectedIndex", attempt.selectedIndex)
                    .put("correct", attempt.correct)
                    .put("createdAt", attempt.createdAt)
                    .put("durationMillis", attempt.durationMillis ?: org.json.JSONObject.NULL)
                    .put("confidence", attempt.confidence ?: org.json.JSONObject.NULL))
            }
            org.json.JSONObject()
                .put("format", "INSSAprova-history")
                .put("version", 1)
                .put("exportedAt", System.currentTimeMillis())
                .put("attempts", entries)
                .toString()
        }
    }

    private fun parseHistory(raw: String): List<Attempt> {
        require(raw.length <= 32_000_000)
        val root = org.json.JSONObject(raw)
        require(root.getString("format") == "INSSAprova-history")
        require(root.getInt("version") == 1)
        val entries = root.getJSONArray("attempts")
        require(entries.length() <= 200_000)
        val ids = hashSetOf<Long>()
        return List(entries.length()) { index ->
            val item = entries.getJSONObject(index)
            Attempt(
                id = item.getLong("id"),
                questionId = item.getInt("questionId"),
                selectedIndex = item.getInt("selectedIndex"),
                correct = item.getBoolean("correct"),
                createdAt = item.getLong("createdAt"),
                durationMillis = if (item.isNull("durationMillis")) null
                    else item.getLong("durationMillis").also { require(it >= 0L) },
                confidence = if (item.isNull("confidence")) null
                    else item.getInt("confidence").also { require(it in 1..3) },
            ).also {
                require(it.id > 0 && ids.add(it.id))
                require(it.questionId > 0 && it.selectedIndex >= 0 && it.createdAt > 0)
            }
        }
    }

    suspend fun validateHistory(raw: String): Int = withContext(Dispatchers.IO) {
        val attempts = parseHistory(raw)
        db.withTransaction {
            val questions = attempts.map { it.questionId }.distinct().chunked(500)
                .flatMap { dao.findQuestions(it) }.associateBy { it.id }
            attempts.forEach { attempt ->
                val question = requireNotNull(questions[attempt.questionId])
                require(attempt.selectedIndex in question.options.indices)
            }
        }
        attempts.size
    }

    suspend fun restoreHistory(raw: String) = withContext(Dispatchers.IO) {
        val attempts = parseHistory(raw)
        db.withTransaction {
            validateHistory(raw)
            require(dao.loadSession()?.finished != false) { "Finalize a sessão atual antes de restaurar." }
            dao.clearAttempts()
            dao.clearSession()
            attempts.chunked(500).forEach { dao.addAttempts(it) }
        }
    }

    suspend fun initialize() = withContext(Dispatchers.IO) {
        db.withTransaction {
            if (dao.bankVersion() == BuildConfig.VERSION_CODE) return@withTransaction
            val aliases = context.assets.open("question-aliases.json").bufferedReader()
                .use { readQuestionAliases(it.readText()) }
            val targetIds = aliases.mapTo(hashSetOf()) { it.targetId }
            val targets = mutableMapOf<Int, Question>()
            dao.archiveBank()
            JsonReader(context.assets.open("questions.json").bufferedReader()).use { reader ->
                reader.beginArray()
                val batch = ArrayList<Question>(200)
                while (reader.hasNext()) {
                    batch.add(reader.readQuestion())
                    if (batch.size == 200) {
                        seedActiveQuestions(batch, targetIds, targets)
                        batch.clear()
                    }
                }
                reader.endArray()
                if (batch.isNotEmpty()) seedActiveQuestions(batch, targetIds, targets)
            }
            val legacyRows = aliases.map { it.restore(targets.getValue(it.targetId)) }
            val existing = dao.findQuestions(legacyRows.map { it.id }).associateBy { it.id }
            dao.seed(legacyRows.filter { row ->
                existing[row.id]?.let(row::hasSameContent) != false
            })
            dao.saveBankVersion(QuestionBank(version = BuildConfig.VERSION_CODE))
        }
    }

    private suspend fun seedActiveQuestions(
        batch: List<Question>,
        targetIds: Set<Int>,
        targets: MutableMap<Int, Question>,
    ) {
        val existing = dao.findQuestions(batch.flatMap { listOf(it.id, it.alternateBankId) })
            .associateBy { it.id }
        val compatible = batch.map { question ->
            question.withCompatibleId(existing).also {
                if (question.id in targetIds) targets[question.id] = it
            }
        }
        dao.seed(compatible)
    }

    suspend fun start(title: String, ids: List<Int>, minutes: Int?, correct: Int, wrong: Int, replace: Boolean,
        expectedRunId: String? = null,
        fullExam: Boolean = false,
    ) =
        db.withTransaction {
            require(ids.distinct().size == ids.size)
            if (fullExam) {
                require(ids.size == FULL_EXAM_ITEMS && minutes == FULL_EXAM_MINUTES && correct == 1 && wrong == -1)
            } else {
                require(ids.size in 1..40)
            }
            val previous = dao.loadSession()
            if (expectedRunId != null && previous?.runId != expectedRunId) return@withTransaction
            if (previous != null && !previous.finished) {
                if (isExpired(previous)) finish(previous)
                else if (!replace) return@withTransaction
            }
            dao.saveSession(
                StudySession(
                    runId = UUID.randomUUID().toString(), title = title,
                    questionOrder = JSONArray(ids).toString(),
                    choices = JSONArray(List(ids.size) { null }).toString(),
                    deadlineMillis = minutes?.let { System.currentTimeMillis() + it * 60_000L },
                    correctPoints = correct, wrongPoints = wrong,
                    basicItems = if (fullExam) BASIC_ITEMS else 0,
                )
            )
        }

    suspend fun choose(runId: String, position: Int, question: Question, index: Int?, durationMillis: Long? = null, confidence: Int? = null) = db.withTransaction {
        val current = active(runId) ?: return@withTransaction
        val ids = current.questionIds()
        if (position != current.position || ids.getOrNull(position) != question.id) return@withTransaction
        val answers = current.answers().toMutableList()
        if (!current.isExam && (index == null || answers[position] != null)) return@withTransaction
        if (index != null && index !in question.options.indices) return@withTransaction
        answers[position] = index
        dao.saveSession(current.copy(
            choices = JSONArray(answers).toString(),
            finished = current.isRandomQuestion,
        ))
        if (!current.isExam && index != null) dao.addAttempts(listOf(question.attempt(index, durationMillis, confidence)))
    }

    suspend fun move(runId: String, from: Int, to: Int) = db.withTransaction {
        val current = active(runId) ?: return@withTransaction
        if (current.position != from || to !in current.questionIds().indices) return@withTransaction
        if (!current.isExam) {
            val answers = current.answers()
            val canGoBack = to == from - 1 && answers[to] != null
            val canGoForward = to == from + 1 && answers[from] != null
            if (!canGoBack && !canGoForward) return@withTransaction
        }
        dao.saveSession(current.copy(position = to))
    }

    suspend fun setFlag(runId: String, position: Int, marked: Boolean) = db.withTransaction {
        val current = active(runId) ?: return@withTransaction
        if (!current.isExam || position !in current.questionIds().indices) return@withTransaction
        val flags = current.flags()
        if (marked) flags.add(position) else flags.remove(position)
        dao.saveSession(current.copy(flaggedPositions = JSONArray(flags.toList()).toString()))
    }

    suspend fun complete(runId: String) = db.withTransaction {
        val current = active(runId) ?: return@withTransaction
        if (!current.isExam && current.answers().any { it == null }) return@withTransaction
        finish(current)
    }

    suspend fun expire(runId: String) = db.withTransaction {
        val current = dao.loadSession() ?: return@withTransaction
        if (current.runId == runId && !current.finished && isExpired(current)) finish(current)
    }

    private suspend fun active(runId: String): StudySession? {
        val current = dao.loadSession() ?: return null
        if (current.runId != runId || current.finished) return null
        if (isExpired(current)) {
            finish(current)
            return null
        }
        return current
    }

    private suspend fun finish(current: StudySession) {
        if (current.isExam) {
            val ids = current.questionIds()
            val byId = dao.findQuestions(ids).associateBy { it.id }
            dao.addAttempts(current.answers().mapIndexedNotNull { i, index ->
                index?.let { byId.getValue(ids[i]).attempt(it) }
            })
        }
        dao.saveSession(current.copy(finished = true))
    }

    private fun isExpired(session: StudySession) =
        session.deadlineMillis?.let { System.currentTimeMillis() >= it } ?: false

    private fun Question.attempt(index: Int, durationMillis: Long? = null, confidence: Int? = null) =
        Attempt(questionId = id, selectedIndex = index, correct = index == correctIndex, durationMillis = durationMillis?.coerceAtLeast(0L), confidence = confidence?.takeIf { it in 1..3 })
}
