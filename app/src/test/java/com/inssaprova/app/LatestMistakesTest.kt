package com.inssaprova.app

import com.inssaprova.app.data.Attempt
import com.inssaprova.app.data.Question
import org.junit.Assert.assertEquals
import org.junit.Test

class LatestMistakesTest {
    private fun question(id: Int) = Question(
        id = id, subject = "Direito Previdenciário", prompt = "Questão $id",
        options = listOf("Certo", "Errado"), correctIndex = 0,
        explanation = "Explicação", topic = "Segurados",
    )

    @Test
    fun includesErrorsAndUnstableCorrectAnswers() {
        val bank = (1..4).associateWith { question(it) }
        fun attempt(id: Int, correct: Boolean, confidence: Int?, day: Long) = Attempt(
            questionId = id, selectedIndex = if (correct) 0 else 1,
            correct = correct, confidence = confidence, createdAt = day,
        )
        val attempts = listOf(
            attempt(1, false, 3, 4),
            attempt(2, true, 1, 3),
            attempt(3, true, 2, 2),
            attempt(4, true, 3, 1),
        )
        assertEquals(listOf(1, 2, 3), latestMistakes(attempts, bank).map { it.id })
    }
}
