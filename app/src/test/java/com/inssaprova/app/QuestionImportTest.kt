package com.inssaprova.app.data

import android.util.JsonReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class QuestionImportTest {
    private fun read(correct: Int) = JsonReader(
        """
        {"id":42,"subject":"Português","prompt":"Enunciado","options":["Certo","Errado"],
         "correctIndex":$correct,"explanation":"Justificativa",
         "source":"Caderno avançado INSS Aprova · Crase", "ignored":{"flag":true}}
        """.trimIndent().reader(),
    ).use { it.readQuestion() }

    @Test
    fun readsChoicesAndNormalizesSource() {
        val question = read(1)
        assertEquals(42, question.id)
        assertEquals(listOf("Certo", "Errado"), question.options)
        assertEquals(1, question.correctIndex)
        assertEquals(QuestionSource.AVANCADO, question.sourceType)
        assertEquals("Crase", question.topic)
    }

    @Test
    fun rejectsAnswerOutsideChoices() {
        assertThrows(IllegalArgumentException::class.java) { read(2) }
    }
}
