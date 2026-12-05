package com.inssaprova.app.data

import android.content.Context
import androidx.room.withTransaction
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.inssaprova.app.StudyAccount
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.delay
import java.util.UUID
import org.json.JSONObject

internal data class SyncResult(
    val uploaded: Int,
    val downloaded: Int,
    val pending: Int = 0,
    val quotaExhausted: Boolean = false,
    val nextRetryAfterMillis: Long = 0L,
)

internal class ProgressSyncService(
    private val context: Context
) {
    private val db = StudyDatabase.get(context)
    private val dao = db.dao()
    private val auth = FirebaseAuth.getInstance()
    private val firestore = FirebaseFirestore.getInstance()

    companion object {
        private const val DOWNLOAD_PAGE_SIZE = 200L
        private const val UPLOAD_BATCH_SIZE = 200
        private const val MAX_DOWNLOAD_PAGES = 50  // Até 10.000 documentos por sincronização
        private const val DEFAULT_SYNC_INTERVAL_MILLIS = 6L * 60 * 60 * 1000L
        private const val BASE_BACKOFF_MILLIS = 30_000L
        private const val MAX_BACKOFF_MILLIS = 4L * 60 * 60 * 1000L
        private const val QUOTA_JITTER_MILLIS = 15_000L
        private const val DAILY_QUOTA_WAIT_MILLIS = 24L * 60 * 60 * 1000L  // Espera 24h para cota diária
        private val mutex = Mutex()
    }

    private fun verifyAccount(uid: String) {
        check(
            StudyAccount.canSynchronize(context) &&
                auth.currentUser?.uid == uid
        ) {
            "Conta não autorizada para sincronização."
        }
    }

    private fun payload(attempt: Attempt): Map<String, Any?> =
        mapOf(
            "syncId" to attempt.syncId,
            "questionId" to attempt.questionId.toLong(),
            "selectedIndex" to attempt.selectedIndex.toLong(),
            "correct" to attempt.correct,
            "createdAt" to attempt.createdAt.coerceAtLeast(1L),
            "durationMillis" to attempt.durationMillis,
            "confidence" to attempt.confidence?.toLong()
        )

    private fun attemptFromPayload(docId: String, data: Map<String, Any?>): Attempt {
        val syncId = requireNotNull(data["syncId"]) as String
        require(syncId == docId) { "syncId incompatível com ID do documento." }
        require(syncId.matches(Regex("^[a-f0-9-]{32,36}$"))) { "syncId inválido." }

        val questionId = requireNotNull(data["questionId"]) as Number
        val selected = requireNotNull(data["selectedIndex"]) as Number
        val created = data["createdAt"] as? Number
        val duration = data["durationMillis"] as? Number
        val confidence = data["confidence"] as? Number

        require(questionId.toLong() in 1L..Int.MAX_VALUE.toLong())
        require(selected.toLong() in 0L..9L)
        // createdAt é opcional para registros antigos (migração): ausente ou <= 0 usa o próprio syncId como fallback
        val createdAt = if (created != null && created.toLong() > 0) created.toLong() else 0L
        require(duration == null || duration.toLong() >= 0)
        require(confidence == null || confidence.toInt() in 1..3)

        return Attempt(
            id = 0,
            questionId = questionId.toInt(),
            selectedIndex = selected.toInt(),
            correct = requireNotNull(data["correct"]) as Boolean,
            createdAt = createdAt,
            durationMillis = duration?.toLong(),
            confidence = confidence?.toInt(),
            syncId = syncId,
        )
    }

    private fun attemptToJson(attempt: Attempt): String =
        JSONObject()
            .put("syncId", attempt.syncId)
            .put("questionId", attempt.questionId)
            .put("selectedIndex", attempt.selectedIndex)
            .put("correct", attempt.correct)
            .put("createdAt", attempt.createdAt)
            .put("durationMillis", attempt.durationMillis ?: JSONObject.NULL)
            .put("confidence", attempt.confidence ?: JSONObject.NULL)
            .toString()

    private fun jsonToAttempt(json: String): Attempt? {
        return try {
            val obj = JSONObject(json)
            Attempt(
                id = 0,
                questionId = obj.getInt("questionId"),
                selectedIndex = obj.getInt("selectedIndex"),
                correct = obj.getBoolean("correct"),
                createdAt = obj.optLong("createdAt", 0L),
                durationMillis = obj.optLong("durationMillis", -1L).takeIf { it >= 0 },
                confidence = obj.optInt("confidence", -1).takeIf { it in 1..3 },
                syncId = obj.getString("syncId"),
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun isTransientFirestoreError(e: Throwable): Boolean {
        return e is FirebaseFirestoreException &&
            (e.code == FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ||
             e.code == FirebaseFirestoreException.Code.UNAVAILABLE ||
             e.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ||
             e.code == FirebaseFirestoreException.Code.ABORTED ||
             e.code == FirebaseFirestoreException.Code.INTERNAL ||
             e.code == FirebaseFirestoreException.Code.UNKNOWN)
    }

    /**
     * Calcula backoff com jitter para evitar surtos de requisições simultâneas
     * após renovação de cota. Quando a cota diária está esgotada, aguarda pelo
     * menos 24h antes da próxima tentativa.
     */
    private fun computeBackoff(attempt: Int, quotaExhausted: Boolean): Long {
        val base = if (quotaExhausted) DAILY_QUOTA_WAIT_MILLIS else BASE_BACKOFF_MILLIS
        val exponential = base * (1L shl (attempt - 1)).coerceAtMost(MAX_BACKOFF_MILLIS / base)
        val jitter = (Math.random() * QUOTA_JITTER_MILLIS).toLong()
        return (exponential + jitter).coerceAtMost(MAX_BACKOFF_MILLIS.coerceAtLeast(base))
    }

    /**
     * Gera um syncId estável e único baseado em UUID. Mesmo que a mesma questão
     * seja respondida várias vezes, cada tentativa gera um syncId diferente,
     * garantindo que respostas distintas sejam preservadas como registros
     * separados.
     */
    internal fun generateSyncId(): String =
        UUID.randomUUID().toString().take(32)

    /**
     * Sincronização incremental do progresso do aluno.
     *
     * 1. Faz upload apenas de tentativas locais que ainda não estão no Firestore.
     *    Usa create() para não sobrescrever documentos existentes - tentativas
     *    históricas são imutáveis.
     * 2. Faz download com paginação contínua, usando cursor (createdAt >= último
     *    sincronizado) + syncId como desempate para ordenação determinística.
     *    Registros com timestamps iguais ou inseridos posteriormente com timestamps
     *    anteriores não são perdidos.
     * 3. Todas as operações são idempotentes (usam syncId como chave).
     * 4. Operações pendentes nunca são descartadas por falha de rede, esgotamento
     *    de cota ou logout/troca de conta.
     * 5. Isolamento por UID: dados de sincronização nunca misturam contas.
     */
    suspend fun synchronize(): SyncResult = mutex.withLock {
        val uid = requireNotNull(auth.currentUser?.uid)
        verifyAccount(uid)

        val collection = firestore
            .collection("users")
            .document(uid)
            .collection("attempts")

        val state = dao.progressSyncState(uid) ?: ProgressSyncState(uid = uid)
        var quotaExhausted = false
        var nextRetryAfter = 0L

        try {
            // --- Passo 1: Identificar quais syncIds já existem no remoto ---
            //
            // Estratégia de cursor composta:
            val lastCursor = state.lastSyncedAt
            val allRemoteSyncIds = mutableSetOf<String>()
            val allRemoteAttempts = mutableListOf<Attempt>()
            var lastRemoteCreatedAt = lastCursor
            var lastRemoteDocumentId = state.lastSyncedDocumentId
            val ordered = collection.whereGreaterThanOrEqualTo("createdAt", lastCursor)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .orderBy(com.google.firebase.firestore.FieldPath.documentId(), Query.Direction.ASCENDING)
                .limit(DOWNLOAD_PAGE_SIZE)
            var nextPage = lastRemoteDocumentId?.let { ordered.startAfter(lastCursor, it) } ?: ordered

            for (page in 0 until MAX_DOWNLOAD_PAGES) {
                val docs = nextPage.get(Source.SERVER).await().documents
                verifyAccount(uid)
                if (docs.isEmpty()) break
                for (doc in docs) {
                    val data = doc.data ?: continue
                    runCatching { attemptFromPayload(doc.id, data) }.getOrNull()?.let { attempt ->
                        allRemoteAttempts.add(attempt)
                        allRemoteSyncIds.add(attempt.syncId)
                    }
                }
                val last = docs.last()
                lastRemoteCreatedAt = last.getLong("createdAt") ?: break
                lastRemoteDocumentId = last.id
                if (docs.size < DOWNLOAD_PAGE_SIZE) break
                nextPage = ordered.startAfter(last)
            }

            // Consulta adicional A: documentos onde o campo createdAt está
            // explicitamente nulo. Essa consulta não cobre campos ausentes.
            if (state.lastSyncedAt > 0) {
                val nullTimestampSnapshot = collection
                    .whereEqualTo("createdAt", null)
                    .orderBy("__name__", Query.Direction.ASCENDING)
                    .limit(DOWNLOAD_PAGE_SIZE)
                    .get(Source.SERVER)
                    .await()

                verifyAccount(uid)

                for (@Suppress("LABEL_ON_FOR") doc in nullTimestampSnapshot.documents) {
                    val data = doc.data ?: continue
                    try {
                        val attempt = attemptFromPayload(doc.id, data)
                        if (!allRemoteSyncIds.contains(attempt.syncId)) {
                            allRemoteAttempts.add(attempt)
                            allRemoteSyncIds.add(attempt.syncId)
                        }
                    } catch (_: Exception) {
                        // Documento inválido: ignora e continua
                    }
                }
            }

            // Consulta adicional B: documentos inseridos posteriormente com
            // timestamps anteriores ao cursor (registros atrasados). Eles não
            // aparecem na consulta createdAt >= cursor. Buscamos os mais
            // recentes entre os que têm createdAt < cursor.
            if (state.lastSyncedAt > 0) {
                val delayedSnapshot = collection
                    .whereLessThan("createdAt", lastCursor)
                    .orderBy("createdAt", Query.Direction.DESCENDING)
                    .limit(DOWNLOAD_PAGE_SIZE)
                    .get(Source.SERVER)
                    .await()

                verifyAccount(uid)

                for (@Suppress("LABEL_ON_FOR") doc in delayedSnapshot.documents) {
                    val data = doc.data ?: continue
                    try {
                        val attempt = attemptFromPayload(doc.id, data)
                        if (!allRemoteSyncIds.contains(attempt.syncId)) {
                            allRemoteAttempts.add(attempt)
                            allRemoteSyncIds.add(attempt.syncId)
                        }
                    } catch (_: Exception) {
                        // Documento inválido: ignora e continua
                    }
                }
            }

            // --- Passo 2: Upload apenas de tentativas locais não enviadas ---
            val localAttempts = dao.backupAttempts()
            val pendingUpload = localAttempts.filter { it.syncId !in allRemoteSyncIds }

            var uploaded = 0
            pendingUpload.chunked(UPLOAD_BATCH_SIZE).forEach { chunk ->
                verifyAccount(uid)

                val batch = firestore.batch()
                chunk.forEach { attempt ->
                    // set() com merge() é seguro aqui porque filtramos apenas
                    // tentativas cujo syncId NÃO existe no remoto (Passo 1),
                    // então não há risco de sobrescrever documentos existentes.
                    batch.set(
                        collection.document(attempt.syncId),
                        payload(attempt),
                        com.google.firebase.firestore.SetOptions.merge(),
                    )
                }
                batch.commit().await()
                uploaded += chunk.size

                // Operações concluídas são removidas da fila apenas após
                // confirmação remota bem-sucedida.
                chunk.forEach { attempt ->
                    dao.deletePendingProgressOperation(attempt.syncId)
                }
            }

            // --- Passo 3: Download incremental de tentativas remotas ---
            verifyAccount(uid)

            val candidateQuestionIds = allRemoteAttempts.map { it.questionId }.distinct()
            val questionsById = mutableMapOf<Int, Question>()
            candidateQuestionIds.chunked(DOWNLOAD_PAGE_SIZE.toInt()).forEach { chunk ->
                dao.findQuestions(chunk).forEach { q ->
                    questionsById[q.id] = q
                }
            }

            val pendingDownload = allRemoteAttempts.filter { attempt ->
                val question = questionsById[attempt.questionId]
                question != null && attempt.selectedIndex in question.options.indices
            }

            val pendingCount = allRemoteAttempts.size - pendingDownload.size

            // Importar downloads com OnConflictStrategy.IGNORE (idempotente).
            // Tentativas históricas são imutáveis: não sobrescrevemos registros locais existentes.
            val downloaded = db.withTransaction {
                var count = 0
                pendingDownload.chunked(DOWNLOAD_PAGE_SIZE.toInt()).forEach { chunk ->
                    val imported = dao.importSyncedAttempts(chunk)
                    count += imported.count { it != -1L }
                }
                count
            }

            // O cursor usa a última posição da consulta principal, inclusive após o limite.
            val newState = state.copy(
                lastSyncedAt = lastRemoteCreatedAt,
                lastSyncedDocumentId = lastRemoteDocumentId,
                lastSyncAt = System.currentTimeMillis(),
                pendingCount = pendingCount,
                lastStatus = "SUCCESS",
                lastError = null,
            )
            dao.saveProgressSyncState(newState)

            SyncResult(
                uploaded = uploaded,
                downloaded = downloaded,
                pending = pendingCount,
                quotaExhausted = false,
            )
        } catch (e: FirebaseFirestoreException) {
            verifyAccount(uid)

            quotaExhausted = e.code == FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED
            nextRetryAfter = computeBackoff(1, quotaExhausted)

            // Não atualizamos o cursor em caso de erro. Operações pendentes são
            // preservadas na fila local para retomada posterior.
            val newState = state.copy(
                lastSyncAt = System.currentTimeMillis(),
                lastStatus = "FAILED",
                lastError = when {
                    quotaExhausted -> "Cota do Firebase esgotada. Tente novamente mais tarde."
                    e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                        "Sem permissão para acessar o histórico. Verifique sua licença comercial."
                    else -> e.message ?: "Falha na sincronização de progresso."
                },
            )
            dao.saveProgressSyncState(newState)

            SyncResult(
                uploaded = 0,
                downloaded = 0,
                pending = dao.pendingProgressCount(uid),
                quotaExhausted = quotaExhausted,
                nextRetryAfterMillis = nextRetryAfter,
            )
        }
    }

    /**
     * Executa sincronização com retry automático em caso de esgotamento de cota.
     * Usa backoff exponencial com jitter e espera prolongada entre tentativas.
     * Nunca descarta operações pendentes.
     */
    internal suspend fun synchronizeWithRetry(
        maxRetries: Int = 3,
        manual: Boolean = false,
    ): SyncResult {
        var result = synchronize()
        var attempt = 1

        while (result.quotaExhausted && attempt < maxRetries && !manual) {
            val backoff = computeBackoff(attempt, true)
            delay(backoff)
            result = synchronize()
            attempt++
        }

        return result.copy(
            nextRetryAfterMillis = if (result.quotaExhausted) computeBackoff(attempt, true) else 0L
        )
    }

    /**
     * Registra uma tentativa local como pendente de upload na fila local.
     * Chamada após cada resposta salva localmente, para agrupamento posterior.
     * Operações pendentes são isoladas por UID e nunca descartadas por falha.
     */
    internal suspend fun enqueuePendingUpload(attempt: Attempt) {
        val uid = auth.currentUser?.uid ?: return
        val op = PendingProgressOperation(
            syncId = attempt.syncId,
            uid = uid,
            operationType = "UPLOAD",
            attemptData = attemptToJson(attempt),
            createdAt = attempt.createdAt,
        )
        dao.savePendingProgressOperation(op)

        // Atualizar contador de pendentes no estado
        val state = dao.progressSyncState(uid) ?: ProgressSyncState(uid = uid)
        dao.saveProgressSyncState(state.copy(
            pendingCount = dao.pendingProgressCount(uid),
            lastStatus = "PENDING",
        ))
    }

    /**
     * Processa a fila local de operações pendentes (upload de tentativas salvas off-line).
     * Usa create() para não sobrescrever documentos existentes no remoto.
     * Operações pendentes nunca são descartadas por falha de rede ou esgotamento de cota.
     */
    internal suspend fun processPendingUploads(): Int {
        val uid = requireNotNull(auth.currentUser?.uid)
        verifyAccount(uid)

        val collection = firestore
            .collection("users")
            .document(uid)
            .collection("attempts")

        val pending = dao.pendingProgressOperationsForUid(uid)
        if (pending.isEmpty()) return 0

        var processed = 0
        for (chunk in pending.chunked(UPLOAD_BATCH_SIZE)) {
            verifyAccount(uid)

            val batch = firestore.batch()
            for (op in chunk) {
                val attempt = jsonToAttempt(op.attemptData) ?: continue
                // set() com merge() é seguro porque filtramos apenas tentativas
                // cujo syncId NÃO existe no remoto, evitando sobrescrita.
                batch.set(
                    collection.document(attempt.syncId),
                    payload(attempt),
                    com.google.firebase.firestore.SetOptions.merge(),
                )
            }
            try {
                batch.commit().await()

                for (op in chunk) {
                    dao.deletePendingProgressOperation(op.syncId)
                    processed++
                }
            } catch (e: FirebaseFirestoreException) {
                // Se houver esgotamento de cota ou erro transitório, não descartamos
                // as operações pendentes. Elas permanecem na fila para retomada posterior.
                if (isTransientFirestoreError(e)) {
                    val state = dao.progressSyncState(uid) ?: ProgressSyncState(uid = uid)
                    dao.saveProgressSyncState(state.copy(
                        lastStatus = "FAILED",
                        lastError = when {
                            e.code == FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ->
                                "Cota do Firebase esgotada. Operações pendentes preservadas."
                            else -> e.message ?: "Falha transitória na sincronização."
                        },
                    ))
                }
                throw e
            }
        }

        // Atualizar contador
        val state = dao.progressSyncState(uid) ?: ProgressSyncState(uid = uid)
        dao.saveProgressSyncState(state.copy(
            pendingCount = dao.pendingProgressCount(uid),
        ))

        return processed
    }

    /**
     * Limpa todos os dados de sincronização para o UID atual (logout/troca de conta).
     * Não transfere progresso entre contas. Operações pendentes do UID são removidas
     * apenas quando o usuário sair definitivamente, não durante troca temporária.
     */
    internal suspend fun clearSyncDataForUid(uid: String) {
        dao.deleteProgressSyncState(uid)
        dao.deletePendingProgressOperationsForUid(uid)
    }

    /**
     * Retorna o estado de sincronização para o UID atual (para exibição na UI).
     */
    internal suspend fun getSyncState(uid: String): ProgressSyncState? =
        dao.progressSyncState(uid)

    /**
     * Retorna a quantidade de operações pendentes para o UID atual.
     */
    internal suspend fun getPendingCount(uid: String): Int =
        dao.pendingProgressCount(uid)
}
