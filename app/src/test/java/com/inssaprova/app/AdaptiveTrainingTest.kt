package com.inssaprova.app

import com.inssaprova.app.data.Question
import org.junit.Assert.*
import org.junit.Test

class AdaptiveTrainingTest {

    private fun question(
        id: Int,
        subject: String,
        level: String
    ) = Question(
        id, subject, "Questão $id",
        listOf("Certo", "Errado"),
        0, "Explicação",
        topic = "Assunto de teste",
        difficulty = level
    )

    @Test
    fun prioritizesPrevidenciario() {
        val questions = listOf(
            question(1, "Português", "Fácil"),
            question(2, "Direito Previdenciário", "Fácil")
        )

        val result = requireNotNull(
            recommendTraining(
                questions, emptyList(), emptyMap(), 1000L
            )
        )

        assertEquals(
            Discipline.PREVIDENCIARIO,
            result.discipline
        )
    }

    @Test
    fun startsUnstudiedTopicsWithEasyQuestions() {
        val questions = listOf(
            question(1, "Português", "Difícil"),
            question(2, "Português", "Médio"),
            question(3, "Português", "Fácil")
        )

        val result = requireNotNull(
            recommendTraining(
                questions, emptyList(), emptyMap(), 1000L
            )
        )

        assertEquals(3, result.pool.first().id)
        assertEquals(
            "Assunto ainda não estudado",
            result.reason
        )
    }

    @Test
    fun overdueReviewComesFirst() {
        val questions = listOf(
            question(1, "Português", "Fácil"),
            question(2, "Português", "Difícil")
        )

        val result = requireNotNull(
            recommendTraining(
                questions, emptyList(),
                mapOf(2 to 500L), 1000L
            )
        )

        assertEquals(2, result.pool.first().id)
        assertEquals(2, result.pool.size)
        assertEquals(1, result.due)
    }
}
