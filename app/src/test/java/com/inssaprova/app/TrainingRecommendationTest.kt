package com.inssaprova.app

import com.inssaprova.app.data.Attempt
import com.inssaprova.app.data.Question
import com.inssaprova.app.ui.DAY_MILLIS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrainingRecommendationTest {
    @Test
    fun prioritizesDueItemsAndCountsOnlyFirstAttemptsInRecentAccuracy() {
        val now = 100 * DAY_MILLIS
        val questions = (1..7).map { Question(it, "Português", "Item", listOf("Certo", "Errado"),
            0, "Explicação", topic = "Crase") }
        val first = (1..5).map {
            Attempt(questionId = it, selectedIndex = 1, correct = false, createdAt = now - DAY_MILLIS)
        }
        val retry = Attempt(questionId = 1, selectedIndex = 0, correct = true, createdAt = now)
        assertNull(recommendTraining(questions, listOf(retry) + first.take(1), emptyMap(), now))
        val recommendation = requireNotNull(recommendTraining(questions, listOf(retry) + first,
            mapOf(5 to now, 1 to (now + DAY_MILLIS)), now))
        assertEquals(5, recommendation.recentErrors)
        assertEquals(5, recommendation.recentFirstAttempts)
        assertEquals(1, recommendation.due)
        assertEquals(listOf(5, 6, 7), recommendation.pool.map { it.id })
    }
}
