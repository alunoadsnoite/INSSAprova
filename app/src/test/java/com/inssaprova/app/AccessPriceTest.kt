package com.inssaprova.app

import org.junit.Assert.assertEquals
import org.junit.Test

class AccessPriceTest {
    @Test fun currentPriceMatchesSite() {
        // Site/Kiwify em dez/2026: R$ 24,90 vitalício.
        assertEquals("R$ 24,90", accessPriceLabel())
    }
}
