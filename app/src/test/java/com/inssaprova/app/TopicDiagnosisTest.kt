package com.inssaprova.app

import com.inssaprova.app.data.Attempt
import com.inssaprova.app.data.Question
import org.junit.Assert.*
import org.junit.Test

class TopicDiagnosisTest {

    private val questions = (1..10).map {
        Question(
            it, "Português", "Questão $it",
            listOf("Certo", "Errado"),
            0, "Explicação", topic = "Crase"
        )
    }

    @Test
    fun firstAttemptIsNotReplacedByRetry() {
        val attempts = listOf(
            Attempt(questionId = 1, selectedIndex = 1,
                correct = false, createdAt = 100L),
            Attempt(questionId = 1, selectedIndex = 0,
                correct = true, createdAt = 200L)
        )

        val result = diagnoseTopics(questions, attempts).single()

        assertEquals(1, result.answered)
        assertEquals(0, result.correct)
        assertEquals(10, result.coverage)
        assertEquals("Em avaliação", result.status)
    }

    @Test
    fun unansweredTopicIsNotCritical() {
        val result = diagnoseTopics(questions, emptyList()).single()

        assertEquals("Não estudado", result.status)
        assertNull(result.accuracy)
    }

    @Test
    fun classifiesCriticalPerformance() {
        val attempts = (1..5).map {
            Attempt(questionId = it, selectedIndex = 1,
                correct = false)
        }

        val result = diagnoseTopics(questions, attempts).single()

        assertEquals("Crítico", result.status)
        assertEquals(50, result.coverage)
    }

    @Test
    fun oldFirstAttemptIsNotCountedAsNew() {
        val attempts = listOf(
            Attempt(questionId = 1, selectedIndex = 1,
                correct = false, createdAt = 100L),
            Attempt(questionId = 1, selectedIndex = 0,
                correct = true, createdAt = 200L)
        )

        val result = diagnoseTopics(
            questions, attempts, cutoff = 150L
        ).single()

        assertEquals(0, result.answered)
    }
}
