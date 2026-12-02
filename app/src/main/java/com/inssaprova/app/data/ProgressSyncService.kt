package com.inssaprova.app.data

import android.content.Context
import androidx.room.withTransaction
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.inssaprova.app.StudyAccount
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class SyncResult(
    val uploaded: Int,
    val downloaded: Int,
    val pending: Int = 0
)

internal class ProgressSyncService(
    private val context: Context
) {
    private val db = StudyDatabase.get(context)
    private val dao = db.dao()
    private val auth = FirebaseAuth.getInstance()
    private val firestore = FirebaseFirestore.getInstance()

    companion object {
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

    suspend fun synchronize(): SyncResult = mutex.withLock {
        val uid = requireNotNull(auth.currentUser?.uid)
        verifyAccount(uid)

        val collection = firestore
            .collection("users")
            .document(uid)
            .collection("attempts")

        val local = dao.backupAttempts()
        val remote = collection.get(Source.SERVER).await()

        verifyAccount(uid)

        val remoteAttempts = remote.documents.map { doc ->
            val syncId = requireNotNull(doc.getString("syncId"))
            require(syncId == doc.id)
            require(syncId.matches(
                Regex("^[a-f0-9-]{32,36}$")
            ))

            val questionId = requireNotNull(doc.getLong("questionId"))
            val selected = requireNotNull(doc.getLong("selectedIndex"))
            val created = requireNotNull(doc.getLong("createdAt"))
            val duration = doc.getLong("durationMillis")
            val confidence = doc.getLong("confidence")

            require(questionId in 1L..Int.MAX_VALUE.toLong())
            require(selected in 0L..9L)
            require(created > 0)
            require(duration == null || duration >= 0)
            require(confidence == null || confidence in 1L..3L)

            Attempt(
                id = 0,
                questionId = questionId.toInt(),
                selectedIndex = selected.toInt(),
                correct = requireNotNull(doc.getBoolean("correct")),
                createdAt = created,
                durationMillis = duration,
                confidence = confidence?.toInt(),
                syncId = syncId
            )
        }

        val localById = local.associateBy { it.syncId }
        val remoteById = remoteAttempts.associateBy { it.syncId }

        remoteAttempts.forEach { attempt ->
            localById[attempt.syncId]?.let {
                check(payload(it) == payload(attempt)) {
                    "Conflito no histórico de respostas."
                }
            }
        }

        val pendingUpload = local.filter {
            it.syncId !in remoteById
        }

        var uploaded = 0

        pendingUpload.chunked(400).forEach { chunk ->
            verifyAccount(uid)

            val batch = firestore.batch()

            chunk.forEach { attempt ->
                batch.set(
                    collection.document(attempt.syncId),
                    payload(attempt)
                )
            }

            batch.commit().await()
            uploaded += chunk.size
        }

        verifyAccount(uid)

        val candidates = remoteAttempts.filter {
            it.syncId !in localById
        }

        val questions = candidates
            .map { it.questionId }
            .distinct()
            .chunked(400)
            .flatMap { dao.findQuestions(it) }
            .associateBy { it.id }

        val pendingDownload = candidates.filter { attempt ->
            val question = questions[attempt.questionId]

            question != null &&
                attempt.selectedIndex in question.options.indices
        }

        val pending = candidates.size - pendingDownload.size

        val downloaded = db.withTransaction {
            verifyAccount(uid)

            var count = 0

            pendingDownload.chunked(400).forEach { chunk ->
                verifyAccount(uid)
                count += dao.importSyncedAttempts(chunk)
                    .count { it != -1L }
            }

            verifyAccount(uid)
            count
        }

        SyncResult(
            uploaded = uploaded,
            downloaded = downloaded,
            pending = pending
        )
    }
}
