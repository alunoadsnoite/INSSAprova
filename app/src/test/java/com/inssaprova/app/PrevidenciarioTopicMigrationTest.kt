package com.inssaprova.app

import android.content.Context
import androidx.room.Room
import com.inssaprova.app.data.StudyDatabase
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class PrevidenciarioTopicMigrationTest {
    @Test
    fun mergesLegacyAliasesAndKeepsExistingProgress() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val name = "topic-migration.db"
        val schema = org.json.JSONObject(
            File("schemas/com.inssaprova.app.data.StudyDatabase/7.json").readText()
        ).getJSONObject("database")

        val old = context.openOrCreateDatabase(name, 0, null)
        try {
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val table = entities.getJSONObject(i)
                old.execSQL(table.getString("createSql").replace("\${TABLE_NAME}", table.getString("tableName")))
                val indices = table.getJSONArray("indices")
                for (j in 0 until indices.length()) {
                    old.execSQL(indices.getJSONObject(j).getString("createSql")
                        .replace("\${TABLE_NAME}", table.getString("tableName")))
                }
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) old.execSQL(setup.getString(i))
            old.version = 7
            val questions = listOf(
                arrayOf(1, "Direito Previdenciário", "Acidento do trabalho", "LOAS"),
                arrayOf(2, "Acidente do Trabalho", null, null),
                arrayOf(3, "Direito Previdenciário", "Acidente de Trabalho", null),
                arrayOf(4, "Direito Constitucional", "LOAS", "LOAS"),
                arrayOf(5, "Filiação e Inscrição no RGPS", "CNIS e acerto de dados", null),
            )
            questions.forEach {
                old.execSQL(
                    "INSERT INTO questions (id, subject, topic, subtopic, prompt, optionsJson, " +
                        "correctIndex, explanation, source) VALUES (?, ?, ?, ?, 'Item', " +
                        "'[\"Certo\",\"Errado\"]', 0, 'Explicação', 'Autoral')", it
                )
            }
            old.execSQL("INSERT INTO attempts (id, questionId, selectedIndex, correct, createdAt, durationMillis, confidence) " +
                "VALUES (11, 1, 1, 0, 100, 500, 3), (12, 2, 0, 1, 200, 600, 2)")
            old.execSQL("INSERT INTO question_bank VALUES (1, 261)")
            old.execSQL("INSERT INTO study_session (slot, runId, title, questionOrder, choices, position, " +
                "correctPoints, wrongPoints, finished) VALUES (1, 'run', 'Sessão', '[1,2]', '[1,null]', 0, 1, 0, 0)")
        } finally {
            old.close()
        }
        val personal = context.getSharedPreferences("error_notebook_personal", 0)
        personal.edit().putBoolean("favorite_1", true).commit()

        val db = Room.databaseBuilder(context, StudyDatabase::class.java, name)
            .addMigrations(StudyDatabase.unifyPrevidenciarioTopics, StudyDatabase.archiveQuestionVariants, StudyDatabase.addExamElapsedTime,
                StudyDatabase.addAttemptSyncId,
                StudyDatabase.uniqueAttemptSyncId,
                StudyDatabase.addRemoteBankVersion,
                StudyDatabase.addIncrementalQuestionBankSync,
                StudyDatabase.addIncrementalProgressSync,
                    StudyDatabase.addEtapa6PedagogicalFeatures,
                    StudyDatabase.addProgressDocumentCursor, StudyDatabase.addProgressRecovery).build()
        try {
            val dao = db.dao()
            val questions = dao.questions().first()
            val attempts = dao.attempts().first()
            assertEquals(2, attempts.size)
            assertTrue(attempts.all { it.syncId.isNotBlank() })
            assertEquals(2, attempts.map { it.syncId }.toSet().size)

            assertEquals(listOf(1, 2, 3, 4, 5), questions.map { it.id })
            assertTrue(questions.none { it.active })
            assertEquals(listOf("Acidente de Trabalho", "Acidente de Trabalho", "Acidente de Trabalho",
                "LOAS", "CNIS e acerto de dados"), questions.map { it.topic })
            assertEquals("Lei Orgânica da Assistência Social (LOAS)", questions.first().subtopic)
            assertEquals("LOAS", questions[3].subtopic)
            val result = diagnoseTopics(questions, attempts).single { it.topic == "Acidente de Trabalho" }
            assertEquals(TopicDiagnosis(Discipline.PREVIDENCIARIO, "Acidente de Trabalho", 3, 2, 1), result)
            val error = attempts.single { !it.correct }
            assertEquals(11L, error.id)
            assertEquals(500L, error.durationMillis?.toLong())
            assertEquals(3, error.confidence)
            val favorite = questions.single { it.id == error.questionId }
            assertTrue(personal.getBoolean("favorite_${favorite.id}", false))
            assertEquals(2, questionXpMultiplier(favorite))
            assertEquals(listOf(1, 2), dao.loadSession()?.questionIds())
            assertEquals(listOf(1, null), dao.loadSession()?.answers())
            assertEquals(null, dao.loadSession()?.examElapsedMillis)
            assertEquals(261, dao.bankVersion())
        } finally {
            db.close()
        }
    }

    @Test
    fun mapsTheEightRequestedPairs() {
        val cases = listOf(
            Triple("Acidente de Trabalho", "Acidento do trabalho", "Acidente de Trabalho"),
            Triple("Benefícios do RGPS", "Benefícios e serviços do RGPS", "Benefícios e Serviços do RGPS"),
            Triple("Contagem Recíproca", "Contagem recíproca", "Contagem Recíproca"),
            Triple("Decadência e Prescrição", "Decadência e prescrição", "Decadência e Prescrição"),
            Triple("Filiação e inscrição", "Filiação e Inscrição", "Filiação e Inscrição"),
            Triple("Leio Orgânica da Assistência Social", "LOAS", "Lei Orgânica da Assistência Social (LOAS)"),
            Triple("Segurados obrigatórios e facultativos", "  Segurados obrigatórios e facultativos  ",
                "Segurados Obrigatórios e Facultativos"),
            Triple("Sindróme de Talidomida", "Pensão Especial - Talidomida", "Pensão Especial – Síndrome da Talidomida"),
        )
        cases.forEach { (first, second, expected) ->
            assertEquals(expected, unifiedPrevidenciarioTopic(first))
            assertEquals(expected, unifiedPrevidenciarioTopic(second))
        }
    }
}
