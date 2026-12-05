package com.inssaprova.app.data

import android.content.Context
import androidx.room.Room
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class QuestionBankMigration14Test {
    @Test
    fun migratesFrom14To15AndCreatesProgressSyncTables() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val name = "migration-14-15.db"
        context.deleteDatabase(name)
        val schema = JSONObject(
            File("schemas/com.inssaprova.app.data.StudyDatabase/14.json").readText()
        ).getJSONObject("database")

        val old = context.openOrCreateDatabase(name, 0, null)
        try {
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val table = entities.getJSONObject(i)
                old.execSQL(
                    table.getString("createSql")
                        .replace("\${TABLE_NAME}", table.getString("tableName"))
                )
                val indices = table.getJSONArray("indices")
                for (j in 0 until indices.length()) {
                    old.execSQL(
                        indices.getJSONObject(j).getString("createSql")
                            .replace("\${TABLE_NAME}", table.getString("tableName"))
                    )
                }
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) old.execSQL(setup.getString(i))
            old.execSQL(
                "INSERT INTO questions (id, subject, prompt, optionsJson, correctIndex, explanation, " +
                    "source, sourceType, topic, discipline, subtopic, difficulty, legalReference, active, canonicalId, packId) " +
                    "VALUES (1, 'Direito Previdenciário', 'Questão antiga', '[\"A\",\"B\"]', 1, 'Explicação', " +
                    "'Autoral', 'AUTORAL', 'Benefícios', NULL, NULL, NULL, NULL, 1, NULL, NULL)"
            )
            old.execSQL(
                "INSERT INTO attempts (id, questionId, selectedIndex, correct, createdAt, durationMillis, " +
                    "confidence, syncId, questionCorrectIndex) " +
                    "VALUES (10, 1, 1, 1, 100, 200, 3, 'sync-old', NULL)"
            )
            old.execSQL("INSERT INTO question_bank (slot, version, remoteVersion) VALUES (1, 274, 'old')")
            old.execSQL(
                "INSERT INTO question_sync_state (slot, remoteVersion, manifestVersion, lastCheckAt, " +
                    "lastSuccessAt, lastStatus, lastError, totalQuestions, newQuestions, revisedQuestions, " +
                    "removedQuestions, progressDone, progressTotal, legacy, runningSince, nextRetryAt) " +
                    "VALUES (1, 'version', 'manifest', 100, 200, 'IDLE', NULL, 1, 0, 0, 0, 0, 0, 1, NULL, NULL)"
            )
            old.execSQL(
                "INSERT INTO question_pack_state (packId, manifestVersion, hash, count, `index`, " +
                    "firstId, lastId, appliedAt) " +
                    "VALUES ('p1', 'manifest', 'hash', 1, 0, 1, 1, 1)"
            )
            old.execSQL(
                "INSERT INTO question_pack_staging (packId, manifestVersion, hash, count, `index`, " +
                    "questionsJSON, verified, downloadedAt) " +
                    "VALUES ('p1', 'manifest', 'hash', 1, 0, '[{\"id\":1}]', 1, 100)"
            )
            old.version = 14
        } finally {
            old.close()
        }

        val db = Room.databaseBuilder(context, StudyDatabase::class.java, name)
            .addMigrations(StudyDatabase.addIncrementalProgressSync,
                StudyDatabase.addEtapa6PedagogicalFeatures,
                StudyDatabase.addProgressDocumentCursor, StudyDatabase.addProgressRecovery)
            .build()
        try {
            // Verificar que as novas tabelas foram criadas
            val progressState = db.dao().progressSyncState("any-uid")
            assertNull(progressState) // Nenhum estado salvo ainda

            // Verificar que dados antigos foram preservados
            val question = db.dao().findQuestions(listOf(1)).single()
            assertNull(question.packId)
            assertEquals("Questão antiga", question.prompt)

            val attempt = db.dao().attempts().first().single()
            assertEquals("sync-old", attempt.syncId)
            assertTrue(attempt.correct)
            assertNull(attempt.questionCorrectIndex)

            // Verificar que pode salvar e ler ProgressSyncState
            db.dao().saveProgressSyncState(
                ProgressSyncState(
                    uid = "user-1",
                    lastSyncedAt = 1000L,
                    lastSyncAt = 2000L,
                    pendingCount = 5,
                    lastStatus = "SUCCESS",
                    lastError = null,
                )
            )
            val savedState = db.dao().progressSyncState("user-1")
            assertEquals("user-1", savedState!!.uid)
            assertEquals(1000L, savedState.lastSyncedAt)
            assertEquals(5, savedState.pendingCount)
            assertEquals("SUCCESS", savedState.lastStatus)

            // Verificar que pode salvar e ler PendingProgressOperation
            db.dao().savePendingProgressOperation(
                PendingProgressOperation(
                    syncId = "op-1",
                    uid = "user-1",
                    operationType = "UPLOAD",
                    attemptData = "{\"questionId\":1,\"selectedIndex\":0}",
                    createdAt = 3000L,
                )
            )
            val pending = db.dao().pendingProgressOperationsForUid("user-1")
            assertEquals(1, pending.size)
            assertEquals("op-1", pending.first().syncId)
            assertEquals("user-1", pending.first().uid)
            assertEquals(1, db.dao().pendingProgressCount("user-1"))

            // Verificar isolamento por UID
            val pendingOther = db.dao().pendingProgressOperationsForUid("user-2")
            assertEquals(0, pendingOther.size)

            // Limpar por UID
            db.dao().deletePendingProgressOperationsForUid("user-1")
            assertEquals(0, db.dao().pendingProgressCount("user-1"))
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}
