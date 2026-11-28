package com.inssaprova.app

import com.inssaprova.app.data.Attempt
import com.inssaprova.app.data.Question

internal data class ConfidenceStatistics(
    val total: Int,
    val certainCorrect: Int,
    val falseCertainty: Int,
    val doubtfulCorrect: Int,
    val guessedCorrect: Int,
    val otherErrors: Int,
    val unknownConfidence: Int,
    val mastery: Int?
) {
    val informed: Int
        get() = total - unknownConfidence

    val reliable: Boolean
        get() = total >= 5 && informed >= 5

    fun percentage(count: Int): Int =
        if (total == 0) 0
        else (count * 100.0 / total).toInt()
}

internal data class DisciplineConfidence(
    val discipline: Discipline,
    val statistics: ConfidenceStatistics
)

internal fun latestConfidenceAttempts(
    attempts: List<Attempt>
): List<Attempt> =
    attempts.sortedWith(
        compareByDescending<Attempt> { it.createdAt }
            .thenByDescending { it.id }
    ).distinctBy { it.questionId }

internal fun confidenceMasteryScore(
    attempt: Attempt
): Int = when {
    !attempt.correct -> 0
    attempt.confidence == 3 -> 100
    attempt.confidence == 1 -> 30
    else -> 70
}

internal fun confidenceStatistics(
    attempts: List<Attempt>
): ConfidenceStatistics {

    val rows = latestConfidenceAttempts(attempts)

    return ConfidenceStatistics(
        total = rows.size,

        certainCorrect = rows.count {
            it.correct && it.confidence == 3
        },

        falseCertainty = rows.count {
            !it.correct && it.confidence == 3
        },

        doubtfulCorrect = rows.count {
            it.correct && it.confidence == 2
        },

        guessedCorrect = rows.count {
            it.correct && it.confidence == 1
        },

        otherErrors = rows.count {
            !it.correct && it.confidence in 1..2
        },

        unknownConfidence = rows.count {
            AnswerConfidence.fromValue(it.confidence) == null
        },

        mastery = if (rows.isEmpty()) null
        else rows.map {
            confidenceMasteryScore(it)
        }.average().toInt()
    )
}

internal fun confidenceByDiscipline(
    questions: List<Question>,
    attempts: List<Attempt>
): List<DisciplineConfidence> {

    val bank = questions.associateBy { it.id }

    val grouped = latestConfidenceAttempts(attempts)
        .mapNotNull { attempt ->
            bank[attempt.questionId]?.let {
                disciplineFor(it.subject) to attempt
            }
        }
        .groupBy({ it.first }, { it.second })

    val ordered = listOf(Discipline.PREVIDENCIARIO) +
        Discipline.entries.filter {
            it != Discipline.PREVIDENCIARIO
        }

    return ordered.map { discipline ->
        DisciplineConfidence(
            discipline,
            confidenceStatistics(
                grouped[discipline].orEmpty()
            )
        )
    }
}

internal fun confidenceReviewPriority(
    attempt: Attempt?
): Int = when {
    attempt == null -> 0
    !attempt.correct && attempt.confidence == 3 -> 100
    !attempt.correct -> 80
    attempt.confidence == 1 -> 75
    attempt.confidence == 2 -> 50
    attempt.confidence == 3 -> 0
    else -> 20
}
