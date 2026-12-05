package com.inssaprova.app.data

import android.content.Context
import androidx.room.Room
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class QuestionBankMigration15Test {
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
            // Verificar que as novas tabelas existem
            assertNull(db.dao().progressSyncState("any-uid"))

            // Dados antigos preservados
            val question = db.dao().findQuestions(listOf(1)).single()
            assertEquals("Questão antiga", question.prompt)

            val attempt = db.dao().attempts().first().single()
            assertEquals("sync-old", attempt.syncId)
            assertTrue(attempt.correct)

            // Salvar e ler ProgressSyncState
            db.dao().saveProgressSyncState(
                ProgressSyncState(
                    uid = "user-1",
                    lastSyncedAt = 1000L,
                    lastSyncedDocumentId = "123",
                    lastSyncAt = 2000L,
                    pendingCount = 5,
                    lastStatus = "SUCCESS",
                    lastError = null,
                )
            )
            val savedState = db.dao().progressSyncState("user-1")
            assertNotNull(savedState)
            assertEquals("user-1", savedState!!.uid)
            assertEquals(5, savedState!!.pendingCount)
            assertEquals("123", savedState.lastSyncedDocumentId)
            assertNull(savedState.recoveryDocumentId)
            assertEquals(listOf("sync-old"), db.dao().unconfirmedProgress("user-1").map { it.syncId })
            db.dao().confirmProgress(listOf(ProgressReceipt("user-1", "sync-old")))
            assertTrue(db.dao().unconfirmedProgress("user-1").isEmpty())
            assertEquals(listOf("sync-old"), db.dao().unconfirmedProgress("user-2").map { it.syncId })

            // Isolamento por UID
            assertNull(db.dao().progressSyncState("user-2"))

            // PendingProgressOperation isolado por UID
            db.dao().savePendingProgressOperation(
                PendingProgressOperation(
                    syncId = "op-1",
                    uid = "user-1",
                    operationType = "UPLOAD",
                    attemptData = "{\"questionId\":1}",
                    createdAt = 3000L,
                )
            )
            assertEquals(1, db.dao().pendingProgressCount("user-1"))
            assertEquals(0, db.dao().pendingProgressCount("user-2"))
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun migratesFrom13To15PreservingAllData() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val name = "migration-13-15.db"
        context.deleteDatabase(name)
        val schema = JSONObject(
            File("schemas/com.inssaprova.app.data.StudyDatabase/13.json").readText()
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
            // Inserir dados de versão 13
            old.execSQL(
                "INSERT INTO questions (id, subject, prompt, optionsJson, correctIndex, explanation, " +
                    "source, sourceType, topic, discipline, subtopic, difficulty, legalReference, active, canonicalId) " +
                    "VALUES (1, 'Direito Previdenciário', 'Questão v13', '[\"A\",\"B\"]', 1, 'Explicação', " +
                    "'Autoral', 'AUTORAL', 'Benefícios', NULL, NULL, NULL, NULL, 1, NULL)"
            )
            old.execSQL(
                "INSERT INTO attempts (id, questionId, selectedIndex, correct, createdAt, durationMillis, " +
                    "confidence, syncId) " +
                    "VALUES (10, 1, 1, 1, 100, 200, 3, 'sync-v13')"
            )
            old.execSQL("INSERT INTO question_bank (slot, version, remoteVersion) VALUES (1, 274, 'old')")
            old.execSQL(
                "INSERT INTO study_session (slot, runId, title, questionOrder, choices, position, " +
                    "deadlineMillis, correctPoints, wrongPoints, finished, basicItems, flaggedPositions, " +
                    "examElapsedMillis) " +
                    "VALUES (1, 'run-1', 'Sessão', '[1]', '[1]', 0, NULL, 1, -1, 0, 0, '[]', NULL)"
            )
            old.version = 13
        } finally {
            old.close()
        }

        val db = Room.databaseBuilder(context, StudyDatabase::class.java, name)
            .addMigrations(
                StudyDatabase.addIncrementalQuestionBankSync,
                StudyDatabase.addIncrementalProgressSync,
                    StudyDatabase.addEtapa6PedagogicalFeatures,
                    StudyDatabase.addProgressDocumentCursor, StudyDatabase.addProgressRecovery
            )
            .build()
        try {
            // Verificar que migrou completamente
            val question = db.dao().findQuestions(listOf(1)).single()
            assertEquals("Questão v13", question.prompt)

            val attempt = db.dao().attempts().first().single()
            assertEquals("sync-v13", attempt.syncId)
            assertTrue(attempt.correct)

            val session = db.dao().loadSession()
            assertNotNull(session)
            assertEquals("run-1", session!!.runId)

            // Tabelas de progresso existem mas estão vazias
            assertNull(db.dao().progressSyncState("any-uid"))
            assertEquals(0, db.dao().pendingProgressCount("any-uid"))
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}
