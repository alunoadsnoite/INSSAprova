package com.inssaprova.app

import com.inssaprova.app.data.Question
import java.time.LocalDate
import java.time.ZoneId

internal val studyDayZone: ZoneId = ZoneId.of("America/Fortaleza")

internal fun questionOfTheDay(questions: List<Question>, date: LocalDate): Question? {
    val active = questions.filter { it.active && it.canonicalId == null }
    val preferred = active.filter { it.subject == "Direito Previdenciário" }
    val pool = preferred.ifEmpty { active }.sortedBy { it.id }
    if (pool.isEmpty()) return null
    val index = Math.floorMod(date.toEpochDay(), pool.size.toLong()).toInt()
    return pool[index]
}
