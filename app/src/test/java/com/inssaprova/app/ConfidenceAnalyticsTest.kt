package com.inssaprova.app

import com.inssaprova.app.data.Attempt
import org.junit.Assert.*
import org.junit.Test

class ConfidenceAnalyticsTest {

    private fun attempt(
        id: Int,
        correct: Boolean,
        confidence: Int?,
        time: Long = 100L
    ) = Attempt(
        questionId = id,
        selectedIndex = 0,
        correct = correct,
        confidence = confidence,
        createdAt = time
    )

    @Test
    fun identifiesFalseCertainty() {
        val result = confidenceStatistics(
            listOf(attempt(1, false, 3))
        )

        assertEquals(1, result.falseCertainty)
        assertEquals(0, result.certainCorrect)
    }

    @Test
    fun identifiesGuessedCorrectAnswers() {
        val result = confidenceStatistics(
            listOf(attempt(1, true, 1))
        )

        assertEquals(1, result.guessedCorrect)
        assertEquals(30, result.mastery)
    }

    @Test
    fun identifiesDoubtfulCorrectAnswers() {
        val result = confidenceStatistics(
            listOf(attempt(1, true, 2))
        )

        assertEquals(1, result.doubtfulCorrect)
        assertEquals(70, result.mastery)
    }

    @Test
    fun preservesLegacyAttempts() {
        val result = confidenceStatistics(
            listOf(attempt(1, true, null))
        )

        assertEquals(1, result.unknownConfidence)
        assertEquals(70, result.mastery)
        assertFalse(result.reliable)
    }

    @Test
    fun usesLatestAttemptOnly() {
        val result = confidenceStatistics(
            listOf(
                attempt(1, false, 3, 100L),
                attempt(1, true, 3, 200L)
            )
        )

        assertEquals(1, result.total)
        assertEquals(0, result.falseCertainty)
        assertEquals(1, result.certainCorrect)
        assertEquals(100, result.mastery)
    }

    @Test
    fun calculatesMastery() {
        val result = confidenceStatistics(
            listOf(
                attempt(1, true, 3),
                attempt(2, true, 2),
                attempt(3, true, 1),
                attempt(4, false, 3),
                attempt(5, true, 3)
            )
        )

        assertEquals(60, result.mastery)
        assertTrue(result.reliable)
    }

    @Test
    fun handlesEmptyHistory() {
        val result = confidenceStatistics(emptyList())

        assertEquals(0, result.total)
        assertNull(result.mastery)
        assertFalse(result.reliable)
    }

    @Test
    fun prioritizesConceptualErrors() {
        assertTrue(
            confidenceReviewPriority(attempt(1, false, 3)) >
            confidenceReviewPriority(attempt(2, false, 2))
        )
    }

    @Test
    fun prioritizesGuessesOverCertainCorrectAnswers() {
        assertTrue(
            confidenceReviewPriority(attempt(1, true, 1)) >
            confidenceReviewPriority(attempt(2, true, 3))
        )
    }
}
