package com.inssaprova.app

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class AccessPriceTest {
    @Test fun priceBeforeDeadline() {
        assertEquals("R$ 20", accessPriceLabel(LocalDate.of(2026, 12, 14)))
    }

    @Test fun priceAfterDeadline() {
        assertEquals("R$ 24,90", accessPriceLabel(LocalDate.of(2026, 12, 15)))
    }
}
