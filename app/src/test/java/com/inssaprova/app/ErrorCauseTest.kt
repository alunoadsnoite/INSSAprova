package com.inssaprova.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorCauseTest {
    @Test fun canonicalCausesCoverAnalysisList() {
        assertTrue(errorCauses.containsAll(
            listOf("Desatenção", "Interpretação", "Conteúdo", "Lei desatualizada")))
    }
    @Test fun legacyReasonsMapToCanonical() {
        assertEquals("Desatenção", canonicalErrorCause("Falta de atenção"))
        assertEquals("Interpretação", canonicalErrorCause("Interpretei incorretamente"))
        assertEquals("Conteúdo", canonicalErrorCause("Não conhecia o conteúdo"))
        assertEquals("Lei desatualizada", canonicalErrorCause("Lei desatualizada"))
    }
}
