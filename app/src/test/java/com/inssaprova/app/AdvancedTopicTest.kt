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
    @Test
    fun newQuestionsCoverEveryExistingTopicAndOnlyPrevidenciarioAtMediumLevel() {
        val asset = JSONArray(File("src/main/assets/questions.json").readText())
        val rows = List(asset.length()) { asset.getJSONObject(it) }
        assertEquals(11_184, rows.size)
        assertEquals(rows.size, rows.map { it.getInt("id") }.toSet().size)
        val originalTopics = rows.mapNotNull { row ->
            advancedTopic(row.optString("source"))?.let { row.getString("subject") to it }
        }.toSet()
        val newItems = rows.filter { trainingLevel(it.optString("source")) != null }
        assertEquals(1_000, newItems.size)
        val levels = newItems.groupBy { trainingLevel(it.getString("source")) }
        val easy = levels.getValue("Fácil").groupingBy { row ->
            val subject = row.getString("subject")
            subject to questionTopic(subject, row.getString("source"))
        }.eachCount()
        assertEquals(originalTopics, easy.keys)
        assertEquals(setOf(10), easy.values.toSet())
        val medium = levels.getValue("Médio")
        assertEquals(350, medium.size)
        assertTrue(medium.all { disciplineFor(it.getString("subject")) == Discipline.PREVIDENCIARIO })
        assertEquals(7, medium.groupBy { it.getString("source") }.size)
        assertTrue(newItems.all { it.getJSONArray("options").toString() == """["Certo","Errado"]""" })
    }
}
