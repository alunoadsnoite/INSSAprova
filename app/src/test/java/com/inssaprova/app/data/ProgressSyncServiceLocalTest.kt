package com.inssaprova.app.data

import android.content.Context
import androidx.room.Room
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class ProgressSyncServiceLocalTest {
    private lateinit var context: Context
    private lateinit var db: StudyDatabase
    private lateinit var dao: StudyDao

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        db = Room.inMemoryDatabaseBuilder(context, StudyDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.dao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun pendingOperationsAreIsolatedByUid() = runBlocking {
        dao.savePendingProgressOperation(
            PendingProgressOperation(
                syncId = "sync-1",
                uid = "user-a",
                operationType = "UPLOAD",
                attemptData = "{}",
                createdAt = 1000L,
            )
        )
        dao.savePendingProgressOperation(
            PendingProgressOperation(
                syncId = "sync-2",
                uid = "user-b",
                operationType = "UPLOAD",
                attemptData = "{}",
                createdAt = 2000L,
            )
        )

        val pendingA = dao.pendingProgressOperationsForUid("user-a")
        assertEquals(1, pendingA.size)
        assertEquals("sync-1", pendingA.first().syncId)

        val pendingB = dao.pendingProgressOperationsForUid("user-b")
        assertEquals(1, pendingB.size)
        assertEquals("sync-2", pendingB.first().syncId)

        assertEquals(1, dao.pendingProgressCount("user-a"))
        assertEquals(1, dao.pendingProgressCount("user-b"))
    }

    @Test
    fun pendingOperationsAreOrderedByCreatedAt() = runBlocking {
        dao.savePendingProgressOperation(
            PendingProgressOperation(
                syncId = "sync-3",
                uid = "user-a",
                operationType = "UPLOAD",
                attemptData = "{}",
                createdAt = 3000L,
            )
        )
        dao.savePendingProgressOperation(
            PendingProgressOperation(
                syncId = "sync-1",
                uid = "user-a",
                operationType = "UPLOAD",
                attemptData = "{}",
                createdAt = 1000L,
            )
        )
        dao.savePendingProgressOperation(
            PendingProgressOperation(
                syncId = "sync-2",
                uid = "user-a",
                operationType = "UPLOAD",
                attemptData = "{}",
                createdAt = 2000L,
            )
        )

        val pending = dao.pendingProgressOperationsForUid("user-a")
        assertEquals(3, pending.size)
        assertEquals("sync-1", pending[0].syncId)
        assertEquals("sync-2", pending[1].syncId)
        assertEquals("sync-3", pending[2].syncId)
    }

    @Test
    fun deletePendingProgressOperationRemovesOnlySpecified() = runBlocking {
        dao.savePendingProgressOperation(
            PendingProgressOperation(
                syncId = "sync-1",
                uid = "user-a",
                operationType = "UPLOAD",
                attemptData = "{}",
                createdAt = 1000L,
            )
        )
        dao.savePendingProgressOperation(
            PendingProgressOperation(
                syncId = "sync-2",
                uid = "user-a",
                operationType = "UPLOAD",
                attemptData = "{}",
                createdAt = 2000L,
            )
        )

        dao.deletePendingProgressOperation("sync-1")

        val remaining = dao.pendingProgressOperationsForUid("user-a")
        assertEquals(1, remaining.size)
        assertEquals("sync-2", remaining.first().syncId)
    }

    @Test
    fun deletePendingProgressOperationsForUidClearsOnlyThatUid() = runBlocking {
        dao.savePendingProgressOperation(
            PendingProgressOperation(
                syncId = "sync-a",
                uid = "user-a",
                operationType = "UPLOAD",
                attemptData = "{}",
                createdAt = 1000L,
            )
        )
        dao.savePendingProgressOperation(
            PendingProgressOperation(
                syncId = "sync-b",
                uid = "user-b",
                operationType = "UPLOAD",
                attemptData = "{}",
                createdAt = 2000L,
            )
        )

        dao.deletePendingProgressOperationsForUid("user-a")

        assertEquals(0, dao.pendingProgressCount("user-a"))
        assertEquals(1, dao.pendingProgressCount("user-b"))
    }

    @Test
    fun progressSyncStateIsIsolatedByUid() = runBlocking {
        dao.saveProgressSyncState(
            ProgressSyncState(
                uid = "user-a",
                lastSyncedAt = 1000L,
                lastSyncAt = 2000L,
                pendingCount = 5,
                lastStatus = "SUCCESS",
                lastError = null,
            )
        )

        val stateA = dao.progressSyncState("user-a")
        assertNotNull(stateA)
        assertEquals("user-a", stateA!!.uid)
        assertEquals(5, stateA.pendingCount)
        assertEquals("SUCCESS", stateA.lastStatus)

        val stateB = dao.progressSyncState("user-b")
        assertNull(stateB)
    }

    @Test
    fun clearSyncDataForUidRemovesAllDataForThatUid() = runBlocking {
        dao.saveProgressSyncState(
            ProgressSyncState(
                uid = "user-a",
                lastSyncedAt = 1000L,
                lastSyncAt = 2000L,
                pendingCount = 5,
                lastStatus = "SUCCESS",
                lastError = null,
            )
        )

        dao.savePendingProgressOperation(
            PendingProgressOperation(
                syncId = "op-1",
                uid = "user-a",
                operationType = "UPLOAD",
                attemptData = "{}",
                createdAt = 1000L,
            )
        )

        dao.deleteProgressSyncState("user-a")
        dao.deletePendingProgressOperationsForUid("user-a")

        assertNull(dao.progressSyncState("user-a"))
        assertEquals(0, dao.pendingProgressCount("user-a"))
    }

    @Test
    fun attemptWithArchivedQuestionIsPreserved() = runBlocking {
        // Questão arquivada (active = 0)
        dao.seed(listOf(
            Question(
                id = 1,
                subject = "Direito Previdenciário",
                prompt = "Questão arquivada",
                options = listOf("A", "B"),
                correctIndex = 0,
                explanation = "Exp",
                active = false,
                canonicalId = null,
                packId = null,
            )
        ))

        val attempt = Attempt(
            questionId = 1,
            selectedIndex = 0,
            correct = true,
            createdAt = 1000L,
            syncId = "sync-archived",
        )

        val imported = dao.importSyncedAttempts(listOf(attempt))
        assertEquals(1, imported.size)

        val saved = dao.findAttemptBySyncId("sync-archived")
        assertNotNull(saved)
        assertEquals(1, saved!!.questionId)
        assertTrue(saved.correct)
    }

    @Test
    fun importSyncedAttemptsIsIdempotent() = runBlocking {
        dao.seed(listOf(
            Question(
                id = 1,
                subject = "Direito Previdenciário",
                prompt = "Questão",
                options = listOf("A", "B"),
                correctIndex = 0,
                explanation = "Exp",
                active = true,
                canonicalId = null,
                packId = null,
            )
        ))

        val attempt = Attempt(
            questionId = 1,
            selectedIndex = 0,
            correct = true,
            createdAt = 1000L,
            syncId = "sync-idempotent",
        )

        // Primeira importação
        val first = dao.importSyncedAttempts(listOf(attempt))
        assertEquals(1, first.size)

        // Segunda importação com o mesmo syncId (idempotente - IGNORE)
        val second = dao.importSyncedAttempts(listOf(attempt))
        assertEquals(0, second.count { it != -1L })

        // Verificar que há apenas uma tentativa
        val all = dao.backupAttempts()
        assertEquals(1, all.filter { it.syncId == "sync-idempotent" }.size)
    }

    @Test
    fun progressSyncStateDefaultValues() = runBlocking {
        val state = ProgressSyncState(uid = "user-a")
        assertEquals("user-a", state.uid)
        assertEquals(0L, state.lastSyncedAt)
        assertEquals(0L, state.lastSyncAt)
        assertEquals(0, state.pendingCount)
        assertEquals("IDLE", state.lastStatus)
        assertNull(state.lastError)
    }

    @Test
    fun progressSyncStatusFromState() = runBlocking {
        val state = ProgressSyncState(
            uid = "user-a",
            lastSyncedAt = 1000L,
            lastSyncAt = 2000L,
            pendingCount = 3,
            lastStatus = "SUCCESS",
            lastError = null,
        )
        val status = ProgressSyncStatusStore.fromState(state)
        assertEquals(1000L, status.lastSyncedAt)
        assertEquals(2000L, status.lastSyncAt)
        assertEquals(3, status.pendingCount)
        assertEquals("SUCCESS", status.lastStatus)
        assertNull(status.lastError)
        assertFalse(status.running)

        val runningState = state.copy(lastStatus = "PENDING")
        val runningStatus = ProgressSyncStatusStore.fromState(runningState)
        assertTrue(runningStatus.running)

        val nullStatus = ProgressSyncStatusStore.fromState(null)
        assertEquals(0, nullStatus.pendingCount)
        assertEquals("IDLE", nullStatus.lastStatus)
    }
}
