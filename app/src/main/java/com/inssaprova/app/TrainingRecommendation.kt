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
)

internal fun recommendTraining(
    questions: List<Question>, attempts: List<Attempt>, schedule: Map<Int, Long>, now: Long,
): TrainingRecommendation? {
    val firstAttempts = attempts.asReversed().distinctBy { it.questionId }.associateBy { it.questionId }
    val cutoff = now - 30 * DAY_MILLIS
    return questions.filter { it.topic != null }
        .groupBy { disciplineFor(it.subject) to requireNotNull(it.topic) }
        .mapNotNull { (group, pool) ->
            val (discipline, topic) = group
            val recent = pool.mapNotNull { firstAttempts[it.id] }
                .filter { it.createdAt in cutoff..now }
                .sortedByDescending { it.createdAt }.take(20)
            val errors = recent.count { !it.correct }
            val due = pool.filter { question -> schedule[question.id]?.let { it <= now } == true }
                .sortedBy { schedule[it.id] }
            val unseen = pool.filterNot { it.id in firstAttempts }
            val practice = due + unseen
            if (practice.isEmpty() || (due.isEmpty() && (recent.size < 5 || errors == 0))) null
            else TrainingRecommendation(discipline, topic, practice, errors, recent.size, due.size)
        }
        .maxWithOrNull(compareBy<TrainingRecommendation> {
            if (it.recentFirstAttempts >= 5) it.recentErrors.toDouble() / it.recentFirstAttempts else 0.0
        }.thenBy { it.due }.thenBy { it.recentErrors }.thenBy { it.recentFirstAttempts })
}
