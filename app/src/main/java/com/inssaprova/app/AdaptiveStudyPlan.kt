package com.inssaprova.app

import com.inssaprova.app.data.Attempt
import com.inssaprova.app.data.Question

internal data class AdaptiveStudyPlan(
    val specific: List<Question>,
    val basic: List<Question>,
    val review: List<Question>
) {
    val pool: List<Question>
        get() = review + specific + basic

    val total: Int
        get() = pool.size
}

internal fun createAdaptiveStudyPlan(
    questions: List<Question>,
    attempts: List<Attempt>,
    schedule: Map<Int, Long>,
    remaining: Int,
    now: Long
): AdaptiveStudyPlan {

    val target = remaining.coerceIn(0, questions.size)

    val latest = attempts
        .filter { it.createdAt <= now }
        .sortedWith(
            compareByDescending<Attempt> { it.createdAt }
                .thenByDescending { it.id }
        )
        .distinctBy { it.questionId }
        .associateBy { it.questionId }

    val reviewTarget = if (target >= 3)
        (target * 0.20).toInt().coerceAtLeast(1)
    else 0

    val review = questions.filter {
        schedule[it.id]?.let { date -> date <= now } == true ||
            latest[it.id]?.correct == false ||
            latest[it.id]?.let { a ->
                a.correct && a.confidence in 1..2
            } == true
    }.sortedWith(
        compareByDescending<Question> {
            confidenceReviewPriority(latest[it.id])
        }.thenBy {
            schedule[it.id] ?: Long.MAX_VALUE
        }.thenBy {
            if (disciplineFor(it.subject) ==
                Discipline.PREVIDENCIARIO) 0 else 1
        }
    ).take(reviewTarget)

    val used = review.map { it.id }.toMutableSet()


    val weaknesses = diagnoseTopics(questions, attempts, now = now)
        .filter { it.answered >= 5 }
        .associate {
            (it.discipline to it.topic) to (it.accuracy ?: 100)
        }

    val available = questions
        .filterNot { it.id in used }
        .sortedWith(
            compareBy<Question> {
                when (latest[it.id]?.correct) {
                    null -> 0
                    false -> 1
                    true -> 2
                }
            }.thenBy {
                weaknesses[
                    disciplineFor(it.subject) to
                        (it.topic?.trim()?.takeIf { t ->
                            t.isNotEmpty()
                        } ?: "Assunto não classificado")
                ] ?: 70
            }.thenBy {
                latest[it.id]?.createdAt ?: 0L
            }
        )

    val specificTarget = minOf(
        ((target * 0.60 + 0.5).toInt() - review.count {
            disciplineFor(it.subject) == Discipline.PREVIDENCIARIO
        }).coerceAtLeast(0),
        target - review.size
    )

    val specific = available.filter {
        disciplineFor(it.subject) ==
            Discipline.PREVIDENCIARIO
    }.take(specificTarget).toMutableList()

    used.addAll(specific.map { it.id })

    val basic = available.filter {
        it.id !in used &&
            disciplineFor(it.subject) !=
                Discipline.PREVIDENCIARIO
    }.take(
        target - review.size - specific.size
    ).toMutableList()

    used.addAll(basic.map { it.id })

    val missing =
        target - review.size - specific.size - basic.size

    available.filterNot {
        it.id in used
    }.take(missing).forEach {
        if (disciplineFor(it.subject) ==
            Discipline.PREVIDENCIARIO) {
            specific.add(it)
        } else {
            basic.add(it)
        }
    }

    return AdaptiveStudyPlan(specific, basic, review)
}

