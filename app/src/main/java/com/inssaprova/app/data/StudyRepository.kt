package com.inssaprova.app.data

import android.content.Context
import android.util.JsonReader
import com.google.firebase.auth.FirebaseAuth
import com.inssaprova.app.BuildConfig
import androidx.room.withTransaction
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class StudyRepository(private val context: Context) {
    private val db = StudyDatabase.get(context)
    private val dao = db.dao()
    val questions = dao.questions()
    val attempts = dao.attempts()
    val session = dao.session()
    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var webSyncJob: Job? = null

    /**
     * Agenda a sincronização com o documento de progresso do site
     * (`users/{uid}/progress/state`), com debounce: respostas seguidas
     * viram uma rodada só. Offline ou sem login vinculado, não faz nada —
     * a próxima rodada refaz o merge sem perda.
     */
    internal fun scheduleWebProgressSync(debounceMillis: Long = 5_000L) {
        // Sem Firebase inicializado (ex.: testes) ou sem login vinculado,
        // a sincronização simplesmente não agenda — nada se perde.
        if (runCatching { com.inssaprova.app.StudyAccount.canSynchronize(context) }
                .getOrDefault(false) != true
        ) return
        runCatching { WebProgressSyncService(context).noteLocalChange() }
        webSyncJob?.cancel()
        webSyncJob = syncScope.launch {
            delay(debounceMillis)
            runCatching { WebProgressSyncService(context).synchronize() }
                .onFailure {
                    android.util.Log.w("WebProgressSync", "Sync com o site adiado.", it)
                }
        }
    }

    suspend fun exportHistory(): String = withContext(Dispatchers.IO) {
        db.withTransaction {
            val entries = JSONArray()
            dao.backupAttempts().forEach { attempt ->
                entries.put(JSONObject()
                    .put("id", attempt.id)
                    .put("syncId", attempt.syncId)
                    .put("questionId", attempt.questionId)
                    .put("selectedIndex", attempt.selectedIndex)
                    .put("correct", attempt.correct)
                    .put("createdAt", attempt.createdAt)
                    .put("durationMillis", attempt.durationMillis ?: JSONObject.NULL)
                    .put("confidence", attempt.confidence ?: JSONObject.NULL)
                    .put("questionCorrectIndex", attempt.questionCorrectIndex ?: JSONObject.NULL))
            }
            JSONObject()
                .put("format", "INSSAprova-history")
                .put("version", 3)
                .put("session", dao.loadSession()?.toBackupJson() ?: JSONObject.NULL)
                .put("exportedAt", System.currentTimeMillis())
                .put("attempts", entries)
                .toString()
        }
    }

    private data class HistoryBackup(val attempts: List<Attempt>, val session: StudySession?)

    private fun parseHistory(raw: String): HistoryBackup {
        require(raw.length <= 32_000_000)
        val root = JSONObject(raw)
        require(root.getString("format") == "INSSAprova-history")
        val version = root.getInt("version")
        require(version in 1..3)
        val entries = root.getJSONArray("attempts")
        require(entries.length() <= 200_000)
        val ids = hashSetOf<Long>()
        val syncIds = hashSetOf<String>()
        val attempts = List(entries.length()) { index ->
            val item = entries.getJSONObject(index)
            Attempt(
                id = item.getLong("id"),
                syncId = if (version >= 3) {
                    item.getString("syncId").also {
                        require(it.matches(Regex("^[a-f0-9-]{32,36}$")))
                    }
                } else UUID.randomUUID().toString(),
                questionId = item.getInt("questionId"),
                selectedIndex = item.getInt("selectedIndex"),
                correct = item.getBoolean("correct"),
                createdAt = item.getLong("createdAt"),
                durationMillis = if (item.isNull("durationMillis")) null
                    else item.getLong("durationMillis").also { require(it >= 0L) },
                confidence = if (item.isNull("confidence")) null
                    else item.getInt("confidence").also { require(it in 1..3) },
                questionCorrectIndex = if (item.isNull("questionCorrectIndex")) null
                    else item.getInt("questionCorrectIndex").also { require(it in 0..9) },
            ).also {
                require(it.id > 0 && ids.add(it.id))
                require(syncIds.add(it.syncId))
                require(it.questionId > 0 && it.selectedIndex >= 0 && it.createdAt > 0)
            }
        }
        val session = if (version >= 2 && !root.isNull("session")) {
            sessionFromBackup(root.getJSONObject("session"))
        } else null
        return HistoryBackup(attempts, session)
    }

    private suspend fun validateBackup(backup: HistoryBackup) {
        val sessionIds = backup.session?.questionIds().orEmpty()
        val questions = (backup.attempts.map { it.questionId } + sessionIds).distinct().chunked(500)
            .flatMap { dao.findQuestions(it) }.associateBy { it.id }
        backup.attempts.forEach { attempt ->
            require(attempt.selectedIndex in requireNotNull(questions[attempt.questionId]).options.indices)
        }
        sessionIds.zip(backup.session?.answers().orEmpty()).forEach { (id, answer) ->
            val question = requireNotNull(questions[id])
            require(answer == null || answer in question.options.indices)
        }
    }

    suspend fun validateHistory(raw: String): Int = withContext(Dispatchers.IO) {
        val backup = parseHistory(raw)
        db.withTransaction { validateBackup(backup) }
        backup.attempts.size
    }

    suspend fun restoreHistory(raw: String) = withContext(Dispatchers.IO) {
        val backup = parseHistory(raw)
        db.withTransaction {
            validateBackup(backup)
            require(dao.loadSession()?.finished != false) { "Finalize a sessão atual antes de restaurar." }
            dao.clearAttempts()
            dao.clearSession()
            backup.attempts.chunked(500).forEach { dao.addAttempts(it) }
            backup.session?.let { dao.saveSession(it) }
        }
    }

    suspend fun initialize() =
        withContext(Dispatchers.IO) {
            QuestionSyncStatusStore.publish(
                QuestionSyncStatusStore.fromState(dao.syncState())
            )
            QuestionBankSyncScheduler.ensurePeriodic(context)

            val hadBank = dao.bankVersion() != null
            try {
                checkQuestionBank(force = false)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!hadBank) throw e
                android.util.Log.w(
                    "QuestionSync",
                    "Mantendo banco local.",
                    e
                )
            }
            // Progresso do site entra na abertura (sem travar a UI).
            scheduleWebProgressSync(debounceMillis = 0L)
        }

    internal suspend fun checkQuestionBank(force: Boolean = false, manual: Boolean = false): QuestionSyncResult =
        withContext(Dispatchers.IO) {
            val access = com.inssaprova.app.CommercialAccessService(context).verify(
                force = false,
            )
            val result = if (access != com.inssaprova.app.CommercialAccess.AUTHORIZED) {
                QuestionSyncResult(QuestionSyncOutcome.SKIPPED)
            } else {
                questionBankSyncEngine(context).sync(
                    force = force || manual,
                    manual = manual,
                ).also { outcome ->
                    if (outcome.outcome == QuestionSyncOutcome.FAILED && outcome.transient) {
                        QuestionBankSyncScheduler.enqueueRetry(context)
                    }
                }
            }
            result
        }

    suspend fun synchronizeQuestionBank(manual: Boolean = true): Int =
        withContext(Dispatchers.IO) {
            checkQuestionBank(force = manual, manual = manual)
            dao.syncState()?.totalQuestions ?: dao.activeQuestionCount()
        }

    internal suspend fun applyDeferredQuestionBank() = withContext(Dispatchers.IO) {
        val state = dao.syncState()
        if (state?.lastStatus == QuestionSyncPhase.DEFERRED.name ||
            dao.stagingPacks().isNotEmpty()
        ) {
            checkQuestionBank(force = true)
        }
    }

    internal suspend fun syncProgress(manual: Boolean = true): SyncResult =
        withContext(Dispatchers.IO) {
            val uid = requireNotNull(FirebaseAuth.getInstance().currentUser?.uid)
            val service = ProgressSyncService(context)
            val result = service.synchronizeWithRetry(manual = manual)
            // Ponte com o site: mesmo merge no documento progress/state.
            // Falha aqui (offline/cota) não invalida a rodada acima.
            runCatching { WebProgressSyncService(context).synchronize() }
                .onFailure {
                    android.util.Log.w("WebProgressSync", "Sync com o site adiado.", it)
                }
            ProgressSyncStatusStore.publish(getProgressSyncStatus(uid))
            result
        }

    internal suspend fun getProgressSyncStatus(uid: String): ProgressSyncStatus =
        ProgressSyncStatusStore.fromState(dao.progressSyncState(uid))

    suspend fun start(title: String, ids: List<Int>, minutes: Int?, correct: Int, wrong: Int, replace: Boolean,
        expectedRunId: String? = null,
        fullExam: Boolean = false,
    ) =
        db.withTransaction {
            require(ids.distinct().size == ids.size)
            if (fullExam) {
                require(ids.size == FULL_EXAM_ITEMS && minutes == FULL_EXAM_MINUTES && correct == 1 && wrong == -1)
            } else {
                require(ids.size in 1..(if (minutes != null) FULL_EXAM_ITEMS else 40))
            }
            val previous = dao.loadSession()
            if (expectedRunId != null && previous?.runId != expectedRunId) return@withTransaction
            if (previous != null && !previous.finished) {
                if (isExpired(previous)) finish(previous)
                else if (!replace) return@withTransaction
            }
            saveNewSession(title, ids, minutes, correct, wrong, if (fullExam) BASIC_ITEMS else 0)
        }

    internal suspend fun startExamErrorReview(runId: String) = db.withTransaction {
        val exam = dao.loadSession() ?: return@withTransaction
        if (exam.runId != runId || !exam.finished || !exam.isExam || exam.basicItems == 0) return@withTransaction

        val ids = exam.questionIds()
        val byId = dao.findQuestions(ids).associateBy { it.id }
        val errors = ids.zip(exam.answers()).mapNotNull { (id, answer) ->
            id.takeIf { answer != null && answer != byId.getValue(id).correctIndex }
        }
        if (errors.isNotEmpty()) saveNewSession("Revisão dos erros do simulado", errors, null, 1, -1)
    }

    private suspend fun saveNewSession(
        title: String,
        ids: List<Int>,
        minutes: Int?,
        correct: Int,
        wrong: Int,
        basicItems: Int = 0,
    ) {
        dao.saveSession(
            StudySession(
                runId = UUID.randomUUID().toString(),
                title = title,
                questionOrder = JSONArray(ids).toString(),
                choices = JSONArray(List(ids.size) { null }).toString(),
                deadlineMillis = minutes?.let { System.currentTimeMillis() + it * 60_000L },
                correctPoints = correct,
                wrongPoints = wrong,
                basicItems = basicItems,
            )
        )
    }

    suspend fun choose(runId: String, position: Int, question: Question, index: Int?, durationMillis: Long? = null, confidence: Int? = null) {
        db.withTransaction {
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
        if (index != null) scheduleWebProgressSync()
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

    suspend fun complete(runId: String, confidences: Map<Int, Int> = emptyMap()) {
        db.withTransaction {
            val current = active(runId) ?: return@withTransaction
            if (!current.isExam && current.answers().any { it == null }) return@withTransaction
            finish(current, confidences)
        }
        scheduleWebProgressSync()
    }

    suspend fun expire(runId: String, confidences: Map<Int, Int> = emptyMap()) = db.withTransaction {
        val current = dao.loadSession() ?: return@withTransaction
        if (current.runId == runId && !current.finished && isExpired(current)) finish(current, confidences)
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

    private suspend fun finish(current: StudySession, confidences: Map<Int, Int> = emptyMap()) {
        val elapsed = current.deadlineMillis?.takeIf { current.basicItems > 0 }?.let { deadline ->
            val duration = FULL_EXAM_MINUTES * 60_000L
            (System.currentTimeMillis() - (deadline - duration)).coerceIn(0L, duration)
        }
        if (current.isExam) {
            val ids = current.questionIds()
            val byId = dao.findQuestions(ids).associateBy { it.id }
            dao.addAttempts(current.answers().mapIndexedNotNull { i, index ->
                index?.let { byId.getValue(ids[i]).attempt(it, confidence = confidences[i]) }
            })
        }
        dao.saveSession(current.copy(finished = true, examElapsedMillis = elapsed))
    }

    private fun isExpired(session: StudySession) =
        session.deadlineMillis?.let { System.currentTimeMillis() >= it } ?: false

    private fun Question.attempt(index: Int, durationMillis: Long? = null, confidence: Int? = null) =
        Attempt(questionId = id, selectedIndex = index, correct = index == correctIndex, durationMillis = durationMillis?.coerceAtLeast(0L), confidence = confidence?.takeIf { it in 1..3 })

    // ============================================================
    // Parte B: Questão do Dia
    // ============================================================

    internal suspend fun getDailyQuestion(date: String): DailyQuestionEntity? =
        withContext(Dispatchers.IO) {
            val existing = dao.dailyQuestion(date)
            if (existing != null) existing
            else {
                val allActive = dao.activeQuestionIds()
                if (allActive.isEmpty()) null
                else {
                    val randomId = allActive.random()
                    val question = dao.findQuestions(listOf(randomId)).firstOrNull()
                    if (question != null) {
                        val entity = DailyQuestionEntity(
                            date = date,
                            questionId = question.id,
                            subject = question.subject,
                            topic = question.topic ?: "",
                            prompt = question.prompt,
                            optionsJson = JSONArray(question.options).toString(),
                            correctIndex = question.correctIndex,
                            explanation = question.explanation,
                            source = question.source,
                            selectedAt = System.currentTimeMillis(),
                        )
                        dao.saveDailyQuestion(entity)
                        entity
                    } else null
                }
            }
        }

    internal suspend fun answerDailyQuestion(date: String, selectedIndex: Int): DailyQuestionAnswerEntity =
        withContext(Dispatchers.IO) {
            val question = dao.dailyQuestion(date)
                ?: throw IllegalStateException("Questão do dia não encontrada para $date")
            val correct = selectedIndex == question.correctIndex
            val now = System.currentTimeMillis()
            val entity = DailyQuestionAnswerEntity(
                date = date,
                questionId = question.questionId,
                selectedIndex = selectedIndex,
                correct = correct,
                answeredAt = now,
                timeSpentMillis = null,
            )
            dao.saveDailyQuestionAnswer(entity)
            entity
        }

    internal suspend fun getDailyQuestionAnswer(date: String): DailyQuestionAnswerEntity? =
        withContext(Dispatchers.IO) {
            dao.dailyQuestionAnswer(date)
        }

    // ============================================================
    // Parte C: Questão Aleatória
    // ============================================================

    internal suspend fun getRandomQuestion(uid: String): Question? =
        withContext(Dispatchers.IO) {
            val allActive = dao.activeQuestionIds()
            if (allActive.isEmpty()) null
            else {
                val randomId = allActive.random()
                val question = dao.findQuestions(listOf(randomId)).firstOrNull()
                if (question != null) {
                    val history = RandomQuestionHistoryEntity(
                        uid = uid,
                        questionId = question.id,
                        subject = question.subject,
                        topic = question.topic ?: "",
                        difficulty = question.difficulty,
                        answeredAt = System.currentTimeMillis(),
                        correct = false,
                    )
                    dao.saveRandomQuestionHistory(history)
                    question
                } else null
            }
        }

    internal suspend fun answerRandomQuestion(uid: String, questionId: Int, selectedIndex: Int): Boolean =
        withContext(Dispatchers.IO) {
            val question = dao.findQuestions(listOf(questionId)).firstOrNull()
                ?: return@withContext false
            val correct = selectedIndex == question.correctIndex
            val now = System.currentTimeMillis()
            val histories = dao.randomQuestionHistory(uid)
            val pending = histories.firstOrNull { it.questionId == questionId && !it.correct && it.answeredAt > 0 }
            if (pending != null) {
                dao.saveRandomQuestionHistory(pending.copy(correct = correct))
            } else {
                dao.saveRandomQuestionHistory(
                    RandomQuestionHistoryEntity(
                        uid = uid,
                        questionId = questionId,
                        subject = question.subject,
                        topic = question.topic ?: "",
                        difficulty = question.difficulty,
                        answeredAt = now,
                        correct = correct,
                    )
                )
            }
            correct
        }

    // ============================================================
    // Parte D: Modo Cebraspe
    // ============================================================

    internal suspend fun startCebraspeSession(
        title: String,
        ids: List<Int>,
        minutes: Int?,
        correctPoints: Int,
        wrongPoints: Int,
        blankPoints: Int,
    ) =
        db.withTransaction {
            require(ids.distinct().size == ids.size)
            require(ids.size in 1..FULL_EXAM_ITEMS)
            val previous = dao.loadSession()
            if (previous != null && !previous.finished) {
                if (isExpired(previous)) finish(previous)
                else return@withTransaction
            }
            dao.saveSession(
                StudySession(
                    runId = UUID.randomUUID().toString(),
                    title = title,
                    questionOrder = JSONArray(ids).toString(),
                    choices = JSONArray(List(ids.size) { null }).toString(),
                    deadlineMillis = minutes?.let { System.currentTimeMillis() + it * 60_000L },
                    correctPoints = correctPoints,
                    wrongPoints = wrongPoints,
                    basicItems = 0,
                )
            )
        }

    suspend fun chooseCebraspe(runId: String, position: Int, question: Question, index: Int?, durationMillis: Long? = null, confidence: Int? = null) = db.withTransaction {
        val current = active(runId) ?: return@withTransaction
        val ids = current.questionIds()
        if (position != current.position || ids.getOrNull(position) != question.id) return@withTransaction
        if (!current.isExam) return@withTransaction
        val answers = current.answers().toMutableList()
        answers[position] = index
        dao.saveSession(current.copy(
            choices = JSONArray(answers).toString(),
        ))
    }

    internal suspend fun completeCebraspe(runId: String): CebraspeResult? =
        db.withTransaction {
            val current = active(runId) ?: return@withTransaction null
            if (!current.isExam) return@withTransaction null

            val ids = current.questionIds()
            val answers = current.answers()
            val byId = dao.findQuestions(ids).associateBy { it.id }

            var correctCount = 0
            var wrongCount = 0
            var blankCount = 0
            var netScore = 0
            var totalTimeMillis = 0L

            ids.forEachIndexed { index, id ->
                val question = byId[id] ?: return@forEachIndexed
                val answer = answers[index]
                when {
                    answer == null -> blankCount++
                    answer == question.correctIndex -> {
                        correctCount++
                        netScore += current.correctPoints
                    }
                    else -> {
                        wrongCount++
                        netScore += current.wrongPoints
                    }
                }
            }

            val percentCorrect = if (ids.isEmpty()) 0.0 else (correctCount / ids.size.toDouble()) * 100

            val sessionId = current.runId
            val cebraspeSession = CebraspeSessionEntity(
                sessionId = sessionId,
                uid = "",
                title = current.title,
                totalQuestions = ids.size,
                correctAnswers = correctCount,
                wrongAnswers = wrongCount,
                blankAnswers = blankCount,
                netScore = netScore,
                percentCorrect = percentCorrect,
                avgTimePerQuestionMillis = totalTimeMillis / ids.size,
                startedAt = System.currentTimeMillis(),
                finishedAt = System.currentTimeMillis(),
                isFinished = true,
                rulesJson = "{}",
            )
            dao.saveCebraspeSession(cebraspeSession)

            val cebraspeAnswers: List<CebraspeAnswerEntity> = ids.zip(answers).mapNotNull { (id, answer) ->
                val question = byId[id] ?: return@mapNotNull null
                CebraspeAnswerEntity(
                    sessionId = sessionId,
                    questionId = id,
                    selectedIndex = answer ?: -1,
                    correctIndex = question.correctIndex,
                    isCorrect = answer == question.correctIndex,
                    isBlank = answer == null,
                    timeSpentMillis = 0,
                    answeredAt = System.currentTimeMillis(),
                )
            }
            dao.saveCebraspeAnswers(cebraspeAnswers)

            dao.saveSession(current.copy(finished = true))

            CebraspeResult(
                sessionId = sessionId,
                totalQuestions = ids.size,
                correctAnswers = correctCount,
                wrongAnswers = wrongCount,
                blankAnswers = blankCount,
                netScore = netScore,
                percentCorrect = percentCorrect,
            )
        }

    internal suspend fun getCebraspeSession(sessionId: String): CebraspeSessionEntity? =
        db.withTransaction {
            dao.cebraspeSession("", sessionId)
        }

    internal suspend fun getCebraspeAnswers(sessionId: String): List<CebraspeAnswerEntity> =
        db.withTransaction {
            dao.cebraspeAnswers(sessionId)
        }

    // ============================================================
    // Parte E: Simulados Personalizados
    // ============================================================

    internal suspend fun createCustomSimulado(
        uid: String,
        title: String,
        totalQuestions: Int,
        disciplines: List<String>,
        subjects: List<String>,
        difficulties: List<String>,
        timeLimitMinutes: Int?,
        isCebraspeModel: Boolean,
    ): String =
        withContext(Dispatchers.IO) {
            val simuladoId = UUID.randomUUID().toString()
            val simulado = CustomSimuladoEntity(
                simuladoId = simuladoId,
                uid = uid,
                title = title,
                totalQuestions = totalQuestions,
                disciplines = JSONArray(disciplines).toString(),
                subjects = JSONArray(subjects).toString(),
                difficulties = JSONArray(difficulties).toString(),
                timeLimitMinutes = timeLimitMinutes,
                isCebraspeModel = isCebraspeModel,
                createdAt = System.currentTimeMillis(),
            )
            dao.saveCustomSimulado(simulado)
            simuladoId
        }

    internal suspend fun getCustomSimulados(uid: String): List<CustomSimuladoEntity> =
        withContext(Dispatchers.IO) {
            dao.customSimulados(uid)
        }

    internal suspend fun getCustomSimulado(uid: String, simuladoId: String): CustomSimuladoEntity? =
        withContext(Dispatchers.IO) {
            dao.customSimulado(uid, simuladoId)
        }

    internal suspend fun saveCustomSimuladoAnswers(simuladoId: String, answers: List<CustomSimuladoAnswerEntity>) =
        withContext(Dispatchers.IO) {
            dao.saveCustomSimuladoAnswers(answers)
        }

    internal suspend fun getCustomSimuladoAnswers(simuladoId: String): List<CustomSimuladoAnswerEntity> =
        withContext(Dispatchers.IO) {
            dao.customSimuladoAnswers(simuladoId)
        }

    // ============================================================
    // Parte F: Circuitos de Estudo (tabela legada study_trail)
    // ============================================================

    internal suspend fun getStudyTrails(uid: String): List<StudyTrailEntity> =
        withContext(Dispatchers.IO) {
            dao.studyTrails(uid)
        }

    internal suspend fun saveStudyTrail(trail: StudyTrailEntity) =
        withContext(Dispatchers.IO) {
            dao.saveStudyTrail(trail)
        }

    // ============================================================
    // Parte G: Revisão Inteligente / Flashcards
    // ============================================================

    internal suspend fun getSmartReviews(uid: String): List<SmartReviewEntity> =
        withContext(Dispatchers.IO) {
            dao.smartReviews(uid)
        }

    internal suspend fun saveSmartReview(review: SmartReviewEntity) =
        withContext(Dispatchers.IO) {
            dao.saveSmartReview(review)
        }

    // ============================================================
    // Parte H: Painel de Desempenho
    // ============================================================

    internal suspend fun getPerformanceRecords(uid: String): List<PerformanceRecordEntity> =
        withContext(Dispatchers.IO) {
            dao.performanceRecords(uid)
        }

    internal suspend fun savePerformanceRecord(record: PerformanceRecordEntity) =
        withContext(Dispatchers.IO) {
            dao.savePerformanceRecord(record)
        }

    internal suspend fun savePerformanceRecord(
        uid: String,
        date: String,
        questionsAnswered: Int,
        correctAnswers: Int,
        wrongAnswers: Int,
        blankAnswers: Int,
        netScore: Int,
        percentCorrect: Double,
        avgTimePerQuestionMillis: Long,
        subjectsJson: String?,
    ) =
        withContext(Dispatchers.IO) {
            val record = PerformanceRecordEntity(
                uid = uid,
                date = date,
                questionsAnswered = questionsAnswered,
                correctAnswers = correctAnswers,
                wrongAnswers = wrongAnswers,
                blankAnswers = blankAnswers,
                netScore = netScore,
                percentCorrect = percentCorrect,
                avgTimePerQuestionMillis = avgTimePerQuestionMillis,
                subjectsJson = subjectsJson,
                createdAt = System.currentTimeMillis(),
            )
            dao.savePerformanceRecord(record)
        }

    // ============================================================
    // Parte I: Plano de Estudos
    // ============================================================

    internal suspend fun getStudyPlan(uid: String): StudyPlanEntity? =
        withContext(Dispatchers.IO) {
            dao.studyPlan(uid)
        }

    internal suspend fun saveStudyPlan(plan: StudyPlanEntity) =
        withContext(Dispatchers.IO) {
            dao.saveStudyPlan(plan)
        }

    internal suspend fun saveStudyPlan(
        uid: String,
        startDate: Long,
        examDate: Long?,
        daysAvailable: List<String>?,
        hoursPerDay: Int,
        blockMinutes: Int,
        restDays: List<String>?,
        distributionJson: String?,
        goalsJson: String?,
        reviewsJson: String?,
    ) =
        withContext(Dispatchers.IO) {
            val plan = StudyPlanEntity(
                uid = uid,
                startDate = startDate,
                examDate = examDate,
                daysAvailable = daysAvailable?.let { JSONArray(it).toString() },
                hoursPerDay = hoursPerDay,
                blockMinutes = blockMinutes,
                restDays = restDays?.let { JSONArray(it).toString() },
                distributionJson = distributionJson,
                goalsJson = goalsJson,
                reviewsJson = reviewsJson,
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
            )
            dao.saveStudyPlan(plan)
        }
}

data class CebraspeResult(
    val sessionId: String,
    val totalQuestions: Int,
    val correctAnswers: Int,
    val wrongAnswers: Int,
    val blankAnswers: Int,
    val netScore: Int,
    val percentCorrect: Double,
)
