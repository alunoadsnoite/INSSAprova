package com.inssaprova.app

import android.util.JsonReader
import com.inssaprova.app.data.readQuestion
import com.inssaprova.app.ui.QuestionCatalog
import com.inssaprova.app.ui.previdenciarioUpdates
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class PrevidenciarioUpdatesTest {
    @Test
    fun coversAllUpdateGroupsWithDistinctQuestionIds() {
        val questions = JsonReader(File("src/main/assets/questions.json").bufferedReader()).use { reader ->
            reader.beginArray()
            val rows = buildList { while (reader.hasNext()) add(reader.readQuestion()) }
            reader.endArray()
            rows
        }
        val catalog = QuestionCatalog(questions)
        assertEquals(14, previdenciarioUpdates.map { it.title }.distinct().size)
        assertEquals(previdenciarioUpdates.toSet(), catalog.updateGroups.keys)
        val ids = catalog.updateGroups.values.flatten().map { it.id }
        assertEquals(ids.size, ids.distinct().size)
        val paternity = catalog.updateGroups.getValue(previdenciarioUpdates.first()).filter { it.id in 11488..11517 }
        assertEquals(mapOf("Fácil" to 10, "Médio" to 10, "Difícil" to 10),
            paternity.groupingBy(::questionDifficulty).eachCount())
        previdenciarioUpdates.drop(1).forEach { update ->
            val levels = catalog.updateGroups.getValue(update)
                .filter { it.id in 11518..11586 }
                .groupingBy(::questionDifficulty).eachCount()
            assertEquals(update.title, 3, levels["Fácil"])
            assertEquals(update.title, 2, levels["Médio"])
        }
        val specialInsured = catalog.updateGroups.getValue(previdenciarioUpdates.last())
        assertTrue(specialInsured.any { it.id <= 11487 })
        val percentages = questions.filter { it.id in 11601..11630 }
        assertEquals(mapOf("Fácil" to 10, "Médio" to 10, "Difícil" to 10),
            percentages.groupingBy(::questionDifficulty).eachCount())
        println(previdenciarioUpdates.joinToString("\n") { "${it.title}\t${catalog.updateGroups.getValue(it).size}" })
    }
}
