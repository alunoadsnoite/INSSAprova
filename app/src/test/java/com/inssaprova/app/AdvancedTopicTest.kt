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
    fun trainingCoversOriginalTopicsAndNewPaternityTopic() {
        val asset = JSONArray(File("src/main/assets/questions.json").readText())
        val rows = List(asset.length()) { asset.getJSONObject(it) }
        assertTrue(rows.size >= 11_053)
        assertEquals(rows.size, rows.map { it.getInt("id") }.toSet().size)
        val originalTopics = rows.mapNotNull { row ->
            advancedTopic(row.optString("source"))?.let { row.getString("subject") to it }
        }.toSet()
        val paternity = rows.filter {
            it.optString("topic") == "Salário-paternidade e licença-paternidade" &&
                trainingLevel(it.optString("source")) != null
        }
        assertEquals(55, paternity.size)
        assertEquals(
            mapOf("Fácil" to 15, "Médio" to 20, "Difícil" to 20),
            paternity.groupingBy { trainingLevel(it.getString("source")) }.eachCount(),
        )
        assertTrue(paternity.all { it.getString("legalReference").isNotBlank() })
        val newItems = (rows - paternity.toSet()).filter { trainingLevel(it.optString("source")) != null }
        // 3.2.0 added a 25-item training batch to 20 previdenciário topics (5 easy, 10 medium,
        // 10 hard). The 18 training topics that are not in the advanced catalog must keep
        // their 5 easy items, while the 65 catalog topics keep 10 (Financiamento also received
        // the new batch, reaching 15).
        assertEquals(1_235, newItems.size)
        val levels = newItems.groupBy { trainingLevel(it.getString("source")) }
        val easy = levels.getValue("Fácil").groupingBy { row ->
            val subject = row.getString("subject")
            subject to questionTopic(subject, row.getString("source"))
        }.eachCount()
        assertEquals(83, easy.keys.size)
        assertTrue(easy.keys.containsAll(originalTopics))
        assertEquals(18, (easy.keys - originalTopics).size)
        val expectedEasyCounts = easy.keys.associateWith { key ->
            when {
                key == "Direito Previdenciário" to "Financiamento da Seguridade Social" -> 15
                key in originalTopics -> 10
                else -> 5
            }
        }
        assertEquals(expectedEasyCounts, easy)
        val medium = levels.getValue("Médio")
        assertEquals(300, medium.size)
        assertTrue(medium.all { disciplineFor(it.getString("subject")) == Discipline.PREVIDENCIARIO })
        assertEquals(26, medium.groupBy { it.getString("source") }.size)
        val hard = levels.getValue("Difícil")
        assertEquals(190, hard.size)
        assertTrue(hard.all { disciplineFor(it.getString("subject")) == Discipline.PREVIDENCIARIO })
        assertEquals(19, hard.groupBy { it.getString("source") }.size)
        assertTrue(hard.groupBy { it.getString("source") }.values.all { it.size == 10 })
        assertTrue(levels.getValue("Fácil").all { row ->
            val options = row.getJSONArray("options")
            options.length() == 2 && List(options.length()) { options.getString(it) }.toSet().size == 2
        })
        val fourOptionItems = (medium + hard).filter { it.getJSONArray("options").length() == 4 }
        assertEquals(380, fourOptionItems.size)
        assertTrue(fourOptionItems.all { row ->
            val options = row.getJSONArray("options")
            List(options.length()) { options.getString(it) }.toSet().size == options.length()
        })
        assertTrue((medium + hard).all { it.getJSONArray("options").length() in setOf(2, 4) })
    }
}
