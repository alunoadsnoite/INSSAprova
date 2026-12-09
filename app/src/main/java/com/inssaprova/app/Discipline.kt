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
    // Quarentena: matéria fora do catálogo conhecido. Nunca vira Previdenciário
    // silenciosamente; fica visível/contável e fora de simulados e matérias.
    DESCONHECIDA("Matéria desconhecida"),
}

internal val knownDisciplines: List<Discipline> =
    Discipline.entries.filter { it != Discipline.DESCONHECIDA }

// Rótulos previdenciários avulsos usados como "subject" em bancos legados.
private val knownPrevidenciarioSubjects = setOf(
    "Direito Previdenciário", "Seguridade Social", "Empregado",
    "Benefícios Previdenciários Parte 2",
    "Benefícios Previdenciários Questões Integradas parte 03",
    "Prestações Previdenciárias - Benefícios e Serviços (RGPS)",
    "Organização e Princípios",
    "Seguridade Social: origem, evolução e princípios", "Legislação previdenciária",
    "Regime Geral de Previdência Social (RGPS)", "Regime Próprio de Previdência Social",
    "Previdência complementar", "Segurados Obrigatórios e Facultativos",
    "Filiação e Inscrição", "Dependentes", "Qualidade de segurado e período de graça",
    "Carência", "Financiamento da Seguridade Social", "Contribuições previdenciárias",
    "Salário de contribuição", "Arrecadação e recolhimento",
    "Retenção e responsabilidade solidária", "CNIS e acerto de dados", "Acidente do Trabalho", "Filiação e Inscrição no RGPS",
    "Benefícios e Serviços do RGPS", "Cálculo e reajustamento de benefícios",
    "Acidente de Trabalho", "Benefícios por incapacidade",
    "Aposentadorias e regras de transição", "Aposentadoria da pessoa com deficiência",
    "Salário-maternidade e salário-família", "Salário-paternidade e licença-paternidade",
    "Pensão por morte e auxílio-reclusão", "Acumulação de benefícios", "Contagem Recíproca",
    "Serviço social e reabilitação profissional", "Lei Orgânica da Assistência Social (LOAS)",
    "Seguro-defeso", "Gestão e controle da Previdência Social",
    "Processo administrativo previdenciário", "Decadência e Prescrição",
    "Crimes contra a Seguridade Social",
)

internal fun disciplineFor(subject: String): Discipline = when (subject.trim()) {
    "Português", "Língua Portuguesa" -> Discipline.PORTUGUES
    "Direito Constitucional" -> Discipline.CONSTITUCIONAL
    "Ética", "Ética no Serviço Público" -> Discipline.ETICA
    "Direito Administrativo" -> Discipline.ADMINISTRATIVO
    "Informática", "Noções de Informática" -> Discipline.INFORMATICA
    "Raciocínio Lógico" -> Discipline.RACIOCINIO_LOGICO
    in knownPrevidenciarioSubjects -> Discipline.PREVIDENCIARIO
    else -> Discipline.DESCONHECIDA
}

/** Contagem de matérias em quarentena, para exibição/log sem quebrar o sync. */
internal fun unknownSubjectCounts(subjects: List<String>): Map<String, Int> =
    subjects.filter { disciplineFor(it) == Discipline.DESCONHECIDA }
        .groupingBy { it.trim() }.eachCount()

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
