package com.inssaprova.app

import com.inssaprova.app.data.Attempt
import com.inssaprova.app.data.Question

internal data class TopicDiagnosis(
    val discipline: Discipline,
    val topic: String,
    val total: Int,
    val answered: Int,
    val correct: Int
) {
    val accuracy: Int?
        get() = if (answered == 0) null
        else correct * 100 / answered

    val coverage: Int
        get() = if (total == 0) 0
        else answered * 100 / total

    val status: String
        get() = when {
            answered == 0 -> "Não estudado"
            answered < 5 -> "Em avaliação"
            correct * 100L < answered * 50L -> "Crítico"
            correct * 100L < answered * 70L -> "Precisa melhorar"
            correct * 100L < answered * 85L -> "Bom"
            else -> "Excelente"
        }
}

internal fun diagnoseTopics(
    questions: List<Question>,
    attempts: List<Attempt>,
    cutoff: Long = 0L,
    now: Long = System.currentTimeMillis()
): List<TopicDiagnosis> {
    val firstAttempts = attempts
        .filter { it.createdAt <= now }
        .sortedWith(compareBy<Attempt> { it.createdAt }.thenBy { it.id })
        .distinctBy { it.questionId }
        .filter { it.createdAt >= cutoff }
        .associateBy { it.questionId }

    return questions
        .groupBy {
            disciplineFor(it.subject) to
                (effectiveTopic(it)?.trim()?.takeIf { t -> t.isNotEmpty() }
                    ?: "Assunto não classificado")
        }
        .map { (group, pool) ->
            val history = pool.mapNotNull { firstAttempts[it.id] }
            TopicDiagnosis(
                discipline = group.first,
                topic = group.second,
                total = pool.size,
                answered = history.size,
                correct = history.count { it.correct }
            )
        }
        .sortedWith(
            compareBy<TopicDiagnosis> {
                if (it.answered >= 5) it.accuracy ?: 101 else 101
            }.thenByDescending { it.answered }
             .thenBy { it.topic }
        )
}
