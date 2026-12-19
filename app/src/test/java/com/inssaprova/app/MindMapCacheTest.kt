package com.inssaprova.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MindMapCacheTest {
    @Test fun correctedMapsAre98AndUnique() {
        // Auditoria de 19/12/2026: 95 graves + 2 pontuais + duplicata única.
        assertEquals(98, correctedMindMaps20261219.size)
        assertTrue("previdenciario-44-1.webp" in correctedMindMaps20261219)
        // etica-6 é duplicata de etica-4: decisão separada, fora da correção.
        assertFalse("etica-6-1.webp" in correctedMindMaps20261219)
    }

    @Test fun correctedMapWithoutMarkerIsStale() {
        assertTrue(mindMapCacheStale("previdenciario-44-1.webp", markerExists = false))
        assertFalse(mindMapCacheStale("previdenciario-44-1.webp", markerExists = true))
    }

    @Test fun uncorrectedMapIsNeverStale() {
        assertFalse(mindMapCacheStale("administrativo-5-1.webp", markerExists = false))
        assertFalse(mindMapCacheStale("administrativo-5-1.webp", markerExists = true))
    }
}
