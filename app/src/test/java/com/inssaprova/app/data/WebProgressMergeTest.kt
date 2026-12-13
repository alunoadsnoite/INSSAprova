package com.inssaprova.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class WebProgressMergeTest {

    private fun siteJson(): String = JSONObject()
        .put(
            "attempts",
            org.json.JSONArray()
                .put(
                    JSONObject()
                        .put("id", "11111111-2222-3333-4444-555555555555")
                        .put(
                            "question",
                            JSONObject()
                                .put("id", 101)
                                .put("subject", "Direito Previdenciário")
                                .put("topic", "Carência")
                                .put("prompt", "Questão do site?")
                                .put("options", org.json.JSONArray(listOf("Certo", "Errado")))
                                .put("correctIndex", 0)
                                .put("explanation", "Porque sim.")
                                .put("source", "Questão autoral INSS Aprova · 2026")
                                .put("difficulty", "Médio")
                        )
                        .put("selected", 0)
                        .put("correct", true)
                        .put("confidence", "Certeza")
                        .put("date", "2026-12-12T15:00:00.000Z")
                        .put("gain", 20)
                )
        )
        .put("favorites", org.json.JSONArray(listOf(101, 202)))
        .put("reviewLater", org.json.JSONArray(listOf(303)))
        .put("goal", 20)
        .put("examDate", "2027-06-01")
        .put("startDate", "2026-12-01")
        .put("progressive", false)
        .toString()

    @Test
    fun parseSiteState() {
        val parsed = WebProgressMerge.parse(siteJson())
        assertNotNull(parsed)
        parsed!!
        assertEquals(1, parsed.attempts.size)
        val attempt = parsed.attempts.single()
        assertEquals(101, attempt.questionId)
        assertEquals(0, attempt.selected)
        assertTrue(attempt.correct)
        assertEquals(3, attempt.confidence)
        assertTrue(attempt.createdAtMillis > 0)
        assertEquals(listOf(101, 202), parsed.favorites)
        assertEquals(listOf(303), parsed.reviewLater)
        assertEquals(20, parsed.goal)
        assertEquals("2027-06-01", parsed.examDate)
    }

    @Test
    fun parseInvalidReturnsNull() {
        assertNull(WebProgressMerge.parse("não é json"))
    }

    @Test
    fun missingLocallyDedupesBySyncId() {
        val remote = WebProgressMerge.parse(siteJson())!!.attempts
        assertEquals(1, WebProgressMerge.missingLocally(emptySet(), remote).size)
        assertEquals(
            0,
            WebProgressMerge.missingLocally(
                setOf("11111111-2222-3333-4444-555555555555"),
                remote,
            ).size,
        )
    }

    @Test
    fun confidenceRoundTrip() {
        assertEquals(3, WebProgressMerge.confidenceToInt("Certeza"))
        assertEquals(2, WebProgressMerge.confidenceToInt("Dúvida"))
        assertEquals(1, WebProgressMerge.confidenceToInt("Chute"))
        assertNull(WebProgressMerge.confidenceToInt("Não informada"))
        assertEquals("Certeza", WebProgressMerge.confidenceLabel(3))
        assertEquals("Não informada", WebProgressMerge.confidenceLabel(null))
    }

    @Test
    fun buildJsonPreservesRemoteAndAddsLocal() {
        val remote = WebProgressMerge.parse(siteJson())!!
        val question = Question(
            id = 404,
            subject = "Português",
            prompt = "Questão do app?",
            options = listOf("A", "B", "C", "D", "E"),
            correctIndex = 2,
            explanation = "Gabarito C.",
            source = "Questão autoral INSS Aprova · 2026",
            topic = "Crase",
            difficulty = "Fácil",
        )
        val local = Attempt(
            questionId = 404,
            selectedIndex = 2,
            correct = true,
            createdAt = 1_765_000_000_000L,
            confidence = 2,
            syncId = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
        )
        val json = WebProgressMerge.buildJson(
            remote = remote,
            localOnlyAttempts = listOf(WebProgressMerge.localAttemptToJson(local, question)),
            favorites = listOf(101, 202, 404),
            reviewLater = listOf(303),
            goal = 20,
            examDate = "2027-06-01",
            startDate = "2026-12-01",
            progressive = false,
        )
        val reparsed = WebProgressMerge.parse(json)!!
        assertEquals(2, reparsed.attempts.size)
        assertEquals(
            setOf("11111111-2222-3333-4444-555555555555", "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"),
            reparsed.attempts.map { it.id }.toSet(),
        )
        // Tentativa remota preservada verbatim (inclusive o gain do site).
        val rawRemote = JSONObject(json).getJSONArray("attempts").let { array ->
            (0 until array.length()).map { array.getJSONObject(it) }
                .single { it.getString("id").startsWith("1111") }
        }
        assertEquals(20, rawRemote.getInt("gain"))
        assertEquals(listOf(101, 202, 404), reparsed.favorites)
        assertEquals(listOf(303), reparsed.reviewLater)
        assertEquals(20, reparsed.goal)
    }

    @Test
    fun localAttemptJsonMatchesSiteShape() {
        val question = Question(
            id = 7,
            subject = "Seguridade Social",
            prompt = "Enunciado",
            options = listOf("Certo", "Errado"),
            correctIndex = 1,
            explanation = "Explicação",
            topic = "Princípios",
        )
        val attempt = Attempt(
            questionId = 7,
            selectedIndex = 1,
            correct = true,
            createdAt = 1_765_000_000_000L,
            confidence = null,
            syncId = "12345678-1234-1234-1234-123456789012",
        )
        val json = WebProgressMerge.localAttemptToJson(attempt, question)
        assertEquals("12345678-1234-1234-1234-123456789012", json.getString("id"))
        assertEquals(1, json.getInt("selected"))
        assertEquals("Não informada", json.getString("confidence"))
        // Subject legado previdenciário vira o nome que o site usa.
        assertEquals("Direito Previdenciário", json.getJSONObject("question").getString("subject"))
        assertTrue(json.getString("date").endsWith("Z"))
    }
}
