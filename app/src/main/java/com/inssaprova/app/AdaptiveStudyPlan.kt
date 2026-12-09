package com.inssaprova.app

import com.inssaprova.app.data.Attempt
import com.inssaprova.app.data.Question

internal data class AdaptiveStudyPlan(
    val specific: List<Question>,
    val basic: List<Question>,
    val review: List<Question>,
    val dueCount: Int,
    val confidentErrorCount: Int,
) {
    val pool: List<Question>
        get() = review + specific + basic

    val total: Int
        get() = specific.size + basic.size + review.size
}

// Leaders and runners-up in the 2012, 2016 and 2022 Técnico do Seguro Social sample.
// A small score adjustment lets current performance take precedence over historical incidence.
private val examTopicBoost = mapOf(
    Discipline.PORTUGUES to mapOf("Compreensão e interpretação de textos" to 10, "Coesão e coerência" to 6),
    Discipline.ETICA to mapOf("Código de Ética · Decreto 1.171/1994" to 10, "Sistema de Gestão da Ética · Decreto 6.029/2007" to 10),
    Discipline.CONSTITUCIONAL to mapOf("Administração Pública · Arts. 37 a 41" to 10, "Direitos e deveres individuais e coletivos · Art. 5º" to 6),
    Discipline.ADMINISTRATIVO to mapOf("Agentes públicos e Lei nº 8.112/1990" to 10, "Atos administrativos" to 6),
    Discipline.INFORMATICA to mapOf("Redes, Internet e Intranet" to 10, "Segurança da informação" to 6),
    Discipline.RACIOCINIO_LOGICO to mapOf("Porcentagem e operações com conjuntos" to 10, "Estruturas lógicas e tabela-verdade" to 6),
    Discipline.PREVIDENCIARIO to mapOf("Lei Orgânica da Assistência Social (LOAS)" to 10, "Segurados Obrigatórios e Facultativos" to 6),
)

internal fun createAdaptiveStudyPlan(
    questions: List<Question>,
    attempts: List<Attempt>,
    schedule: Map<Int, Long>,
    remaining: Int,
    now: Long,
    todayStart: Long? = null,
): AdaptiveStudyPlan {
    val latest = attempts
        .filter { it.createdAt <= now }
        .sortedWith(compareByDescending<Attempt> { it.createdAt }.thenByDescending { it.id })
        .distinctBy { it.questionId }
        .associateBy { it.questionId }

    val candidates = questions.distinctBy { it.id }.filter { question ->
        todayStart == null || latest[question.id]?.let { it.createdAt < todayStart } != false
    }
    val target = remaining.coerceIn(0, candidates.size)
    if (target == 0) return AdaptiveStudyPlan(emptyList(), emptyList(), emptyList(), 0, 0)

    fun isDue(question: Question): Boolean =
        schedule[question.id]?.let { it <= now } == true

    fun isConfidentError(question: Question): Boolean =
        latest[question.id]?.let { !it.correct && it.confidence == 3 } == true

    fun reviewPriority(question: Question): Int = when {
        isConfidentError(question) -> 0
        isDue(question) -> 1
        latest[question.id]?.let { !it.correct || it.confidence in 1..2 } == true -> 2
        else -> 3
    }

    val review = candidates.filter { reviewPriority(it) < 3 }.sortedWith(
        compareBy<Question>(::reviewPriority)
            .thenBy { schedule[it.id] ?: Long.MAX_VALUE }
            .thenByDescending { confidenceReviewPriority(latest[it.id]) }
            .thenBy { it.id }
    ).take((target * 0.15).toInt().coerceAtLeast(1))

    val used = review.mapTo(mutableSetOf()) { it.id }
    val weaknesses = diagnoseTopics(questions, attempts, now = now)
        .filter { it.answered >= 5 }
        .associate { (it.discipline to it.topic) to (it.accuracy ?: 100) }

    val available = candidates.filterNot { it.id in used }.sortedWith(
        compareBy<Question> {
            when (latest[it.id]?.correct) {
                null -> 0
                false -> 1
                true -> 2
            }
        }.thenBy {
            val discipline = disciplineFor(it.subject)
            val topic = effectiveTopic(it)?.trim()
            (weaknesses[discipline to topic] ?: 70) - (examTopicBoost[discipline]?.get(topic) ?: 0)
        }.thenBy { latest[it.id]?.createdAt ?: 0L }
            .thenBy { it.id }
    )

    val specificReviews = review.count {
        disciplineFor(it.subject) == Discipline.PREVIDENCIARIO
    }
    val specificTarget = ((target * 0.60 + 0.5).toInt() - specificReviews)
        .coerceIn(0, target - review.size)
    val (specificPool, basicPool) = available.partition { disciplineFor(it.subject) == Discipline.PREVIDENCIARIO }
    val specificCount = minOf(specificTarget, specificPool.size)
    val basicTarget = target - review.size - specificCount
    val basic = basicPool.groupBy { disciplineFor(it.subject) }.values
        .flatMap { it.take(basicTarget).withIndex() }
        .sortedBy { it.index }
        .take(basicTarget)
        .map { it.value }
    val specific = specificPool.take(target - review.size - basic.size)

    return AdaptiveStudyPlan(
        specific, basic, review,
        dueCount = review.count(::isDue),
        confidentErrorCount = review.count(::isConfidentError),
    )
}
