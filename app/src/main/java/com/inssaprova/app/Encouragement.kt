
package com.inssaprova.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.inssaprova.app.data.Attempt
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.delay

private val bibleMessages = listOf(
    "Colossenses 3:23|Faça seu trabalho de coração, como para o Senhor.",
    "Filipenses 4:6-7|Apresente suas preocupações a Deus em oração.",
    "Provérbios 16:3|Consagre ao Senhor aquilo que você faz.",
    "Tiago 1:5|Peça sabedoria a Deus.",
    "Gálatas 6:9|Não se canse de fazer o bem.",
    "Provérbios 21:5|Os planos do diligente conduzem à prosperidade.",
    "Salmos 37:5|Entregue seu caminho ao Senhor e confie nele.",
    "Josué 1:9|Seja forte e corajoso, confiando na presença de Deus.",
    "Eclesiastes 9:10|Faça com empenho aquilo que estiver ao seu alcance.",
    "Romanos 12:12|Alegre-se na esperança e persevere na oração.",
    "Salmos 90:12|Peça a Deus sabedoria para aproveitar seus dias.",
    "Provérbios 4:7|Busque sabedoria e entendimento.",
    "Provérbios 2:6|O Senhor é quem concede sabedoria.",
    "Salmos 121:2|Seu socorro vem do Senhor.",
    "Isaías 40:31|Os que esperam no Senhor renovam suas forças.",
    "Salmos 46:1|Deus é refúgio e fortaleza nas dificuldades.",
    "Filipenses 4:13|Cristo fortalece para enfrentar as circunstâncias.",
    "Romanos 5:3-4|As tribulações produzem perseverança e experiência.",
    "Tiago 1:12|Bem-aventurado aquele que persevera na provação.",
    "Hebreus 12:1|Corra com perseverança a carreira proposta.",
    "1 Coríntios 15:58|Permaneça firme e constante na obra do Senhor.",
    "Provérbios 13:4|A diligência produz frutos.",
    "Provérbios 14:23|O trabalho dedicado traz proveito.",
    "Provérbios 12:24|A diligência é uma virtude.",
    "Provérbios 10:4|Valorize o trabalho diligente.",
    "Provérbios 6:6|Aprenda com a diligência da formiga.",
    "Provérbios 19:20|Ouça conselhos e aceite instrução.",
    "Provérbios 18:15|O coração sábio busca conhecimento.",
    "Provérbios 15:22|Bons conselhos ajudam no planejamento.",
    "Provérbios 16:9|O homem planeja, mas o Senhor dirige seus passos.",
    "Salmos 119:105|A Palavra de Deus ilumina o caminho.",
    "Salmos 119:66|Peça conhecimento e bom discernimento.",
    "Salmos 25:4-5|Peça ao Senhor que ensine seus caminhos.",
    "Salmos 32:8|Deus ensina e orienta o caminho.",
    "Salmos 56:3|Quando sentir medo, confie em Deus.",
    "Salmos 55:22|Entregue ao Senhor suas preocupações.",
    "Salmos 62:5|Descanse em Deus, de quem vem sua esperança.",
    "Salmos 27:14|Espere no Senhor com coragem.",
    "Salmos 34:4|Busque o Senhor em meio aos temores.",
    "Salmos 31:24|Tenha coragem e espere no Senhor.",
    "Salmos 103:2|Não se esqueça dos benefícios do Senhor.",
    "Salmos 118:24|Alegre-se pelo dia que o Senhor fez.",
    "Mateus 6:34|Não antecipe as preocupações de amanhã.",
    "Mateus 11:28|Cristo oferece descanso aos cansados.",
    "1 Pedro 5:7|Entregue a Deus suas ansiedades.",
    "2 Timóteo 1:7|Deus concede poder, amor e domínio próprio.",
    "2 Timóteo 2:15|Dedique-se a apresentar-se aprovado diante de Deus.",
    "1 Tessalonicenses 5:18|Cultive gratidão em todas as circunstâncias.",
    "1 Tessalonicenses 5:17|Persevere na oração.",
    "Efésios 5:15-16|Viva com sabedoria e aproveite bem o tempo.",
    "Efésios 6:10|Fortaleça-se no Senhor.",
    "Filipenses 3:13-14|Prossiga em direção ao alvo em Cristo.",
    "Filipenses 4:8|Concentre-se no que é verdadeiro, justo e digno.",
    "2 Coríntios 12:9|A graça de Deus é suficiente na fraqueza.",
    "Romanos 8:28|Deus opera para o bem daqueles que o amam.",
    "Romanos 15:13|Que Deus o encha de alegria, paz e esperança.",
    "Lamentações 3:22-23|As misericórdias do Senhor se renovam a cada manhã.",
    "Miqueias 6:8|Pratique a justiça, ame a misericórdia e ande humildemente com Deus.",
    "Eclesiastes 3:1|Há um tempo determinado para cada propósito.",
    "1 Coríntios 9:25|Aprenda o valor da disciplina e do domínio próprio."
)

