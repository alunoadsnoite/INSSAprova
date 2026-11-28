package com.inssaprova.app

import java.text.Normalizer
import java.util.Locale

private val topicSeparators = Regex("[^a-z0-9]+")
private val accents = Regex("\\p{M}+")

private fun topicKey(label: String): String =
    Normalizer.normalize(label.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(accents, "")
        .replace(topicSeparators, " ")
        .trim()

// Only these aliases share a category. Keep related topics with their own scope.
private val previdenciarioTopicAliases = buildMap {
    fun register(name: String, vararg aliases: String) {
        put(topicKey(name), name)
        aliases.forEach { put(topicKey(it), name) }
    }

    register("Acidente de Trabalho", "Acidente do Trabalho", "Acidento do Trabalho")
    register("Benefícios e Serviços do RGPS", "Benefícios do RGPS",
        "Prestações Previdenciárias - Benefícios e Serviços (RGPS)")
    register("Contagem Recíproca", "Contagem recíproca e compensação financeira",
        "Contagem Recíproca de Tempo de Contribuição e Compensação Financeira")
    register("Decadência e Prescrição")
    register("Filiação e Inscrição", "Filiação e Inscrição no RGPS")
    register("Lei Orgânica da Assistência Social (LOAS)", "LOAS", "Leio Orgânica da Assistência Social",
        "LOAS e Benefício de Prestação Continuada (BPC)")
    register("Segurados Obrigatórios e Facultativos", "Segurados obrigatórios e facultativos do RGPS")
    register("Pensão Especial – Síndrome da Talidomida", "Sindróme de Talidomida", "Síndrome da Talidomida",
        "Pensão Especial - Talidomida")
}

internal fun unifiedPrevidenciarioTopic(label: String?): String? =
    label?.let { previdenciarioTopicAliases[topicKey(it)] }

internal fun canonicalQuestionTopic(subject: String, topic: String?): String? =
    if (disciplineFor(subject) == Discipline.PREVIDENCIARIO) unifiedPrevidenciarioTopic(topic) ?: topic else topic
