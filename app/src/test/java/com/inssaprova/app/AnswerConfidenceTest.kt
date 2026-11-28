package com.inssaprova.app

import org.junit.Assert.assertEquals
import org.junit.Test

class AnswerConfidenceTest {

    @Test
    fun correctWithCertainty() {
        assertEquals(5, confidenceReviewGrade(true, 3))
    }

    @Test
    fun correctWithDoubt() {
        assertEquals(4, confidenceReviewGrade(true, 2))
    }

    @Test
    fun correctByGuessing() {
        assertEquals(3, confidenceReviewGrade(true, 1))
    }

    @Test
    fun wrongWithCertainty() {
        assertEquals(0, confidenceReviewGrade(false, 3))
    }

    @Test
    fun wrongWithDoubt() {
        assertEquals(2, confidenceReviewGrade(false, 2))
    }

    @Test
    fun wrongByGuessing() {
        assertEquals(2, confidenceReviewGrade(false, 1))
    }

    @Test
    fun legacyHistoryRemainsCompatible() {
        assertEquals(5, confidenceReviewGrade(true, null))
        assertEquals(2, confidenceReviewGrade(false, null))
    }
}
