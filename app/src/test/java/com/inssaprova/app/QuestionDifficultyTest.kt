package com.inssaprova.app

import com.inssaprova.app.data.Question
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class QuestionDifficultyTest {

    private fun question(id: Int, level: String?) =
        Question(
            id, "Português", "Questão $id",
            listOf("Certo", "Errado"),
            0, "Explicação",
            difficulty = level
        )

    @Test
    fun recognizesExplicitDifficulty() {
        assertEquals("Fácil", questionDifficulty(question(1, "facil")))
        assertEquals("Médio", questionDifficulty(question(2, "Médio")))
        assertEquals("Difícil", questionDifficulty(question(3, "Difícil")))
    }

    @Test
    fun recognizesLegacyAndAuthorTrainingLabels() {
        assertEquals("Fácil", questionDifficulty(question(1, "Básica")))
        assertEquals("Médio", questionDifficulty(question(2, "Média")))
        assertEquals(
            "Difícil",
            questionDifficulty(question(3, null).copy(source = "${TRAINING_PREFIX}Difícil · Tema")),
        )
    }

    @Test
    fun preservesUnclassifiedQuestions() {
        assertNull(questionDifficulty(question(1, null)))
    }

    @Test
    fun balancesExamWithoutDuplicates() {
        val questions = (1..100).map {
            question(it, when {
                it <= 40 -> "Fácil"
                it <= 80 -> "Médio"
                else -> "Difícil"
            })
        }

        val pool = balancedExamPool(questions, 30, Random(42))

        assertEquals(30, pool.size)
        assertEquals(12, pool.count { questionDifficulty(it) == "Fácil" })
        assertEquals(12, pool.count { questionDifficulty(it) == "Médio" })
        assertEquals(6, pool.count { questionDifficulty(it) == "Difícil" })
        assertEquals(30, pool.map { it.id }.distinct().size)
    }

    @Test
    fun excludesUnknownDifficultyFromMixedExam() {
        val pool = balancedExamPool(
            listOf(question(1, null)),
            10
        )

        assertTrue(pool.isEmpty())
    }
}
