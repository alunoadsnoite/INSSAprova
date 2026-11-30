package com.inssaprova.app

import com.inssaprova.app.data.Question
import com.inssaprova.app.data.StudySession
import org.junit.Assert.assertEquals
import org.junit.Test

class ExamResultTest {
    @Test
    fun countsBlankItemsAndSeparatesMatchingTopicNamesByDiscipline() {
        val question = Question(
            1, "Português", "Enunciado", listOf("Certo", "Errado"), 0, "Explicação", topic = "Prova"
        )
        val questions = listOf(question, question.copy(id = 2), question.copy(id = 3, subject = "Direito Previdenciário"))
        val session = StudySession(
            runId = "exam", title = "Simulado", questionOrder = "[1,2,3]", choices = "[0,null,1]",
            basicItems = 2, correctPoints = 2, wrongPoints = -3,
        )
        val result = examResult(session, questions, listOf(0, null, 1))

        assertEquals(ExamScore(1, 1, 1, -1), result.overall)
        assertEquals(ExamScore(1, 0, 1, 2), result.basic)
        assertEquals(ExamScore(0, 1, 0, -3), result.specific)
        assertEquals(mapOf(Discipline.PORTUGUES to result.basic, Discipline.PREVIDENCIARIO to result.specific),
            result.topics.associate { it.discipline to it.score })
    }
}
