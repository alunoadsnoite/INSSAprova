package com.inssaprova.app.data

import android.content.Context
import android.util.JsonReader
import com.google.firebase.auth.FirebaseAuth
import com.inssaprova.app.BuildConfig
import androidx.room.withTransaction
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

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
        }

    /**
     * Automatic checks respect the six-hour minimum interval. Manual checks
     * bypass it. Network/quota/server failures are handed to WorkManager for
     * exponential-backoff retry and never clear the active bank.
     */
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

    /**
     * Applies a pack set that was staged while a study session was still open.
     * Called after the session finishes or expires; it is a no-op otherwise.
     */
    internal suspend fun applyDeferredQuestionBank() = withContext(Dispatchers.IO) {
        val state = dao.syncState()
        if (state?.lastStatus == QuestionSyncPhase.DEFERRED.name ||
            dao.stagingPacks().isNotEmpty()
        ) {
            checkQuestionBank(force = true)
        }
    }

    /**
     * Sincronização incremental do progresso do aluno.
     * Envia apenas tentativas novas/modificadas e baixa apenas documentos com
     * createdAt >= cursor (último sincronizado).
     *
     * Se o Firebase estiver com cota esgotada (RESOURCE_EXHAUSTED), a sincronização
     * retorna quotaExhausted = true e o chamador pode agendar um retry com backoff.
     * Nenhuma operação pendente é descartada.
     */
    internal suspend fun syncProgress(manual: Boolean = true): SyncResult =
        withContext(Dispatchers.IO) {
            val uid = authUidOrThrow()
            val service = ProgressSyncService(context)
            val result = service.synchronize()
            ProgressSyncStatusStore.publish(
                ProgressSyncStatusStore.fromState(service.getSyncState(uid))
            )

            // Se a cota foi esgotada, tentamos retry com backoff exponencial
            // (apenas em sincronização automática, não manual).
            var finalResult = result
            if (result.quotaExhausted && !manual) {
                val backoffDelays = listOf(30_000L, 60_000L, 120_000L)
                for (delay in backoffDelays) {
                    kotlinx.coroutines.delay(delay)
                    val retryResult = service.synchronize()
                    if (!retryResult.quotaExhausted) {
                        finalResult = retryResult
                        ProgressSyncStatusStore.publish(
                            ProgressSyncStatusStore.fromState(service.getSyncState(uid))
                        )
                        break
                    }
                    finalResult = retryResult
                }
            }

            finalResult
        }

    /**
     * Processa uploads pendentes da fila local (tentativas salvas off-line).
     * Se houver esgotamento de cota, as operações pendentes são preservadas na fila
     * para retomada posterior.
     */
    internal suspend fun processPendingProgressUploads(): Int =
        withContext(Dispatchers.IO) {
            val uid = authUidOrThrow()
            val service = ProgressSyncService(context)
            val processed = service.processPendingUploads()
            ProgressSyncStatusStore.publish(
                ProgressSyncStatusStore.fromState(service.getSyncState(uid))
            )
            processed
        }

    /**
     * Retorna o estado de sincronização de progresso para exibição na UI.
     */
    internal suspend fun getProgressSyncStatus(uid: String): ProgressSyncStatus =
        ProgressSyncStatusStore.fromState(
            ProgressSyncService(context).getSyncState(uid)
        )

    /**
     * Retorna a quantidade de registros pendentes para o UID atual.
     */
    internal suspend fun getProgressPendingCount(uid: String): Int =
        ProgressSyncService(context).getPendingCount(uid)

    /**
     * Limpa dados de sincronização de progresso para o UID (logout/troca de conta).
     * Operações pendentes do UID são removidas apenas quando o usuário sair
     * definitivamente, não durante troca temporária de conta.
     */
    internal suspend fun clearProgressSyncData(uid: String) =
        withContext(Dispatchers.IO) {
            ProgressSyncService(context).clearSyncDataForUid(uid)
            ProgressSyncStatusStore.publish(ProgressSyncStatus())
        }

    private fun authUidOrThrow(): String =
        com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
            ?: throw IllegalStateException("Usuário não autenticado.")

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
        val elapsed = current.deadlineMillis?.takeIf { current.basicItems > 0 }?.let { deadline ->
            val duration = FULL_EXAM_MINUTES * 60_000L
            (System.currentTimeMillis() - (deadline - duration)).coerceIn(0L, duration)
        }
        if (current.isExam) {
            val ids = current.questionIds()
            val byId = dao.findQuestions(ids).associateBy { it.id }
            dao.addAttempts(current.answers().mapIndexedNotNull { i, index ->
                index?.let { byId.getValue(ids[i]).attempt(it) }
            })
        }
        dao.saveSession(current.copy(finished = true, examElapsedMillis = elapsed))
    }

    private fun isExpired(session: StudySession) =
        session.deadlineMillis?.let { System.currentTimeMillis() >= it } ?: false

    private fun Question.attempt(index: Int, durationMillis: Long? = null, confidence: Int? = null) =
        Attempt(
            questionId = id,
            selectedIndex = index,
            correct = index == correctIndex,
            durationMillis = durationMillis?.coerceAtLeast(0L),
            confidence = confidence?.takeIf { it in 1..3 },
            questionCorrectIndex = correctIndex,
        )
}
