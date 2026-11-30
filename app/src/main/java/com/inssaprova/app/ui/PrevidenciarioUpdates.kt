package com.inssaprova.app.ui

import com.inssaprova.app.data.Question

internal class PrevidenciarioUpdate(
    val title: String,
    val reference: String,
    val priority: String,
    val matches: (Question) -> Boolean,
)

private fun Question.cites(vararg references: String): Boolean =
    references.any { it in legalReference.orEmpty() || it in explanation }

internal val previdenciarioUpdates = listOf(
    PrevidenciarioUpdate("Salário-paternidade", "Lei 15.371/2026", "Muito alta") {
        it.topic == "Salário-paternidade e licença-paternidade" ||
            (it.cites("15.371/2026") && it.prompt.contains("paternidade", ignoreCase = true))
    },
    PrevidenciarioUpdate("Proibição de descontos associativos", "Lei 15.327/2026", "Muito alta") {
        it.cites("15.327/2026")
    },
    PrevidenciarioUpdate("Novas regras do BPC/LOAS", "Lei 15.077/2024", "Muito alta") {
        it.id == 5713 || (it.cites("15.077/2024") && it.topic == "Lei Orgânica da Assistência Social (LOAS)")
    },
    PrevidenciarioUpdate("Alterações no salário-maternidade", "Leis 15.222/2025 e 15.415/2026", "Muito alta") {
        it.cites("15.222/2025", "15.415/2026") &&
            !it.prompt.contains("zika", ignoreCase = true)
    },
    PrevidenciarioUpdate("Dispensa de reavaliação pericial", "Lei 15.157/2025", "Muito alta") {
        it.cites("15.157/2025")
    },
    PrevidenciarioUpdate("Cadastro biométrico obrigatório", "Portaria DIRBEN/INSS 1.347/2026", "Alta") {
        it.cites("1.347/2026")
    },
    PrevidenciarioUpdate("Menor sob guarda judicial como dependente", "Lei 15.108/2025", "Alta") {
        it.id in setOf(1901, 1902, 1906, 1908, 1954) || it.cites("15.108/2025")
    },
    PrevidenciarioUpdate("Perícia documental — Atestmed", "Lei 15.265/2025", "Alta") {
        it.cites("15.265/2025")
    },
    PrevidenciarioUpdate("Contagem recíproca", "Lei 15.363/2026", "Alta") {
        it.cites("15.363/2026")
    },
    PrevidenciarioUpdate("Regras de transição das aposentadorias", "EC 103/2019", "Alta") {
        it.topic == "Aposentadorias e regras de transição" && it.cites("103/2019")
    },
    PrevidenciarioUpdate("Proteção previdenciária à mulher vítima de violência doméstica", "Portaria Conjunta MPS/INSS 48/2026", "Alta") {
        it.cites("INSS nº 48/2026")
    },
    PrevidenciarioUpdate("Salário-maternidade e síndrome congênita do vírus Zika", "Lei 15.156/2025", "Alta") {
        it.cites("15.156/2025") && it.prompt.contains("salário-maternidade", ignoreCase = true) &&
            it.prompt.contains("zika", ignoreCase = true)
    },
    PrevidenciarioUpdate("Avaliação da deficiência na pensão por morte e no auxílio-reclusão", "Portaria Conjunta PRES/INSS/SRGPS/MPS 66/2026", "Média-alta") {
        it.cites("MPS nº 66/2026")
    },
    PrevidenciarioUpdate("Novas regras do segurado especial", "Lei 15.072/2024", "Média-alta") {
        it.id in setOf(747, 885) || it.cites("15.072/2024")
    },
)
