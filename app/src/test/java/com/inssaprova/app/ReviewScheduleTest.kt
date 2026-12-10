package com.inssaprova.app.ui

import com.inssaprova.app.data.Attempt
import org.junit.Assert.assertEquals
import org.junit.Test

class ReviewScheduleTest {
    @Test
    fun increasesIntervalPerQuestionAndResetsAfterAnError() {
        fun answer(id: Int, correct: Boolean, day: Long) =
            Attempt(questionId = id, selectedIndex = 0, correct = correct, createdAt = day * DAY_MILLIS)

        val first = answer(1, true, 1)
        val second = answer(1, true, 2)
        val third = answer(1, true, 8)
        val error = answer(1, false, 24)
        val anotherQuestion = answer(2, true, 5)
        assertEquals(2 * DAY_MILLIS, reviewSchedule(listOf(first))[1])
        assertEquals(8 * DAY_MILLIS, reviewSchedule(listOf(second, first))[1])
        assertEquals(24 * DAY_MILLIS, reviewSchedule(listOf(third, second, first))[1])
        assertEquals(mapOf(1 to 25 * DAY_MILLIS, 2 to 6 * DAY_MILLIS),
            reviewSchedule(listOf(error, third, anotherQuestion, second, first)))
    }

    @Test
    fun correctWithDoubtReturnsWithinThreeDays() {
        fun answer(correct: Boolean, day: Long, confidence: Int?) =
            Attempt(questionId = 1, selectedIndex = 0, correct = correct, confidence = confidence, createdAt = day * DAY_MILLIS)
        val first = answer(true, 1, 3)
        val second = answer(true, 2, 3)
        val doubt = answer(true, 8, 2)
        // Sem o teto, o SM-2 espaçaria para ~16 dias; com dúvida volta em 3.
        assertEquals(11 * DAY_MILLIS, reviewSchedule(listOf(doubt, second, first))[1])
        val guess = answer(true, 8, 1)
        assertEquals(9 * DAY_MILLIS, reviewSchedule(listOf(guess, second, first))[1])
    }
}
