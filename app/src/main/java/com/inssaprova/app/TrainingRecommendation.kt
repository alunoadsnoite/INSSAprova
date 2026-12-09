package com.inssaprova.app

import com.inssaprova.app.data.Attempt
import com.inssaprova.app.data.Question
import com.inssaprova.app.ui.DAY_MILLIS

internal data class TrainingRecommendation(
    val discipline: Discipline,
    val topic: String,
    val pool: List<Question>,
    val recentErrors: Int,
    val recentFirstAttempts: Int,
    val due: Int,
    val priority: Double = 0.0,
    val reason: String = ""
)

internal fun recommendTraining(
    questions: List<Question>,
    attempts: List<Attempt>,
    schedule: Map<Int, Long>,
    now: Long,
): TrainingRecommendation? {

    val firstAttempts = attempts
        .filter { it.createdAt <= now }
        .sortedWith(compareBy<Attempt> { it.createdAt }.thenBy { it.id })
        .distinctBy { it.questionId }
        .associateBy { it.questionId }

    val latest = latestConfidenceAttempts(
        attempts.filter { it.createdAt <= now }
    ).associateBy { it.questionId }

    val cutoff = now - 30 * DAY_MILLIS

    return questions
        .filter { !effectiveTopic(it).isNullOrBlank() }
        .groupBy {
            disciplineFor(it.subject) to requireNotNull(effectiveTopic(it)).trim()
        }
        .mapNotNull { (group, pool) ->

            val (discipline, topic) = group

            val recent = pool.mapNotNull { firstAttempts[it.id] }
                .filter { it.createdAt in cutoff..now }
                .sortedByDescending { it.createdAt }
                .take(20)

            val errors = recent.count { !it.correct }

            val due = pool.filter {
                schedule[it.id]?.let { date -> date <= now } == true
            }.sortedBy { schedule[it.id] }

            val unseen = pool.filterNot {
                it.id in firstAttempts
            }

            val accuracy = if (recent.isEmpty()) null
                else recent.count { it.correct }.toDouble() / recent.size

            val targetDifficulty = when {
                recent.size < 5 -> "Fácil"
                accuracy != null && accuracy < 0.70 -> "Fácil"
                accuracy != null && accuracy < 0.85 -> "Médio"
                else -> "Difícil"
            }

            val orderedUnseen = unseen.sortedBy {
                val level = effectiveDifficulty(it)
                when {
                    level.equals(targetDifficulty, ignoreCase = true) -> 0
                    level.isNullOrBlank() -> 1
                    else -> 2
                }
            }

            val unstable = pool.filter {
                val a = latest[it.id]
                a != null && (
                    (!a.correct && a.confidence == 3) ||
                    (a.correct && a.confidence in 1..2)
                )
            }.sortedByDescending {
                confidenceReviewPriority(latest[it.id])
            }

            val falseCertainty = unstable.count {
                latest[it.id]?.correct == false
            }

            val practice = (unstable + due + orderedUnseen)
                .distinctBy { it.id }

            val notStudied = pool.none { it.id in firstAttempts }

            if (practice.isEmpty() ||
                (due.isEmpty() && unstable.isEmpty() && !notStudied &&
                    (recent.size < 5 || errors == 0))
            ) {
                null
            } else {

                val errorRate = if (recent.size >= 5)
                    errors.toDouble() / recent.size else 0.0

                val priority =
                    errorRate * 60.0 +
                    falseCertainty.coerceAtMost(10) * 6.0 +
                    (unstable.size - falseCertainty)
                        .coerceAtMost(10) * 3.0 +
                    due.size.coerceAtMost(10) * 4.0 +
                    (if (notStudied) 20.0 else 0.0) +
                    (if (discipline == Discipline.PREVIDENCIARIO)
                        15.0 else 0.0)

                val reason = when {
                    falseCertainty > 0 ->
                        "Erros cometidos com certeza"
                    unstable.isNotEmpty() ->
                        "Conhecimento ainda instável"
                    due.isNotEmpty() -> "Revisões pendentes"
                    notStudied -> "Assunto ainda não estudado"
                    else -> "Dificuldade identificada no desempenho"
                }

                TrainingRecommendation(
                    discipline, topic, practice,
                    errors, recent.size, due.size,
                    priority, reason
                )
            }
        }
        .maxWithOrNull(
            compareBy<TrainingRecommendation> { it.priority }
                .thenBy { it.due }
                .thenBy { it.recentErrors }
                .thenBy { it.recentFirstAttempts }
        )
}
