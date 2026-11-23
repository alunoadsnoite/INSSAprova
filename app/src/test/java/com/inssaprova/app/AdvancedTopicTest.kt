package com.inssaprova.app

import java.io.File
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class AdvancedTopicTest {
    @Test
    fun everyDisciplineOffersItsAdvancedTopics() {
        val bank = JSONArray(File("src/main/assets/questions.json").readText())
        val groups = (0 until bank.length()).map { bank.getJSONObject(it) }
            .mapNotNull { row ->
                advancedTopic(row.optString("source"))?.let { topic ->
                    val subject = row.getString("subject")
                    assertEquals(topic, questionTopic(subject, row.getString("source")))
                    disciplineFor(subject) to topic
                }
            }.groupingBy { it }.eachCount()
        assertEquals(65, groups.size)
        assertTrue(groups.values.all { it >= 30 })
        Discipline.entries.forEach { subject ->
            assertEquals(if (subject == Discipline.PREVIDENCIARIO) 35 else 5,
                groups.keys.count { it.first == subject })
        }
        assertEquals(50, groups[Discipline.CONSTITUCIONAL to "Art. 5º — Direitos e garantias fundamentais"])
        assertEquals(50, groups[Discipline.PORTUGUES to "Crase e Regência"])
    }
}
