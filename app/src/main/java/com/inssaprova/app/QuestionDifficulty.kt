package com.inssaprova.app

import com.inssaprova.app.data.Question
import kotlin.random.Random

internal fun questionDifficulty(question: Question): String? {
    val explicit = question.difficulty?.trim()

    if (!explicit.isNullOrEmpty()) {
        return when (explicit.lowercase()) {
            "fácil", "facil", "básica", "basica" -> "Fácil"
            "médio", "medio", "média", "media" -> "Médio"
            "difícil", "dificil" -> "Difícil"
            else -> null
        }
    }

    return trainingLevel(question.source)
        ?: "Difícil".takeIf {
            question.source.startsWith(
                "Banco autoral INSS Aprova · Nível difícil · "
            )
        }
}

internal fun balancedExamPool(
    questions: List<Question>,
    count: Int,
    random: Random = Random.Default
): List<Question> {
    val target = count.coerceAtLeast(0)

    val easy = (target * 0.4).toInt()
    val medium = (target * 0.4).toInt()
    val hard = target - easy - medium

    val groups = questions.distinctBy { it.id }
        .groupBy { questionDifficulty(it) }

    val selected =
        groups["Fácil"].orEmpty().shuffled(random).take(easy) +
        groups["Médio"].orEmpty().shuffled(random).take(medium) +
        groups["Difícil"].orEmpty().shuffled(random).take(hard)

    return selected.shuffled(random)
}
