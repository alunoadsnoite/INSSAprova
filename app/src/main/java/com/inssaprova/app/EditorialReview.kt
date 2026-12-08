package com.inssaprova.app

internal data class EditorialReview(
    val reference: String,
    val decisivePoint: String,
    val checkedOn: String = "23/11/2026",
)

internal fun editorialReview(id: Int): EditorialReview? = when (id) {
    1848 -> EditorialReview("Lei nº 8.213/1991, art. 16, II e §§ 1º e 4º",
        "A existência de dependente de classe anterior exclui as classes seguintes da prestação.")
    1901, 1908, 5660 -> EditorialReview("Lei nº 8.213/1991, art. 16, § 2º, com redação da Lei nº 15.108/2025",
        "A equiparação exige declaração do segurado e insuficiência de condições para sustento e educação próprios.")
    2523 -> EditorialReview("Lei nº 8.213/1991, arts. 26, IV, e 88",
        "O serviço social independe de carência. A carência do auxílio-reclusão pertence a outro requisito.")
    2535 -> EditorialReview("Lei nº 8.213/1991, arts. 25, I, e 26, II",
        "A doença profissional dispensa a carência para o benefício por incapacidade, preservados os demais requisitos.")
    5496 -> EditorialReview("Lei nº 8.213/1991, art. 15, VI e § 4º",
        "O inciso VI prevê até seis meses para o facultativo. O § 4º define quando ocorre a perda da qualidade.")
    5533 -> EditorialReview("Lei nº 8.213/1991, art. 60, § 3º",
        "A empresa paga o salário da segurada empregada nos primeiros quinze dias consecutivos de afastamento por doença.")
    5522, 5535 -> EditorialReview("Lei nº 8.213/1991, arts. 25, I, e 26, II",
        "A regra geral é de doze contribuições mensais. A exceção depende de hipótese legal de dispensa.")
    5528 -> EditorialReview("Lei nº 8.213/1991, arts. 26, I, e 77, § 2º, V",
        "Pensão por morte independe de carência. Dezoito contribuições podem influenciar sua duração para cônjuge ou companheiro.")
    5534 -> EditorialReview("Lei nº 8.213/1991, art. 60, caput e § 1º",
        "Para segurada empregada, a regra geral é o início do benefício no décimo sexto dia do afastamento.")
    5560, 5561 -> EditorialReview("Lei nº 8.213/1991, arts. 25, I, e 27-A",
        "Para aproveitar contribuições anteriores à perda da qualidade, a regra exige seis contribuições após a nova filiação e doze no total.")
    6187 -> EditorialReview(
        "Lei nº 8.742/1993, art. 20, § 14",
        "Na exclusão do cálculo da renda familiar, confira o tipo e o valor do benefício, quem recebe e quem requer o BPC. O § 14 usa a expressão ‘acima de 65 anos’; compare essa redação com o enunciado.",
        checkedOn = "04/12/2026",
    )
    else -> null
}


private val officialLegislation = mapOf(
    "8.212" to ("Lei 8.212/1991" to "https://www.planalto.gov.br/ccivil_03/leis/l8212cons.htm"),
    "8.213" to ("Lei 8.213/1991" to "https://www.planalto.gov.br/ccivil_03/leis/l8213cons.htm"),
    "8.742" to ("LOAS" to "https://www.planalto.gov.br/ccivil_03/leis/l8742compilado.htm"),
    "3.048" to ("Decreto 3.048/1999" to "https://www.planalto.gov.br/ccivil_03/decreto/d3048compilado.htm"),
)

internal fun officialLegislationLinks(reference: String?): List<Pair<String, String>> =
    if (reference == null) emptyList()
    else officialLegislation.filterKeys { number ->
        val digits = number.replace(".", "")
        val flexibleNumber = digits.take(1) + "[.]?" + digits.drop(1)
        Regex("(?<![0-9])$flexibleNumber(?![0-9])").containsMatchIn(reference) ||
            (number == "8.742" && Regex("\\bLOAS\\b", RegexOption.IGNORE_CASE).containsMatchIn(reference))
    }.values.toList()
