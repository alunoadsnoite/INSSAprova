package com.inssaprova.app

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
    "Benefícios Previdenciários Parte 2",
    "Benefícios Previdenciários Questões Integradas parte 03",
    "Prestações Previdenciárias - Benefícios e Serviços (RGPS)" -> "Benefícios e serviços do RGPS"
    else -> subject
}
