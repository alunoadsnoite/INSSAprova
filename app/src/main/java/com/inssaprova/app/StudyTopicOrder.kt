package com.inssaprova.app

import java.text.Collator
import java.util.Locale

// Keep this sequence aligned with the INSSAprova Web topic catalog.
private val studyTopicsByDiscipline = linkedMapOf(
    Discipline.PREVIDENCIARIO to listOf(
        "Seguridade Social: origem, evolução e princípios",
        "Legislação previdenciária",
        "Regime Geral de Previdência Social (RGPS)",
        "Regime Próprio de Previdência Social",
        "Previdência complementar",
        "Segurados Obrigatórios e Facultativos",
        "Filiação e Inscrição",
        "Dependentes",
        "Qualidade de segurado e período de graça",
        "Carência",
        "Financiamento da Seguridade Social",
        "Contribuições previdenciárias",
        "Salário de contribuição",
        "Arrecadação e recolhimento",
        "Retenção e responsabilidade solidária",
        "CNIS e acerto de dados",
        "Benefícios e Serviços do RGPS",
        "Cálculo e reajustamento de benefícios",
        "Acidente de Trabalho",
        "Benefícios por incapacidade",
        "Aposentadorias e regras de transição",
        "Aposentadoria da pessoa com deficiência",
        "Salário-maternidade e salário-família",
        "Salário-paternidade e licença-paternidade",
        "Pensão por morte e auxílio-reclusão",
        "Acumulação de benefícios",
        "Contagem Recíproca",
        "Serviço social e reabilitação profissional",
        "Lei Orgânica da Assistência Social (LOAS)",
        "Seguro-defeso",
        "Pensão especial · Anistia política",
        "Pensão especial · Césio-137",
        "Pensão especial · Ex-combatentes",
        "Pensão especial · Hanseníase",
        "Pensão especial · Hemodiálise de Caruaru",
        "Pensão especial · Seringueiros",
        "Pensão Especial – Síndrome da Talidomida",
        "Pensão especial · Zika",
        "Gestão e controle da Previdência Social",
        "Processo administrativo previdenciário",
        "Decadência e Prescrição",
        "Crimes contra a Seguridade Social",
        "Saúde e qualidade de vida no serviço público",
        "Servidor público como agente de desenvolvimento social",
    ),
    Discipline.PORTUGUES to listOf(
        "Compreensão e interpretação de textos",
        "Semântica e tipologia textual",
        "Coesão e coerência",
        "Ortografia e acentuação",
        "Morfologia e formação de palavras",
        "Verbos, tempos e vozes",
        "Sintaxe e classes de palavras",
        "Concordância verbal e nominal",
        "Regência verbal e nominal e crase",
        "Pontuação",
        "Reescrita de frases",
        "Redação oficial",
    ),
    Discipline.ADMINISTRATIVO to listOf(
        "Fontes do Direito Administrativo",
        "Princípios da Administração Pública",
        "Organização da Administração Pública",
        "Poderes administrativos",
        "Atos administrativos",
        "Processo administrativo federal · Lei nº 9.784/1999",
        "Agentes públicos e Lei nº 8.112/1990",
        "Serviços e bens públicos",
        "Licitações e contratos administrativos",
        "Responsabilidade civil do Estado",
        "Controle e improbidade administrativa",
        "Transparência e acesso à informação",
    ),
    Discipline.CONSTITUCIONAL to listOf(
        "Fundamentos da Constituição",
        "Direitos e deveres individuais e coletivos · Art. 5º",
        "Direitos sociais · Arts. 6º a 11",
        "Nacionalidade · Arts. 12 e 13",
        "Direitos políticos · Arts. 14 a 16",
        "Organização político-administrativa · Arts. 18 a 31",
        "Administração Pública · Arts. 37 a 41",
        "Poderes da República e processo legislativo",
        "Controle de constitucionalidade",
        "Controle judicial da Administração Pública",
        "Prévio requerimento administrativo",
        "Seguridade Social · Arts. 194 a 204",
    ),
    Discipline.ETICA to listOf(
        "Ética e moral",
        "Código de Ética · Decreto 1.171/1994",
        "Deveres do servidor",
        "Vedações ao servidor",
        "Conflitos de interesses e integridade",
        "Sistema de Gestão da Ética · Decreto 6.029/2007",
        "Comissões de Ética",
        "Apuração e procedimento ético",
    ),
    Discipline.RACIOCINIO_LOGICO to listOf(
        "Estruturas lógicas e tabela-verdade",
        "Equivalências e negações lógicas",
        "Lógica de argumentação e diagramas lógicos",
        "Aritmética, equações e sequências",
        "Razões, proporções e médias",
        "Porcentagem e operações com conjuntos",
        "Análise combinatória e probabilidade",
    ),
    Discipline.INFORMATICA to listOf(
        "Sistemas operacionais · Windows e Linux",
        "Controle de versão e formatos de arquivo",
        "Editores de texto e planilhas",
        "Apresentações · PowerPoint e Impress",
        "Redes, Internet e Intranet",
        "Correio eletrônico",
        "Computação na nuvem",
        "Segurança da informação",
    ),
)

internal fun studyTopicComparator(discipline: Discipline? = null): Comparator<String> {
    val topics = discipline?.let { studyTopicsByDiscipline[it].orEmpty() }
        ?: studyTopicsByDiscipline.values.flatten()
    val ranks = topics.withIndex().associate { (index, topic) -> topic to index }
    val alphabetic = Collator.getInstance(Locale.forLanguageTag("pt-BR"))
    fun rank(topic: String): Int {
        val label = topic.trim()
        val canonical = if (discipline == null || discipline == Discipline.PREVIDENCIARIO) {
            unifiedPrevidenciarioTopic(label) ?: label
        } else label
        return ranks[canonical] ?: Int.MAX_VALUE
    }
    return Comparator { a, b ->
        val result = rank(a).compareTo(rank(b))
        if (result != 0) result else alphabetic.compare(a, b).takeIf { it != 0 } ?: a.compareTo(b)
    }
}
