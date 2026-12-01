package com.inssaprova.app

import android.util.JsonReader
import com.inssaprova.app.data.QuestionSource
import com.inssaprova.app.data.readQuestion
import com.inssaprova.app.ui.QuestionCatalog
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class Autoral210ImportTest {
    @Test fun supplementalBankIsImportedAndAvailableInAuthorAndExamCatalogs() {
        val questions = JsonReader(File("src/main/assets/questions_autoral_210.json").reader()).use { reader ->
            reader.beginArray()
            val rows = buildList { while (reader.hasNext()) add(reader.readQuestion()) }
            reader.endArray()
            rows
        }
        val catalog = QuestionCatalog(questions)
        assertEquals(300, catalog.authorQuestions.size)
        assertEquals(300, catalog.examQuestions.size)
        assertEquals(300, questions.map { it.id }.toSet().size)
        assertTrue(questions.all { it.sourceType == QuestionSource.AUTORAL })
        assertEquals(180, questions.count { disciplineFor(it.subject) == Discipline.PREVIDENCIARIO })
        listOf("Fácil", "Médio", "Difícil").forEach { level ->
            assertEquals(100, questions.count { questionDifficulty(it) == level })
        }
        questions.forEach { question ->
            assertEquals(
                "Tópico incorreto na questão ${question.id}",
                canonicalQuestionTopic(
                    question.subject,
                    questionTopic(question.subject, question.source)
                ),
                question.topic
            )
        }
    }
}
