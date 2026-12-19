package com.inssaprova.app

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Aprovinho, mascote do INSS Aprova Web, nas mesmas poses/contextos do site.
 *
 * Regra TDAH (igual ao site): imagem estática, só em pontos de pausa
 * (meta do dia, boas-vindas, tela de acesso, cabeçalho do Circuito de
 * Estudo, frase do dia e meta conquistada). Nunca durante uma questão ou
 * flashcard, sem piscar nem seguir a tela. Como não há animação alguma,
 * "remover animações"/animator duration scale do Android e o modo foco do
 * app já ficam respeitados por construção.
 */
internal enum class AprovinhoPose(@DrawableRes val drawable: Int) {
    /** Meta do dia. */
    APONTANDO(R.drawable.aprovinho_apontando),

    /** Onboarding/boas-vindas. */
    ACENANDO(R.drawable.aprovinho_acenando),

    /** Cabeçalho do Circuito de Estudo. */
    CHAVE_FENDA(R.drawable.aprovinho_chave_fenda),

    /** Acesso ainda não liberado (equivalente ao limite grátis do site). */
    DESCANSANDO(R.drawable.aprovinho_descansando),

    /** Meta conquistada e tela de preço/acesso completo. */
    TROFEU(R.drawable.aprovinho_trofeu),

    /** Frase/versículo do dia. */
    PENSANDO(R.drawable.aprovinho_pensando),
}

@Composable
internal fun AprovinhoImage(
    pose: AprovinhoPose,
    size: Dp = 64.dp,
    modifier: Modifier = Modifier,
) {
    Image(
        painter = painterResource(pose.drawable),
        // Decorativo: o texto ao lado já diz tudo; não poluir o TalkBack.
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(16.dp)),
    )
}
