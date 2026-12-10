package com.inssaprova.app

/**
 * Fração segura para indicadores de progresso do Compose.
 *
 * `LinearProgressIndicator` exige valor finito entre 0 e 1 e lança
 * `IllegalArgumentException: current must not be NaN` caso contrário.
 * Divisões 0/0 (meta zerada, sessão vazia, domínio sem dados) geram NaN,
 * e `Float.coerceIn` NÃO filtra NaN — ele o propaga. Por isso toda
 * fração de progresso passa por aqui.
 */
fun Float.safeProgress(): Float =
    if (isFinite()) coerceIn(0f, 1f) else 0f

fun safeProgressFraction(numerator: Float, denominator: Float): Float =
    if (!numerator.isFinite() || !denominator.isFinite() || denominator <= 0f) {
        0f
    } else {
        (numerator / denominator).safeProgress()
    }

fun safeProgressFraction(numerator: Int, denominator: Int): Float =
    safeProgressFraction(numerator.toFloat(), denominator.toFloat())
