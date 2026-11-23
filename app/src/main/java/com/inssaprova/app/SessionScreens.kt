package com.inssaprova.app

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.inssaprova.app.data.Attempt
import com.inssaprova.app.data.Question
import com.inssaprova.app.data.StudySession
import com.inssaprova.app.ui.StudyViewModel
import java.util.Locale
import org.json.JSONArray

internal data class SessionSource(
    val title: String,
    val pool: List<Question>,
    val exam: Boolean = false,
)

@Composable
internal fun SessionSetup(source: SessionSource, active: Boolean, onCancel: () -> Unit,
    onStart: (Int, Int?, Int, Int, Boolean) -> Unit,
) {
    var count by rememberSaveable { mutableIntStateOf(20) }
    var minutes by rememberSaveable { mutableIntStateOf(30) }
    var points by rememberSaveable { mutableIntStateOf(1) }
    var penalty by rememberSaveable { mutableIntStateOf(-1) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    val amount = count.coerceAtMost(source.pool.size)

    TextButton(onClick = onCancel) { Text("Voltar") }
    Text(source.title, style = MaterialTheme.typography.headlineSmall)
    Text("${source.pool.size} questões disponíveis")
    Spacer(Modifier.height(12.dp))
    Text("Questões por sessão")
    NumberOptions(listOf(10, 20, 40), count, { it.toString() }) { count = it }
    if (source.exam) {
        Text("Tempo de prova")
        NumberOptions(listOf(15, 30, 60), minutes, { "$it min" }) { minutes = it }
        Text("Pontos por acerto")
        NumberOptions(listOf(1, 2), points, { "+$it" }) { points = it }
        Text("Pontos por erro")
        NumberOptions(listOf(-2, -1, 0), penalty, { it.toString() }) { penalty = it }
        Text("Itens em branco valem 0. O gabarito aparece ao entregar ou quando o tempo acabar.")
    } else {
        Text("As questões são embaralhadas. Você pode retomar a sessão depois.")
    }
    Spacer(Modifier.height(12.dp))
    Button(enabled = amount > 0, onClick = {
        if (active) confirm = true else onStart(amount, minutes.takeIf { source.exam }, points, penalty, false)
    }) { Text("Iniciar com $amount questões") }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Substituir a sessão em andamento?") },
            text = { Text("A sessão atual será encerrada e as marcações de um simulado ainda não entregue serão descartadas.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    onStart(amount, minutes.takeIf { source.exam }, points, penalty, true)
                }) { Text("Substituir") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun NumberOptions(options: List<Int>, selected: Int, label: (Int) -> String, choose: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { value ->
            FilterChip(selected = selected == value, onClick = { choose(value) }, label = { Text(label(value)) })
        }
    }
}

@Composable
internal fun ErrorNotebook(
    questions: List<Question>, attempts: List<Attempt>, onBack: () -> Unit, onPractice: (SessionSource) -> Unit,
) {
    var discipline by rememberSaveable { mutableStateOf<Discipline?>(null) }
    var unresolvedOnly by rememberSaveable { mutableStateOf(true) }
    var expanded by remember { mutableStateOf(false) }
    val latest = remember(attempts) { attempts.distinctBy { it.questionId }.associateBy { it.questionId } }
    val errors = remember(attempts) { attempts.asSequence().filter { !it.correct }.map { it.questionId }.toSet() }
    val filtered = remember(questions, discipline, unresolvedOnly, latest, errors) {
        questions.filter {
            it.id in errors && (!unresolvedOnly || latest[it.id]?.correct == false) &&
                (discipline == null || disciplineFor(it.subject) == discipline)
        }
    }

    TextButton(onClick = onBack) { Text("Voltar") }
    Text("Caderno de erros", style = MaterialTheme.typography.headlineSmall)
    Box {
        OutlinedButton(onClick = { expanded = true }) { Text(discipline?.label ?: "Todas as matérias") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            (listOf(null) + Discipline.entries).forEach { item ->
                DropdownMenuItem(text = { Text(item?.label ?: "Todas as matérias") }, onClick = {
                    discipline = item
                    expanded = false
                })
            }
        }
    }
    FilterChip(selected = unresolvedOnly, onClick = { unresolvedOnly = !unresolvedOnly },
        label = { Text("Somente erros ainda pendentes") })
    Text(if (filtered.isEmpty()) "Nenhuma questão errada neste filtro." else "${filtered.size} questões para revisar.")
    Button(enabled = filtered.isNotEmpty(), onClick = { onPractice(SessionSource("Revisão de erros", filtered)) }) {
        Text("Refazer questões")
    }
}

@Composable
internal fun SessionContent(
    session: StudySession,
    bank: Map<Int, Question>,
    remainingMillis: Long?,
    vm: StudyViewModel,
    scroll: ScrollState,
    onHome: () -> Unit,
) {
    val ids = remember(session.questionOrder) { session.questionIds() }
    val answers = remember(session.choices) { session.answers() }
    var confirmFinish by rememberSaveable(session.runId) { mutableStateOf(false) }
    var reviewPosition by rememberSaveable(session.runId) { mutableIntStateOf(-1) }
    val position = if (session.finished && reviewPosition >= 0) reviewPosition else session.position
    val question = bank[ids[position]]
    LaunchedEffect(reviewPosition) { if (session.finished) scroll.scrollTo(0) }
    if (session.finished && reviewPosition < 0) {
        val score = remember(session, bank) {
            ids.indices.count { answers[it] != null && answers[it] == bank[ids[it]]?.correctIndex }
        }
        val empty = answers.count { it == null }
        val wrong = ids.size - score - empty
        Text(if (session.isExam) "Resultado do simulado" else "Sessão concluída", style = MaterialTheme.typography.headlineSmall)
        Text(session.title)
        Text("Acertos: $score · Erros: $wrong · Em branco: $empty")
        if (session.isExam) Text("Pontuação: ${score * session.correctPoints + wrong * session.wrongPoints}")
        Button(onClick = { reviewPosition = 0 }) { Text("Revisar gabarito") }
        TextButton(onClick = onHome) { Text("Voltar às matérias") }
        return
    }
    if (question == null) {
        Text("Carregando a sessão…")
        return
    }
    val options = remember(question.id) {
        JSONArray(question.optionsJson).let { json -> List(json.length()) { json.getString(it) } }
    }
    val labels = if (options == listOf("Certo", "Errado")) options else options.mapIndexed { i, option -> "${'A' + i}. $option" }
    val answer = answers[position]
    val canAnswer = !session.finished && (session.isExam || answer == null) && remainingMillis != 0L

    key(position, session.finished) {
        Text(session.title, style = MaterialTheme.typography.titleMedium)
        if (remainingMillis != null && !session.finished) {
            val seconds = (remainingMillis + 999) / 1000
            Text("Tempo restante: " + String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60))
            Text("${answers.count { it != null }} de ${ids.size} respondidas")
        }
        Text("Questão ${position + 1} de ${ids.size} · ${disciplineFor(question.subject).label}",
            style = MaterialTheme.typography.titleMedium)
        if (disciplineFor(question.subject) == Discipline.PREVIDENCIARIO) {
            previdenciarioTopic(question.subject)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
        Spacer(Modifier.height(12.dp))
        Text(question.prompt)
        Spacer(Modifier.height(8.dp))
        labels.forEachIndexed { index, label ->
            val click = { vm.choose(session, question, index) }
            if (answer == index) {
                Button(enabled = canAnswer, onClick = click, modifier = Modifier.fillMaxWidth()) { Text("Marcada: $label") }
            } else {
                OutlinedButton(enabled = canAnswer, onClick = click, modifier = Modifier.fillMaxWidth()) { Text(label) }
            }
        }
        if (session.finished || (!session.isExam && answer != null)) {
            Text(when (answer) {
                null -> "Em branco"
                question.correctIndex -> "Resposta correta"
                else -> "Resposta incorreta"
            }, style = MaterialTheme.typography.titleMedium)
            Text("Gabarito: ${labels[question.correctIndex]}")
            Text(question.explanation)
            if (question.source != "Autoral") Text(question.source, style = MaterialTheme.typography.bodySmall)
        }
        when {
            session.finished -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = position > 0, onClick = { reviewPosition-- }) { Text("Anterior") }
                    OutlinedButton(enabled = position < ids.lastIndex, onClick = { reviewPosition++ }) { Text("Próxima") }
                }
                TextButton(onClick = { reviewPosition = -1 }) { Text("Voltar ao resumo") }
            }
            session.isExam -> {
                TextButton(enabled = answer != null && canAnswer, onClick = { vm.choose(session, question, null) }) {
                    Text("Deixar em branco")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = position > 0 && canAnswer, onClick = { vm.move(session, position - 1) }) { Text("Anterior") }
                    Button(enabled = position < ids.lastIndex && canAnswer, onClick = { vm.move(session, position + 1) }) { Text("Próxima") }
                }
                TextButton(enabled = canAnswer, onClick = { confirmFinish = true }) { Text("Entregar simulado") }
            }
            answer != null -> {
                Button(onClick = {
                    if (position == ids.lastIndex) vm.complete(session) else vm.move(session, position + 1)
                }) { Text(if (position == ids.lastIndex) "Concluir sessão" else "Próxima questão") }
            }
        }
    }
    if (confirmFinish && !session.finished) {
        AlertDialog(
            onDismissRequest = { confirmFinish = false },
            title = { Text("Entregar simulado?") },
            text = { Text("${answers.count { it == null }} itens estão em branco. Após a entrega você poderá revisar o gabarito.") },
            confirmButton = { TextButton(onClick = { confirmFinish = false; vm.complete(session) }) { Text("Entregar") } },
            dismissButton = { TextButton(onClick = { confirmFinish = false }) { Text("Continuar prova") } },
        )
    }
}

@Composable
internal fun Performance(questions: List<Question>, attempts: List<Attempt>) {
    val stats = remember(questions, attempts) {
        val byId = questions.associate { it.id to disciplineFor(it.subject) }
        val totals = byId.values.groupingBy { it }.eachCount()
        val attemptsByDiscipline = attempts.groupBy { byId[it.questionId] }
        Discipline.entries.map { subject ->
            val scoped = attemptsByDiscipline[subject].orEmpty()
            val correct = scoped.count { it.correct }
            val distinct = scoped.asSequence().map { it.questionId }.distinct().count()
            val total = totals[subject] ?: 0
            val rate = if (scoped.isEmpty()) "—" else "${correct * 100L / scoped.size}%"
            subject.label to "$correct acertos · ${scoped.size - correct} erros · $rate de acerto\n$distinct de $total questões diferentes respondidas"
        }
    }
    Text("Seu desempenho", style = MaterialTheme.typography.headlineSmall)
    Text("${attempts.size} respostas registradas")
    stats.forEach { (name, summary) ->
        Spacer(Modifier.height(12.dp))
        HorizontalDivider()
        Spacer(Modifier.height(8.dp))
        Text(name, style = MaterialTheme.typography.titleMedium)
        Text(summary)
    }
}
