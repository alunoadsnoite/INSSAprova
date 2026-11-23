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
    else -> null
}