private val motivationalMessages = listOf(
    "A constância vale mais que a intensidade ocasional.",
    "Uma questão de cada vez.",
    "Cada erro corrigido é uma oportunidade de aprender.",
    "Estude com propósito, não apenas por obrigação.",
    "O progresso começa com o primeiro passo.",
    "Respeite seu ritmo, mas mantenha a disciplina.",
    "Aprender exige prática e revisão.",
    "Pequenos avanços diários produzem grandes resultados.",
    "Não confunda dificuldade com incapacidade.",
    "O conhecimento cresce com a repetição consciente.",
    "Priorize compreender antes de memorizar.",
    "Seu desempenho de hoje não define seu limite.",
    "Transforme seus erros em conhecimento.",
    "Faça bem o que está ao seu alcance hoje.",
    "A preparação é construída diariamente.",
    "Disciplina também significa saber descansar.",
    "Concentre-se na próxima questão.",
    "Revise aquilo que ainda não domina.",
    "Uma meta realista ajuda a manter a constância.",
    "Compare seu progresso com seu próprio histórico.",
    "Aprender é mais importante que acumular pontos.",
    "A revisão fortalece o conhecimento.",
    "Estude com atenção, não com pressa.",
    "Não abandone o plano por causa de um dia difícil.",
    "Organize suas prioridades antes de começar.",
    "O descanso faz parte da preparação.",
    "Valorize cada etapa concluída.",
    "Ajuste sua estratégia quando necessário.",
    "Mantenha o foco no processo.",
    "Termine o dia sabendo o que aprendeu."
)

private data class ReformedReflection(val message: String, val author: String, val source: String)

private val reformedReflections = listOf(
    ReformedReflection(
        "Ore pelo trabalho que está em suas mãos. As tarefas pequenas também podem ser entregues a Deus.",
        "Charles Spurgeon",
        "https://www.spurgeon.org/sermons/established-work",
    ),
    ReformedReflection(
        "Considere como suas habilidades podem servir ao próximo no trabalho para o qual Deus o chama.",
        "R. C. Sproul",
        "https://learn.ligonier.org/articles/gods-will-and-your-job",
    ),
    ReformedReflection(
        "Dedique a Cristo o trabalho que você tem diante de si e deixe que suas boas ações honrem a Deus.",
        "John Piper",
        "https://www.desiringgod.org/articles/lord-focused-living-at-work",
    ),
    ReformedReflection(
        "Use com cuidado o tempo que recebeu. Reserve parte dele para atividades que enriquecem a vida.",
        "R. C. Sproul",
        "https://www.ligonier.org/posts/productivity-simple-tricks",
    ),
)

@Composable
private fun encouragementDate(): LocalDate {
    var date by remember { mutableStateOf(LocalDate.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            date = LocalDate.now()
            delay(30000)
        }
    }
    return date
}

internal enum class EncouragementType(val key: String, val label: String) {
    BIBLE("bible", "Versículos bíblicos"),
    MOTIVATIONAL("motivational", "Mensagens motivacionais"),
    REFORMED("reformed", "Reflexões cristãs reformadas"),
}

internal val defaultEncouragementTypes = setOf(EncouragementType.BIBLE, EncouragementType.MOTIVATIONAL)

internal fun readEncouragementTypes(mode: String?): Set<EncouragementType>? = when (mode) {
    "both" -> defaultEncouragementTypes
    "off" -> emptySet()
    null -> null
    else -> {
        val keys = mode.split("+")
        EncouragementType.entries.filter { it.key in keys }.toSet().takeIf { it.size == keys.size }
    }
}

internal fun Set<EncouragementType>.encouragementMode(): String = when (this) {
    emptySet<EncouragementType>() -> "off"
    defaultEncouragementTypes -> "both"
    else -> EncouragementType.entries.filter { it in this }.joinToString("+") { it.key }
}

