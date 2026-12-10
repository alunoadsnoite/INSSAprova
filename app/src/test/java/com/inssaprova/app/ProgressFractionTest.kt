package com.inssaprova.app

import org.junit.Assert.assertEquals
import org.junit.Test

class ProgressFractionTest {
    @Test fun zeroOverZeroIsZeroNotNaN() {
        assertEquals(0f, safeProgressFraction(0, 0), 0f)
        assertEquals(0f, safeProgressFraction(0f, 0f), 0f)
    }

    @Test fun zeroDenominatorIsZero() {
        assertEquals(0f, safeProgressFraction(5, 0), 0f)
        assertEquals(0f, safeProgressFraction(5, -1), 0f)
    }

    @Test fun nanAndInfinityBecomeZero() {
        assertEquals(0f, Float.NaN.safeProgress(), 0f)
        assertEquals(0f, Float.POSITIVE_INFINITY.safeProgress(), 0f)
        assertEquals(0f, Float.NEGATIVE_INFINITY.safeProgress(), 0f)
        assertEquals(0f, safeProgressFraction(Float.NaN, 10f), 0f)
        assertEquals(0f, safeProgressFraction(1f, Float.POSITIVE_INFINITY), 0f)
    }

    @Test fun normalFractionsAndClamping() {
        assertEquals(0.5f, safeProgressFraction(1, 2), 0f)
        assertEquals(1f, safeProgressFraction(30, 20), 0f)
        assertEquals(0f, safeProgressFraction(-1, 20), 0f)
        assertEquals(0.25f, 0.25f.safeProgress(), 0f)
        assertEquals(1f, 2f.safeProgress(), 0f)
    }
}
