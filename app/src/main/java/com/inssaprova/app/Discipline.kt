package com.inssaprova.app

import com.inssaprova.app.data.Question
import com.inssaprova.app.data.QuestionSource

internal val Question.advancedNotebookTopic: String?
    get() = topic.takeIf { sourceType == QuestionSource.AVANCADO || sourceType == QuestionSource.COMPLEMENTO }

internal enum class Discipline(val label: String) {
    PORTUGUES("Português"),
    PREVIDENCIARIO("Previdenciário"),
    CONSTITUCIONAL("Constitucional"),
    ETICA("Ética"),
    ADMINISTRATIVO("Administrativo"),
    INFORMATICA("Informática"),
    RACIOCINIO_LOGICO("Raciocínio Lógico"),
}

internal fun disciplineFor(subject: String): Discipline = when (subject) {
    "Português" -> Discipline.PORTUGUES
    "Direito Constitucional" -> Discipline.CONSTITUCIONAL
    "Ética", "Ética no Serviço Público" -> Discipline.ETICA
    "Direito Administrativo" -> Discipline.ADMINISTRATIVO
    "Informática" -> Discipline.INFORMATICA
    "Raciocínio Lógico" -> Discipline.RACIOCINIO_LOGICO
    // The existing question bank uses standalone subject labels for Previdenciário topics.
    else -> Discipline.PREVIDENCIARIO
}

internal const val generalTopic = "Questões gerais"

internal fun previdenciarioTopic(subject: String): String? = when (subject) {
    "Direito Previdenciário" -> null
    "Empregado" -> "Segurados obrigatórios e facultativos do RGPS"
    "Benefícios Previdenciários Parte 2" -> "Benefícios do RGPS — Casos e requisitos"
    "Benefícios Previdenciários Questões Integradas parte 03" -> "Benefícios do RGPS — Questões integradas"
    "Prestações Previdenciárias - Benefícios e Serviços (RGPS)" -> "Benefícios e serviços do RGPS"
    "Organização e Princípios" -> "Organização e princípios da Seguridade Social"
    else -> subject
}

internal const val TRAINING_PREFIX = "Treino autoral INSS Aprova · "

internal fun trainingLevel(source: String): String? =
    source.takeIf { it.startsWith(TRAINING_PREFIX) }?.removePrefix(TRAINING_PREFIX)
        ?.substringBefore(" · ")?.takeIf { it == "Fácil" || it == "Médio" || it == "Difícil" }

private fun trainingTopic(source: String): String? =
    trainingLevel(source)?.let { source.removePrefix("$TRAINING_PREFIX$it · ").takeIf { topic -> topic != source } }

private const val advancedPrefix = "Caderno avançado INSS Aprova · "
private const val supplementPrefix = "Complemento autoral INSS Aprova · "

internal fun advancedTopic(source: String): String? = when {
    source.startsWith(advancedPrefix) -> source.removePrefix(advancedPrefix)
    source.startsWith(supplementPrefix) -> source.removePrefix(supplementPrefix)
    else -> null
}

internal fun questionTopic(subject: String, source: String): String? =
    trainingTopic(source) ?: advancedTopic(source) ?: previdenciarioTopic(subject)
        .takeIf { disciplineFor(subject) == Discipline.PREVIDENCIARIO }


internal fun questionXpMultiplier(
    question: Question?
): Int =
    if (question != null &&
        disciplineFor(question.subject) == Discipline.PREVIDENCIARIO
    ) 2 else 1

