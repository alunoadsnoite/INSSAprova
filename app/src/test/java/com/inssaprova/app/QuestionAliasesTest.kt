package com.inssaprova.app

import com.inssaprova.app.data.Attempt
import com.inssaprova.app.data.Question
import com.inssaprova.app.data.QuestionAlias
import com.inssaprova.app.data.alternateBankId
import com.inssaprova.app.data.readQuestionAliases
import com.inssaprova.app.data.withCompatibleId
import com.inssaprova.app.ui.QuestionCatalog
import java.io.File
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class QuestionAliasesTest {
    private val canonical = Question(13, "Português", "Qual palavra é proparoxítona?",
        listOf("café", "médico", "amor", "papel"), 1, "Explicação")

    @Test
    fun detachedVariantsStayAvailableForSavedSessionsAndShareStudyHistory() {
        val old = QuestionAlias(14, 13, "Assinale a alternativa correta. ${canonical.prompt}", listOf(3, 0, 2, 1)).restore(canonical)
        val catalog = QuestionCatalog(listOf(canonical, old))
        val incorrect = Attempt(id = 8, questionId = 14, selectedIndex = 0, correct = false)
        assertEquals(listOf(canonical), catalog.questions)
        assertEquals(listOf(canonical), catalog.notebookQuestions)
        assertEquals(old, catalog.byId[14])
        assertEquals(listOf(14), catalog.legacyIdsByQuestion[13])
        assertEquals("papel", old.options[0])
        assertEquals(3, old.correctIndex)
        assertEquals(incorrect.copy(questionId = 13, selectedIndex = 3), catalog.combineHistory(listOf(incorrect)).single())
        assertEquals(14, incorrect.questionId)
    }

    @Test
    fun collidingIdKeepsThePreviouslyStoredQuestion() {
        val stored = canonical.copy(prompt = "Outra questão", active = false)
        val existing = mapOf(13 to stored)
        val replacement = canonical.withCompatibleId(existing)
        assertEquals(canonical.alternateBankId, replacement.id)
        assertEquals(canonical.prompt, replacement.prompt)
        assertEquals(stored, existing.getValue(13))
        assertEquals(replacement, canonical.withCompatibleId(existing + (replacement.id to replacement)))
    }

    @Test
    fun packagedAliasesReferenceActiveQuestionsAndPreserveOptionOrder() {
        val bank = JSONArray(File("src/main/assets/questions.json").readText())
        val active = List(bank.length()) { bank.getJSONObject(it) }.associateBy { it.getInt("id") }
        val aliases = readQuestionAliases(File("src/main/assets/question-aliases.json").readText())
        assertEquals(464, aliases.size)
        assertEquals(aliases.size, aliases.map { it.id }.distinct().size)
        aliases.forEach { alias ->
            assertFalse(alias.id in active)
            val target = active.getValue(alias.targetId)
            val optionCount = target.getJSONArray("options").length()
            assertEquals((0 until optionCount).toList(), alias.optionOrder.sorted())
            assertTrue(alias.originalPrompt.isNotBlank())
        }
    }
}
