package com.inssaprova.app

internal enum class AnswerConfidence(
    val value: Int,
    val label: String
) {
    GUESS(1, "Chute"),
    DOUBT(2, "Dúvida"),
    CERTAIN(3, "Certeza");

    companion object {
        fun fromValue(value: Int?): AnswerConfidence? =
            entries.firstOrNull { it.value == value }
    }
}

internal fun confidenceDiagnosis(
    correct: Boolean,
    confidence: Int?
): String = when {
    confidence == null -> "Confiança não informada"
    correct && confidence == 3 -> "Acerto com confiança"
    correct -> "Conhecimento instável"
    confidence == 3 -> "Possível erro conceitual"
    else -> "Lacuna de conhecimento"
}

internal fun confidenceReviewGrade(
    correct: Boolean,
    confidence: Int?
): Int = when {
    !correct && confidence == 3 -> 0
    !correct -> 2
    confidence == 1 -> 3
    confidence == 2 -> 4
    else -> 5
}
