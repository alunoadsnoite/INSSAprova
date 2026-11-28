package com.inssaprova.app

import com.inssaprova.app.data.Attempt
import com.inssaprova.app.data.Question
import org.junit.Assert.*
import org.junit.Test

class ConfidenceIntegrationTest {

    private val now = 1000000L

    private fun question(id: Int) = Question(
        id = id,
        subject = "Direito Previdenciário",
        prompt = "Questão $id",
        options = listOf("Certo", "Errado"),
        correctIndex = 0,
        explanation = "Explicação",
        topic = "Segurados"
    )

    private fun attempt(
        id: Int,
        correct: Boolean,
        confidence: Int?
    ) = Attempt(
        questionId = id,
        selectedIndex = if (correct) 0 else 1,
        correct = correct,
        confidence = confidence,
        createdAt = now - 1000
    )

    @Test
    fun adaptivePlanPrioritizesFalseCertainty() {
        val questions = (1..10).map { question(it) }

        val attempts = listOf(
            attempt(1, false, 3),
            attempt(2, false, 2),
            attempt(3, true, 1)
        )

        val plan = createAdaptiveStudyPlan(
            questions, attempts, emptyMap(), 10, now
        )

        assertEquals(1, plan.review.first().id)
        assertEquals(10, plan.total)
        assertEquals(10, plan.pool.distinctBy { it.id }.size)
    }

    @Test
    fun adaptivePlanReviewsGuessedAnswers() {
        val questions = (1..10).map { question(it) }

        val plan = createAdaptiveStudyPlan(
            questions,
            listOf(attempt(1, true, 1)),
            emptyMap(),
            10,
            now
        )

        assertTrue(plan.review.any { it.id == 1 })
    }

    @Test
    fun recommendsFalseCertaintyReview() {
        val result = recommendTraining(
            listOf(question(1)),
            listOf(attempt(1, false, 3)),
            emptyMap(),
            now
        )

        assertNotNull(result)
        assertEquals(
            "Erros cometidos com certeza",
            result?.reason
        )
        assertEquals(1, result?.pool?.first()?.id)
    }

    @Test
    fun recommendsUnstableKnowledgeReview() {
        val result = recommendTraining(
            listOf(question(1)),
            listOf(attempt(1, true, 1)),
            emptyMap(),
            now
        )

        assertNotNull(result)
        assertEquals(
            "Conhecimento ainda instável",
            result?.reason
        )
    }

    @Test
    fun doesNotRecommendStableKnowledgeWithoutPendingReview() {
        val result = recommendTraining(
            listOf(question(1)),
            listOf(attempt(1, true, 3)),
            emptyMap(),
            now
        )

        assertNull(result)
    }
}
