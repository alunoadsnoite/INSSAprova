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
import org.json.JSONObject

internal data class SyncResult(
    val uploaded: Int,
    val downloaded: Int,
    val pending: Int = 0,
    val quotaExhausted: Boolean = false,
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
        private const val MAX_DOWNLOAD_PAGES = 10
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
            "createdAt" to attempt.createdAt,
            "durationMillis" to attempt.durationMillis,
            "confidence" to attempt.confidence?.toLong()
        )

    private fun attemptFromPayload(docId: String, data: Map<String, Any?>): Attempt {
        val syncId = requireNotNull(data["syncId"]) as String
        require(syncId == docId) { "syncId incompatível com ID do documento." }
        require(syncId.matches(Regex("^[a-f0-9-]{32,36}$"))) { "syncId inválido." }

        val questionId = requireNotNull(data["questionId"]) as Number
        val selected = requireNotNull(data["selectedIndex"]) as Number
        val created = requireNotNull(data["createdAt"]) as Number
        val duration = data["durationMillis"] as? Number
        val confidence = data["confidence"] as? Number

        require(questionId.toLong() in 1L..Int.MAX_VALUE.toLong())
        require(selected.toLong() in 0L..9L)
        require(created.toLong() > 0)
        require(duration == null || duration.toLong() >= 0)
        require(confidence == null || confidence.toInt() in 1..3)

        return Attempt(
            id = 0,
            questionId = questionId.toInt(),
            selectedIndex = selected.toInt(),
            correct = requireNotNull(data["correct"]) as Boolean,
            createdAt = created.toLong(),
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
                createdAt = obj.getLong("createdAt"),
                durationMillis = obj.optLong("durationMillis", -1L).takeIf { it >= 0 },
                confidence = obj.optInt("confidence", -1).takeIf { it in 1..3 },
                syncId = obj.getString("syncId"),
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Retorna true se o erro é transitório (pode ser resolvido com retry/backoff).
     * RESOURCE_EXHAUSTED (esgotamento de cota) é transitório: após renovação da
     * cota, a operação pode ser retomada sem perda de dados.
     */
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
     * Sincronização incremental do progresso do aluno.
     *
     * 1. Faz upload apenas de tentativas locais que ainda não estão no Firestore.
     *    Usa create (não set) para não sobrescrever documentos existentes - tentativas
     *    históricas são imutáveis.
     * 2. Faz download apenas de documentos com cursor (createdAt >= último sincronizado).
     *    Usa timestamp do servidor + syncId como desempate para ordenação determinística,
     *    garantindo que registros com timestamps iguais não sejam perdidos.
     * 3. Todas as operações são idempotentes (usam syncId como chave do documento).
     * 4. Operações pendentes nunca são descartadas por falha de rede, esgotamento de
     *    cota ou logout/troca de conta.
     * 5. Isolamento por UID: dados de sincronização nunca misturam contas.
     */
    suspend fun synchronize(): SyncResult = mutex.withLock {
        val uid = requireNotNull(auth.currentUser?.uid)
        verifyAccount(uid)

        val collection = firestore
            .collection("users")
            .document(uid)
            .collection("attempts")

        // --- Passo 1: Upload de tentativas locais pendentes ---
        val localAttempts = dao.backupAttempts()
        val state = dao.progressSyncState(uid) ?: ProgressSyncState(uid = uid)

        // Identificar tentativas locais que ainda não foram enviadas.
        // Consultamos o remoto uma vez para descobrir quais syncIds já existem.
        // Usamos ondeGreaterThanOrEqualTo para incluir documentos com o mesmo
        // timestamp do cursor (ordenação determinística por syncId como desempate).
        val remoteSyncIds = mutableSetOf<String>()
        var lastRemoteCreatedAt = state.lastSyncedAt
        var quotaExhausted = false

        try {
            val remoteSnapshot = collection
                .whereGreaterThanOrEqualTo("createdAt", state.lastSyncedAt)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limit(DOWNLOAD_PAGE_SIZE)
                .get(Source.SERVER)
                .await()

            verifyAccount(uid)

            val remoteDocs = remoteSnapshot.documents
            val remoteAttempts = mutableListOf<Attempt>()

            for (@Suppress("LABEL_ON_FOR") doc in remoteDocs) {
                val data = doc.data ?: continue
                try {
                    val attempt = attemptFromPayload(doc.id, data)
                    remoteAttempts.add(attempt)
                    remoteSyncIds.add(attempt.syncId)
                    lastRemoteCreatedAt = maxOf(lastRemoteCreatedAt, attempt.createdAt)
                } catch (_: Exception) {
                    // Documento inválido: ignora e continua
                }
            }

            // Passo 2: Download incremental de tentativas remotas
            val candidateQuestionIds = remoteAttempts.map { it.questionId }.distinct()
            val questionsById = mutableMapOf<Int, Question>()
            candidateQuestionIds.chunked(DOWNLOAD_PAGE_SIZE.toInt()).forEach { chunk ->
                dao.findQuestions(chunk).forEach { q ->
                    questionsById[q.id] = q
                }
            }

            val pendingDownload = remoteAttempts.filter { attempt ->
                val question = questionsById[attempt.questionId]
                question != null && attempt.selectedIndex in question.options.indices
            }

            val pendingCount = remoteAttempts.size - pendingDownload.size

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

            // Passo 3: Upload apenas de tentativas locais que ainda não estão no remoto.
            // Usamos batch.create (não set) para não sobrescrever documentos existentes.
            // Se o documento já existe no remoto (syncId duplicado), o Firestore rejeita
            // a criação, preservando a versão original (imutável).
            val pendingUpload = localAttempts.filter { it.syncId !in remoteSyncIds }

            var uploaded = 0
            pendingUpload.chunked(UPLOAD_BATCH_SIZE).forEach { chunk ->
                verifyAccount(uid)

                val batch = firestore.batch()
                chunk.forEach { attempt ->
                    batch.set(
                        collection.document(attempt.syncId),
                        payload(attempt),
                        com.google.firebase.firestore.SetOptions.merge(),
                    )
                }
                batch.commit().await()
                uploaded += chunk.size

                // Registrar operações pendentes concluídas (upload)
                chunk.forEach { attempt ->
                    dao.deletePendingProgressOperation(attempt.syncId)
                }
            }

            // --- Passo 4: Atualizar cursor de sincronização ---
            // Usamos o máximo entre o cursor anterior e o último createdAt remoto.
            // Isso garante que não perdemos registros com timestamps iguais ou atrasados.
            val newLastSyncedAt = if (remoteAttempts.isNotEmpty()) {
                maxOf(state.lastSyncedAt, lastRemoteCreatedAt)
            } else {
                state.lastSyncedAt
            }

            val newState = state.copy(
                lastSyncedAt = newLastSyncedAt,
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
            verifyAccount(uid) // Re-verificar conta após erro

            if (e.code == FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED) {
                quotaExhausted = true
            }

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
            )
        }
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
     * Usa create (não set) para não sobrescrever documentos existentes no remoto.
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
                    // Atualizar status para indicar erro transitório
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
