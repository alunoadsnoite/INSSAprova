package com.inssaprova.app

import com.inssaprova.app.data.Question
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuestionOfTheDayTest {
    private fun row(id: Int, subject: String = "Direito Previdenciário") =
        Question(id, subject, "Enunciado", listOf("Certo", "Errado"), 0, "Explicação")

    @Test fun prioritizesSocialSecurityAndIgnoresAliasesAndInactiveRows() {
        val rows = listOf(row(30), row(2, "Português"), row(10), row(1).copy(canonicalId = 10), row(4).copy(active = false))
        val epoch = LocalDate.ofEpochDay(0)
        assertEquals(10, questionOfTheDay(rows, epoch)?.id)
        assertEquals(30, questionOfTheDay(rows.reversed(), epoch.minusDays(1))?.id)
        assertEquals(2, questionOfTheDay(listOf(rows[1]), epoch)?.id)
        assertNull(questionOfTheDay(emptyList(), epoch))
    }

    @Test fun changesDateAtMidnightInFortaleza() {
        assertEquals("2026-12-04", Instant.parse("2026-12-05T02:59:59Z").atZone(studyDayZone).toLocalDate().toString())
        assertEquals("2026-12-05", Instant.parse("2026-12-05T03:00:00Z").atZone(studyDayZone).toLocalDate().toString())
    }
}
