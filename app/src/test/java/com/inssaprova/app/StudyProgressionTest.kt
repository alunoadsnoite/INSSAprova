package com.inssaprova.app

import org.junit.Assert.assertEquals
import org.junit.Test

class StudyProgressionTest {
    @Test fun levelsAndRanksUseTheSameThresholds() {
        assertEquals(1, studyLevel(749))
        assertEquals(2, studyLevel(750))
        assertEquals("Estudante", studyRank(6749))
        assertEquals("Dedicado", studyRank(6750))
        assertEquals(10, studyLevel(6750))
        assertEquals("Mestre dos estudos", studyRank(29250))
        assertEquals(40, studyLevel(29250))
        assertEquals("Mentor dos estudos", studyRank(40500))
        assertEquals("Lenda dos estudos", studyRank(55500))
    }
}
