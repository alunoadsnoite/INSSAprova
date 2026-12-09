package com.inssaprova.app

import com.inssaprova.app.data.Question
import java.text.Normalizer
import java.util.Locale

/**
 * Classificador heurístico para questões importadas em massa com tópico
 * genérico e/ou dificuldade "Não classificada". Não altera o banco: produz o
 * metadado efetivo lido por diagnóstico, plano adaptativo e filtros.
 * Tópico/dificuldade explícitos e específicos nunca são sobrescritos.
 */
internal val genericTopics = setOf(
    "Compreensão e interpretação de textos",
    "Código de Ética · Decreto 1.171/1994",
    "Fundamentos da Constituição",
    "Princípios da Administração Pública",
    "Estruturas lógicas e tabela-verdade",
    "Segurança da informação",
    "Seguridade Social: origem, evolução e princípios",
    "Questões gerais",
)

private fun normalized(text: String): String =
    Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")

private data class TopicRule(val topic: String, val keywords: List<String>)

private val topicRules: Map<Discipline, List<TopicRule>> = mapOf(
    Discipline.PREVIDENCIARIO to listOf(
        TopicRule("Pensão por morte e auxílio-reclusão", listOf("pensao por morte", "auxilio-reclusao", "auxilio reclusao")),
        TopicRule("Salário-maternidade e salário-família", listOf("salario-maternidade", "salario maternidade", "salario-familia")),
        TopicRule("Salário-paternidade e licença-paternidade", listOf("salario-paternidade", "licenca-paternidade")),
        TopicRule("Benefícios por incapacidade", listOf("auxilio por incapacidade", "aposentadoria por incapacidade", "auxilio-acidente", "incapacidade temporaria", "incapacidade permanente")),
        TopicRule("Aposentadorias e regras de transição", listOf("aposentadoria programada", "aposentadoria especial", "regra de transicao", "pedagio", "idade minima", "tempo de contribuicao", "aposentadoria por idade")),
        TopicRule("Lei Orgânica da Assistência Social (LOAS)", listOf("loas", "beneficio de prestacao continuada", "bpc", "assistencia social")),
        TopicRule("Carência", listOf("carencia")),
        TopicRule("Qualidade de segurado e período de graça", listOf("qualidade de segurado", "periodo de graca")),
        TopicRule("Dependentes", listOf("dependentes", "dependente do", "dependente da")),
        TopicRule("Segurados Obrigatórios e Facultativos", listOf("segurado obrigatorio", "segurado facultativo", "contribuinte individual", "empregado domestico", "segurado especial", "trabalhador avulso")),
        TopicRule("Filiação e Inscrição", listOf("filiacao", "inscricao do segurado")),
        TopicRule("Salário de contribuição", listOf("salario de contribuicao", "teto do rgps", "limite maximo do salario")),
        TopicRule("Financiamento da Seguridade Social", listOf("custeio", "financiamento da seguridade", "contribuicao social", "orcamento da seguridade")),
        TopicRule("Contribuições previdenciárias", listOf("aliquota", "contribuicao previdenciaria", "recolhimento", "guia da previdencia")),
        TopicRule("Acumulação de benefícios", listOf("acumulacao de beneficios", "acumular")),
        TopicRule("Contagem Recíproca", listOf("contagem reciproca", "compensacao financeira")),
        TopicRule("Decadência e Prescrição", listOf("decadencia", "prescricao")),
        TopicRule("CNIS e acerto de dados", listOf("cnis", "cadastro nacional de informacoes sociais")),
        TopicRule("Cálculo e reajustamento de benefícios", listOf("renda mensal inicial", "rmi", "reajustamento", "fator previdenciario", "media aritmetica")),
        TopicRule("Acidente de Trabalho", listOf("acidente de trabalho", "acidente do trabalho", "doenca ocupacional")),
        TopicRule("Processo administrativo previdenciário", listOf("requerimento administrativo", "recurso administrativo", "conselho de recursos")),
        TopicRule("Regime Próprio de Previdência Social", listOf("regime proprio", "rpps")),
        TopicRule("Previdência complementar", listOf("previdencia complementar")),
        TopicRule("Seguro-defeso", listOf("seguro-defeso", "seguro defeso")),
    ),
    Discipline.PORTUGUES to listOf(
        TopicRule("Regência verbal e nominal e crase", listOf("crase", "regencia")),
        TopicRule("Concordância verbal e nominal", listOf("concordancia")),
        TopicRule("Pontuação", listOf("pontuacao", "virgula", "ponto e virgula")),
        TopicRule("Ortografia e acentuação", listOf("ortografia", "acentuacao", "acento")),
        TopicRule("Verbos, tempos e vozes", listOf("verbo", "voz passiva", "voz ativa", "tempo verbal", "modo verbal")),
        TopicRule("Sintaxe e classes de palavras", listOf("sintaxe", "sujeito", "predicado", "adjunto", "complemento verbal", "classe gramatical")),
        TopicRule("Morfologia e formação de palavras", listOf("morfologia", "formacao de palavras", "prefixo", "sufixo", "derivacao")),
        TopicRule("Coesão e coerência", listOf("coesao", "coerencia", "referencia textual", "conectivo")),
        TopicRule("Reescrita de frases", listOf("reescrita", "reescrever", "sentido original")),
        TopicRule("Redação oficial", listOf("redacao oficial", "oficio", "memorando")),
        TopicRule("Semântica e tipologia textual", listOf("semantica", "tipologia textual", "genero textual", "sinonimo", "antonimo")),
    ),
    Discipline.CONSTITUCIONAL to listOf(
        TopicRule("Direitos e deveres individuais e coletivos · Art. 5º", listOf("art. 5", "artigo 5", "direitos e garantias fundamentais", "habeas corpus", "mandado de seguranca")),
        TopicRule("Direitos sociais · Arts. 6º a 11", listOf("direitos sociais", "art. 6", "art. 7")),
        TopicRule("Nacionalidade · Arts. 12 e 13", listOf("nacionalidade", "brasileiro nato", "naturalizado")),
        TopicRule("Direitos políticos · Arts. 14 a 16", listOf("direitos politicos", "alistamento eleitoral", "elegibilidade")),
        TopicRule("Organização político-administrativa · Arts. 18 a 31", listOf("organizacao politico-administrativa", "uniao, os estados", "municipios", "distrito federal")),
        TopicRule("Administração Pública · Arts. 37 a 41", listOf("art. 37", "concurso publico", "estabilidade", "acumulacao de cargos")),
        TopicRule("Poderes da República e processo legislativo", listOf("processo legislativo", "poder legislativo", "poder judiciario", "medida provisoria")),
        TopicRule("Controle de constitucionalidade", listOf("controle de constitucionalidade", "acao direta de inconstitucionalidade", "adi", "adpf")),
        TopicRule("Seguridade Social · Arts. 194 a 204", listOf("art. 194", "art. 195", "seguridade social")),
    ),
    Discipline.ADMINISTRATIVO to listOf(
        TopicRule("Licitações e contratos administrativos", listOf("licitacao", "pregao", "contrato administrativo", "lei 14.133")),
        TopicRule("Atos administrativos", listOf("ato administrativo", "anulacao", "revogacao", "convalidacao")),
        TopicRule("Poderes administrativos", listOf("poder de policia", "poder disciplinar", "poder hierarquico", "abuso de poder")),
        TopicRule("Agentes públicos e Lei nº 8.112/1990", listOf("lei 8.112", "servidor publico", "processo administrativo disciplinar", "pad")),
        TopicRule("Organização da Administração Pública", listOf("administracao direta", "administracao indireta", "autarquia", "empresa publica", "sociedade de economia mista", "fundacao publica")),
        TopicRule("Responsabilidade civil do Estado", listOf("responsabilidade civil do estado", "responsabilidade objetiva", "dano moral")),
        TopicRule("Controle e improbidade administrativa", listOf("improbidade", "controle externo", "tribunal de contas")),
        TopicRule("Transparência e acesso à informação", listOf("acesso a informacao", "lei 12.527", "transparencia")),
        TopicRule("Processo administrativo federal · Lei nº 9.784/1999", listOf("lei 9.784", "processo administrativo federal")),
        TopicRule("Serviços e bens públicos", listOf("servico publico", "bens publicos", "concessao", "permissao")),
    ),
    Discipline.ETICA to listOf(
        TopicRule("Vedações ao servidor", listOf("vedado ao servidor", "vedacoes")),
        TopicRule("Deveres do servidor", listOf("deveres do servidor", "dever fundamental")),
        TopicRule("Comissões de Ética", listOf("comissao de etica", "comissoes de etica")),
        TopicRule("Sistema de Gestão da Ética · Decreto 6.029/2007", listOf("6.029", "sistema de gestao da etica")),
        TopicRule("Conflitos de interesses e integridade", listOf("conflito de interesses", "integridade")),
        TopicRule("Apuração e procedimento ético", listOf("apuracao", "procedimento etico", "censura")),
        TopicRule("Ética e moral", listOf("etica e moral", "conceito de etica")),
    ),
    Discipline.INFORMATICA to listOf(
        TopicRule("Correio eletrônico", listOf("correio eletronico", "e-mail", "email", "outlook", "thunderbird")),
        TopicRule("Computação na nuvem", listOf("computacao em nuvem", "nuvem", "cloud")),
        TopicRule("Redes, Internet e Intranet", listOf("intranet", "internet", "rede de computadores", "protocolo", "tcp/ip", "navegador")),
        TopicRule("Editores de texto e planilhas", listOf("planilha", "excel", "calc", "editor de texto", "word", "writer")),
        TopicRule("Apresentações · PowerPoint e Impress", listOf("powerpoint", "impress", "apresentacao de slides")),
        TopicRule("Sistemas operacionais · Windows e Linux", listOf("windows", "linux", "sistema operacional")),
        TopicRule("Segurança da informação", listOf("malware", "virus", "phishing", "criptografia", "backup", "firewall", "senha")),
    ),
    Discipline.RACIOCINIO_LOGICO to listOf(
        TopicRule("Porcentagem e operações com conjuntos", listOf("porcentagem", "conjuntos", "%")),
        TopicRule("Análise combinatória e probabilidade", listOf("probabilidade", "combinacao", "permutacao", "arranjo")),
        TopicRule("Razões, proporções e médias", listOf("proporcao", "razao", "media aritmetica", "regra de tres")),
        TopicRule("Aritmética, equações e sequências", listOf("sequencia", "progressao", "equacao", "funcao")),
        TopicRule("Equivalências e negações lógicas", listOf("equivalencia logica", "negacao", "contrapositiva")),
        TopicRule("Lógica de argumentação e diagramas lógicos", listOf("argumento", "premissa", "conclusao", "diagrama")),
    ),
)

