package com.inssaprova.app

import java.time.LocalDate
import java.time.temporal.ChronoUnit

internal data class PreparationTarget(val daily: Int, val daysLeft: Long)

internal fun preparationTarget(start: LocalDate, exam: LocalDate, today: LocalDate): PreparationTarget {
    val remaining = ChronoUnit.DAYS.between(today, exam).coerceAtLeast(0)
    val elapsed = ChronoUnit.DAYS.between(start, today).coerceAtLeast(0)
    val daily = when {
        !today.isBefore(exam) -> 0
        remaining <= 60 -> 60
        elapsed < 30 -> 30
        else -> 50
    }
    return PreparationTarget(daily, remaining)
}

internal fun projectedResolutions(start: LocalDate, exam: LocalDate): Int {
    val days = ChronoUnit.DAYS.between(start, exam).coerceIn(0, 3650).toInt()
    return (0 until days).sumOf { preparationTarget(start, exam, start.plusDays(it.toLong())).daily }
}
