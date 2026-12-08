package com.inssaprova.app

import com.inssaprova.app.data.Attempt
import com.inssaprova.app.data.Question
import java.util.Calendar

internal data class ErrorMissionProgress(val reviewedToday: Int, val criticalRecovered: Int, val recoveryXp: Int)

internal fun errorMissionProgress(attempts: List<Attempt>, now: Long, bank: Map<Int, Question> = emptyMap()): ErrorMissionProgress {
    val start = Calendar.getInstance().apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    var reviewed = 0
    var criticalRecovered = 0
    var xp = 0
    for ((questionId, rows) in attempts.groupBy { it.questionId }) {
        val multiplier = questionXpMultiplier(bank[questionId])
        var wrong = 0
        var right = 0
        var hadError = false
        var critical = false
        var recovered = false
        var recoveredCritical = false
        var reviewedToday = false
        for (attempt in rows.sortedWith(compareBy<Attempt> { it.createdAt }.thenBy { it.id })) {
            if (attempt.createdAt > now) continue
            if (hadError && attempt.createdAt >= start) reviewedToday = true
            if (attempt.correct) {
                right++
                wrong = 0
                if (hadError && right >= 3) {
                    recovered = true
                    if (critical) recoveredCritical = true
                }
            } else {
                hadError = true
                right = 0
                wrong++
                if (wrong >= 3) critical = true
            }
        }
        if (reviewedToday) reviewed++
        if (recovered) xp += 10 * multiplier
        if (recoveredCritical) { criticalRecovered++; xp += 10 * multiplier }
    }
    return ErrorMissionProgress(reviewed, criticalRecovered, xp)
}
