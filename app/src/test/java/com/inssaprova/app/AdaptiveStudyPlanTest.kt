package com.inssaprova.app

import com.inssaprova.app.data.Attempt
import com.inssaprova.app.data.Question
import org.junit.Assert.*
import org.junit.Test

class AdaptiveStudyPlanTest {

    private val questions = (1..100).map {
        Question(
            it,
            if (it <= 60) "Direito Previdenciário"
            else "Português",
            "Questão $it",
            listOf("Certo", "Errado"),
            0, "Explicação"
        )
    }

    @Test
    fun respectsDailyTarget() {
        val plan = createAdaptiveStudyPlan(
            questions, emptyList(),
            emptyMap(), 20, 1000L
        )

        assertEquals(20, plan.total)
        assertEquals(12, plan.specific.size)
    }

    @Test
    fun includesOverdueReviewsWithoutDuplicates() {
        val plan = createAdaptiveStudyPlan(
            questions, emptyList(),
            mapOf(1 to 500L, 2 to 500L, 3 to 500L),
            20, 1000L
        )

        assertEquals(20, plan.total)
        assertEquals(3, plan.review.size)
        assertEquals(9, plan.specific.size)
        assertEquals(8, plan.basic.size)
        assertEquals(12, plan.pool.count { disciplineFor(it.subject) == Discipline.PREVIDENCIARIO })
        assertEquals(20, plan.pool.map { it.id }.distinct().size)
    }

    @Test
    fun completedGoalProducesEmptyPlan() {
        val plan = createAdaptiveStudyPlan(
            questions, emptyList(),
            emptyMap(), 0, 1000L
        )

        assertEquals(0, plan.total)
    }

    @Test
    fun redistributesWhenDisciplineIsUnavailable() {
        val plan = createAdaptiveStudyPlan(
            questions.take(30), emptyList(),
            emptyMap(), 20, 1000L
        )

        assertEquals(20, plan.total)
        assertEquals(20, plan.specific.size)
    }

    @Test
    fun smallRemainingGoalIncludesOverdueWork() {
        val plan = createAdaptiveStudyPlan(questions, emptyList(), mapOf(80 to 100L), 1, 200L)

        assertEquals(listOf(80), plan.pool.map { it.id })
        assertEquals(1, plan.dueCount)
    }

    @Test
    fun todayCompletedQuestionsStayOutOfQueueAndDueItemsHavePriority() {
        val history = listOf(
            Attempt(questionId = 1, selectedIndex = 1, correct = false, createdAt = 910L, confidence = 3),
            Attempt(questionId = 2, selectedIndex = 0, correct = true, createdAt = 400L, confidence = 1),
        )
        val plan = createAdaptiveStudyPlan(
            questions, history, mapOf(3 to 500L), 3, now = 1000L, todayStart = 900L,
        )

        assertEquals(3, plan.pool.first().id)
        assertTrue(plan.pool.none { it.id == 1 })
        assertEquals(1, plan.dueCount)
        assertEquals(0, plan.confidentErrorCount)
    }

    @Test
    fun historicalIncidenceBreaksATieBetweenUnseenTopics() {
        val lower = questions[60].copy(topic = "Ortografia e acentuação")
        val higher = questions[61].copy(topic = "Compreensão e interpretação de textos")
        val plan = createAdaptiveStudyPlan(listOf(lower, higher), emptyList(), emptyMap(), 1, 1000L)

        assertEquals(listOf(higher), plan.pool)
    }

    @Test
    fun rotatesBasicDisciplinesInsteadOfExhaustingTheFirstOne() {
        val ethics = questions[66].copy(subject = "Ética")
        val plan = createAdaptiveStudyPlan(
            questions.subList(60, 66) + ethics, emptyList(), emptyMap(), 3, 1000L,
        )

        assertEquals(listOf("Português", "Ética", "Português"), plan.basic.map { it.subject })
    }
}
