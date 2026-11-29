package com.inssaprova.app

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class PreparationPlanTest {
    private val start = LocalDate.of(2026, 11, 29)
    private val exam = start.plusDays(210)
    @Test fun phasesAndProjection() {
        assertEquals(LocalDate.of(2027, 6, 27), exam)
        for (day in 0L..29L) assertEquals(30, preparationTarget(start, exam, start.plusDays(day)).daily)
        for (day in 30L..149L) assertEquals(50, preparationTarget(start, exam, start.plusDays(day)).daily)
        for (day in 150L..209L) assertEquals(60, preparationTarget(start, exam, start.plusDays(day)).daily)
        assertEquals(10500, projectedResolutions(start, exam))
    }
    @Test fun examDayAndPastDateHaveNoWorkload() {
        assertEquals(0, preparationTarget(start, exam, exam).daily)
        assertEquals(0, preparationTarget(start, exam, exam.plusDays(1)).daily)
        assertEquals(0, projectedResolutions(exam, start))
    }
    @Test fun shorterPlanPrioritizesFinalPhase() {
        assertEquals(60, preparationTarget(start, start.plusDays(20), start).daily)
        assertEquals(60L, preparationTarget(start, exam, exam.minusDays(60)).daysLeft)
    }
}