@Composable
internal fun EncouragementCard(
    place: String,
    onDisplayed: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences("study_encouragement", 0)
    }
    val selected = readEncouragementTypes(prefs.getString("mode", null)) ?: defaultEncouragementTypes
    if (selected.isEmpty() || !prefs.getBoolean(place, true)) return

    val date = encouragementDate()
    val offset = when (place) {
        "before" -> 7L
        "after" -> 14L
        "goal" -> 21L
        else -> 0L
    }
    val day = date.toEpochDay() + offset
    val types = EncouragementType.entries.filter { it in selected }
    val count = types.size.toLong()
    val type = types[Math.floorMod(day, count).toInt()]
    val index = Math.floorDiv(day, count)
    val biblical = type == EncouragementType.BIBLE
    val reflection = if (type == EncouragementType.REFORMED) {
        reformedReflections[Math.floorMod(index, reformedReflections.size.toLong()).toInt()]
    } else {
        null
    }
    val message = if (reflection != null) {
        reflection.message
    } else {
        val messages = if (biblical) bibleMessages else motivationalMessages
        messages[Math.floorMod(index, messages.size.toLong()).toInt()]
    }

    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Row(
            Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
          AprovinhoImage(
            if (place == "goal") AprovinhoPose.TROFEU else AprovinhoPose.PENSANDO,
            size = 56.dp,
          )
          Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
          ) {
            Text(
                when {
                    place == "goal" -> "Meta diária conquistada!"
                    reflection != null -> "Reflexão cristã reformada"
                    biblical -> "Palavra de incentivo"
                    else -> "Mensagem de incentivo"
                },
                style = MaterialTheme.typography.labelLarge
            )
            Text(
                if (biblical) message.substringAfter("|") else message,
                style = MaterialTheme.typography.bodyMedium
            )
            if (reflection != null) {
                val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
                Text("${reflection.author} · Paráfrase", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { uriHandler.openUri(reflection.source) }) {
                    Text("Consultar fonte")
                }
            } else if (biblical) {
                Text(
                    message.substringBefore("|") + " · Paráfrase",
                    style = MaterialTheme.typography.bodySmall
                )
            }
          }
        }
    }

    LaunchedEffect(date, place) {
        onDisplayed?.invoke()
    }
}

@Composable
internal fun DailyGoalEncouragement(
    attempts: List<Attempt>,
    goal: Int
) {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences("study_encouragement", 0)
    }
    val today = encouragementDate()
    val answered = remember(attempts, today) {
        attempts.filter {
            Instant.ofEpochMilli(it.createdAt)
                .atZone(ZoneId.systemDefault())
                .toLocalDate() == today
        }.distinctBy { it.questionId }.size
    }

    var show by remember(today) {
        mutableStateOf(false)
    }

    LaunchedEffect(answered, goal, today) {
        if (answered >= goal &&
            prefs.getString("goal_seen", "") != today.toString()
        ) {
            show = true
        }
    }

    if (show && answered >= goal) {
        EncouragementCard("goal") {
            prefs.edit().putString(
                "goal_seen", today.toString()
            ).apply()
        }
    }
}

@Composable
internal fun EncouragementSettings() {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences("study_encouragement", 0)
    }
    var selected by remember {
        mutableStateOf(readEncouragementTypes(prefs.getString("mode", null)) ?: defaultEncouragementTypes)
    }

    EncouragementType.entries.forEach { type ->
        val checked = type in selected
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                value = checked,
                role = Role.Checkbox,
                onValueChange = { enabled ->
                    selected = if (enabled) selected + type else selected - type
                    prefs.edit().putString("mode", selected.encouragementMode()).apply()
                }
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            Checkbox(checked = checked, onCheckedChange = null)
            Text(type.label)
        }
    }

    HorizontalDivider()
    Text("Onde exibir")

    listOf(
        "home" to "Tela inicial",
        "before" to "Antes das sessões",
        "after" to "Após as sessões",
        "goal" to "Ao atingir a meta diária"
    ).forEach { (key, label) ->
        var checked by remember {
            mutableStateOf(prefs.getBoolean(key, true))
        }
        Row(
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            Checkbox(
                checked = checked,
                enabled = selected.isNotEmpty(),
                onCheckedChange = {
                    checked = it
                    prefs.edit().putBoolean(key, it).apply()
                }
            )
            Text(label)
        }
    }

    Text(
        "60 referências bíblicas e 30 mensagens motivacionais. " +
        "Conteúdo offline, sem interrupções durante as questões.",
        style = MaterialTheme.typography.bodySmall
    )
}
