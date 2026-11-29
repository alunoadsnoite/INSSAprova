package com.inssaprova.app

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
}