/** Tópico efetivo: específico se houver; senão, inferido por palavras-chave. */
internal fun effectiveTopic(question: Question): String? {
    val topic = question.topic?.trim()?.takeIf { it.isNotEmpty() }
    if (topic != null && topic !in genericTopics) return topic
    val discipline = disciplineFor(question.subject)
    val rules = topicRules[discipline].orEmpty()
    if (rules.isEmpty()) return topic
    val text = normalized(question.prompt + " " + question.explanation)
    val best = rules.map { rule -> rule to rule.keywords.count { it in text } }
        .filter { it.second > 0 }
        .maxByOrNull { it.second }
    return best?.first?.topic ?: topic
}

internal fun effectiveDifficulty(question: Question): String? {
    questionDifficulty(question)?.let { return it }
    val explicit = question.difficulty?.trim()
    if (!explicit.isNullOrEmpty() && !explicit.equals("Não classificada", ignoreCase = true)) {
        return null // rótulo desconhecido: não inventar por cima
    }
    var score = 0
    val prompt = normalized(question.prompt)
    if (question.prompt.length > 420) score += 2 else if (question.prompt.length > 220) score += 1
    if (question.options.size >= 5) score += 1
    if (question.options.any { it.length > 90 }) score += 1
    if (listOf("exceto", "incorreta", "nao e correto", "salvo", "ressalv").any { it in prompt }) score += 1
    if (Regex("\\d").containsMatchIn(question.prompt)) score += 1
    if (listOf("lei n", "art.", "decreto", "emenda constitucional", "sumula").any { it in prompt }) score += 1
    if (question.explanation.length > 700) score += 1
    return when {
        score >= 4 -> "Difícil"
        score >= 2 -> "Médio"
        else -> "Fácil"
    }
}
