package com.inssaprova.app

import com.inssaprova.app.data.Attempt
import com.inssaprova.app.data.Question
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuidedStudyTest {
    private fun question(id: Int, topic: String = "Segurados") =
        Question(id, "Direito Previdenciário", "Texto", listOf("Certo", "Errado"), 0, "Comentário", topic = topic)

    private fun attempt(id: Int, correct: Boolean, at: Long) =
        Attempt(questionId = id, selectedIndex = if (correct) 0 else 1, correct = correct, createdAt = at)

    @Test fun prioritizesDueReviewAndKeepsLessonOnOneTopic() {
        val rows = listOf(question(1, "Benefícios"), question(2), question(3), question(4), question(5))
        val lesson = nextGuidedLesson(rows, listOf(attempt(2, true, 50)), mapOf(2 to 100L), 100L)
        assertEquals(listOf(2, 3, 4), lesson?.questions?.map { it.id })
        assertEquals("Revisão programada", lesson?.reason)
    }

    @Test fun doesNotBringFutureReviewsForwardOrRepeatResolvedErrors() {
        val rows = listOf(question(1), question(2))
        val attempts = listOf(attempt(1, false, 1), attempt(1, true, 3), attempt(2, false, 2))
        assertNull(nextGuidedLesson(rows, attempts, mapOf(2 to 100L), 99))
        assertEquals(listOf(2), nextGuidedLesson(rows, attempts, emptyMap(), 99)?.questions?.map { it.id })
    }

    @Test fun guidedTitleUsesCircuitoAndRecognizesLegacyTrilha() {
        assertEquals("Circuito de Estudo · ", guidedStudyPrefix)
        assertEquals(true, "Circuito de Estudo · Benefícios".isGuidedStudyTitle())
        assertEquals(true, "Trilha de estudo · Benefícios".isGuidedStudyTitle())
        assertEquals("Benefícios", "Trilha de estudo · Benefícios".stripGuidedStudyPrefix())
        assertEquals(
            "Circuito de Estudo · Benefícios",
            "Trilha de estudo · Benefícios".guidedStudyDisplayTitle(),
        )
        assertEquals("Simulado", "Simulado".guidedStudyDisplayTitle())
    }

    @Test fun flashcardsUseOnlyStudiedActiveCanonicalQuestions() {
        val rows = listOf(question(1), question(2), question(3).copy(active = false), question(4).copy(canonicalId = 1))
        val attempts = listOf(attempt(1, true, 1), attempt(1, false, 5), attempt(3, true, 3), attempt(4, true, 4))
        assertEquals(listOf(1), studiedQuestionsForCards(rows, attempts).map { it.id })
    }
}
