package com.inssaprova.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.inssaprova.app.data.Attempt
import com.inssaprova.app.data.Question
import com.inssaprova.app.data.StudySession
import com.inssaprova.app.ui.DAY_MILLIS
import com.inssaprova.app.ui.StudyViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Normalizer
import java.util.Locale


internal data class SessionSource(
    val title: String,
    val pool: List<Question>,
    val exam: Boolean = false,
    val ordered: Boolean = false,
    val previousQuestions: List<Question> = emptyList(),
)

@Composable
internal fun SessionSetup(source: SessionSource, active: Boolean, onCancel: () -> Unit,
    onStart: (List<Question>, Int, Int?, Int, Int, Boolean) -> Unit,
) {
    val advancedNotebook = source.pool.isNotEmpty() && source.pool.all { it.advancedNotebookTopic == source.title }
    var advancedOnly by rememberSaveable { mutableStateOf(false) }
    var count by rememberSaveable { mutableIntStateOf(if (advancedNotebook) 30 else 20) }
    val pool = remember(source, advancedOnly) {
        if (advancedOnly) source.pool else source.pool + source.previousQuestions
    }
    var minutes by rememberSaveable { mutableIntStateOf(30) }
    var points by rememberSaveable { mutableIntStateOf(1) }
    var penalty by rememberSaveable { mutableIntStateOf(-1) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    val amount = count.coerceAtMost(pool.size)

    TextButton(onClick = onCancel) { Text("Voltar") }
    Text(source.title, style = MaterialTheme.typography.headlineSmall)
    if (source.previousQuestions.isNotEmpty()) {
        FilterChip(selected = advancedOnly, onClick = { advancedOnly = !advancedOnly },
            label = { Text("Só Caderno avançado") })
    }
    Text("${pool.size} questões disponíveis")
    Spacer(Modifier.height(12.dp))
    if (pool.size > 1) {
        Text("Questões por sessão")
        val sizes = when {
            !advancedNotebook -> listOf(10, 20, 40)
            pool.size <= 30 -> listOf(10, 20, 30)
            else -> listOf(10, 20, 30, 40)
        }
        NumberOptions(sizes, if (count in sizes) count else amount, { it.toString() }) { count = it }
    }
    if (source.exam) {
        Text("Tempo de prova")
        NumberOptions(listOf(15, 30, 60), minutes, { "$it min" }) { minutes = it }
        Text("Pontos por acerto")
        NumberOptions(listOf(1, 2), points, { "+$it" }) { points = it }
        Text("Pontos por erro")
        NumberOptions(listOf(-2, -1, 0), penalty, { it.toString() }) { penalty = it }
        Text("Itens em branco valem 0. O gabarito aparece ao entregar ou quando o tempo acabar.")
    } else {
        Text(if (source.ordered) "As questões seguem a ordem de prioridade da revisão."
            else "As questões são embaralhadas. Você pode retomar a sessão depois.")
    }
    Spacer(Modifier.height(12.dp))
    Button(enabled = amount > 0, onClick = {
        if (active) confirm = true else onStart(pool, amount, minutes.takeIf { source.exam }, points, penalty, false)
    }) { Text(if (amount == 1) "Resolver questão" else "Iniciar com $amount questões") }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Substituir a sessão em andamento?") },
            text = { Text("A sessão atual será encerrada e as marcações de um simulado ainda não entregue serão descartadas.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    onStart(pool, amount, minutes.takeIf { source.exam }, points, penalty, true)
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
private fun <T> calculateInBackground(initial: T, vararg inputs: Any?, calculate: () -> T): State<T> {
    val result = remember(*inputs) { mutableStateOf(initial) }
    LaunchedEffect(*inputs) {
        result.value = withContext(Dispatchers.Default) { calculate() }
    }
    return result
}

private val combiningMarks = Regex("\\p{M}+")

private fun String.searchable(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD).replace(combiningMarks, "").lowercase(Locale.ROOT)

@Composable
internal fun QuestionSearch(
    questions: List<Question>, onBack: () -> Unit, onQuestion: (Question) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var includeExplanations by rememberSaveable { mutableStateOf(false) }
    val index by calculateInBackground(emptyList<Pair<Question, String>>(), questions) {
        questions.map { question ->
            question to listOf(question.prompt, question.topic.orEmpty(), question.subject,
                disciplineFor(question.subject).label, question.source).joinToString(" ").searchable()
        }
    }
    val terms = remember(query) { query.searchable().split(Regex("\\s+")).filter { it.isNotBlank() } }
    val searchExplanations = includeExplanations
    val searchIndex = index
    val results by calculateInBackground(emptyList<Question>(), searchIndex, terms, searchExplanations) {
        if (terms.isEmpty()) emptyList() else searchIndex.mapNotNull { (question, text) ->
            val matches = terms.all { it in text } ||
                (searchExplanations && question.explanation.searchable().let { explanation ->
                    terms.all { it in text || it in explanation }
                })
            question.takeIf { matches }
        }
    }
    TextButton(onClick = onBack) { Text("Voltar") }
    Text("Buscar questões", style = MaterialTheme.typography.headlineSmall)
    OutlinedTextField(
        value = query, onValueChange = { query = it }, singleLine = true,
        label = { Text("Palavra-chave, matéria, subtema ou fonte") },
        modifier = Modifier.fillMaxWidth(),
    )
    FilterChip(
        selected = includeExplanations,
        onClick = { includeExplanations = !includeExplanations },
        label = { Text("Buscar normas também nas explicações") },
    )
    if (terms.isNotEmpty()) Text("${results.size} questões encontradas")
    results.take(30).forEach { question ->
        TextButton(onClick = { onQuestion(question) }) {
            Column(Modifier.fillMaxWidth()) {
                Text(question.topic ?: disciplineFor(question.subject).label, style = MaterialTheme.typography.labelMedium)
                Text(question.prompt, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
    }
    if (results.size > 30) Text("Exibindo 30 questões. Refine a busca para encontrar outras.")
}

@Composable
internal fun ErrorNotebook(
    questions: List<Question>, attempts: List<Attempt>, onBack: () -> Unit, onPractice: (SessionSource) -> Unit,
) {
    var discipline by rememberSaveable { mutableStateOf<Discipline?>(null) }
    var unresolvedOnly by rememberSaveable { mutableStateOf(true) }
    var recentOnly by rememberSaveable { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var visibleLimit by rememberSaveable(discipline, unresolvedOnly, recentOnly) { mutableIntStateOf(20) }
    var selected by rememberSaveable(discipline, unresolvedOnly, recentOnly) { mutableStateOf(intArrayOf()) }
    val currentDiscipline = discipline
    val pending = unresolvedOnly
    val recent = recentOnly
    val filtered by calculateInBackground(emptyList<Question>(), questions, attempts, currentDiscipline, pending, recent) {
        val cutoff = System.currentTimeMillis() - 7 * DAY_MILLIS
        val latest = attempts.distinctBy { it.questionId }.associateBy { it.questionId }
        val errors = attempts.asSequence()
            .filter { !it.correct && (!recent || it.createdAt >= cutoff) }
            .distinctBy { it.questionId }
            .associateBy { it.questionId }
        val matches = questions.filter {
            it.id in errors && (!pending || latest[it.id]?.correct == false) &&
                (currentDiscipline == null || disciplineFor(it.subject) == currentDiscipline)
        }
        if (recent) matches.sortedByDescending { errors[it.id]?.createdAt } else matches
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
    FilterChip(selected = recentOnly, onClick = { recentOnly = !recentOnly },
        label = { Text("Erros dos últimos 7 dias") })
    Text(if (filtered.isEmpty()) "Nenhuma questão errada neste filtro." else "${filtered.size} questões para revisar.")
    val pool = if (selected.isEmpty()) filtered else filtered.filter { it.id in selected }
    Button(enabled = pool.isNotEmpty(), onClick = {
        onPractice(SessionSource("Revisão de erros", pool, ordered = recentOnly))
    }) {
        Text(if (selected.isEmpty()) "Refazer questões" else "Refazer selecionadas · ${pool.size}")
    }
    if (selected.isNotEmpty()) {
        TextButton(onClick = { selected = intArrayOf() }) { Text("Limpar seleção") }
    }
    filtered.take(visibleLimit).forEach { question ->
        val checked = question.id in selected
        Row(
            modifier = Modifier.fillMaxWidth().toggleable(
                value = checked,
                role = Role.Checkbox,
                onValueChange = { selected = if (checked) selected.filterNot { it == question.id }.toIntArray()
                    else selected + question.id },
            ).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = checked, onCheckedChange = null)
            Spacer(Modifier.width(8.dp))
            Text(question.prompt, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
    if (filtered.size > visibleLimit) {
        TextButton(onClick = { visibleLimit += 20 }) { Text("Mostrar mais questões") }
    }
}

@Composable
internal fun SessionContent(
    session: StudySession,
    bank: Map<Int, Question>,
    remainingMillis: Long?,
    vm: StudyViewModel,
    scroll: ScrollState,
    onNextRandom: () -> Unit,
    onHome: () -> Unit,
) {
    val ids = remember(session.questionOrder) { session.questionIds() }
    val answers = remember(session.choices) { session.answers() }
    var confirmFinish by rememberSaveable(session.runId) { mutableStateOf(false) }
    var reviewPosition by rememberSaveable(session.runId) { mutableIntStateOf(-1) }
    val position = if (session.finished && reviewPosition >= 0) reviewPosition else session.position
    val question = bank[ids[position]]
    LaunchedEffect(reviewPosition) { if (session.finished) scroll.scrollTo(0) }
    if (session.finished && reviewPosition < 0 && !session.isRandomQuestion) {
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
    val options = question.options
    val labels = if (options == listOf("Certo", "Errado")) options else options.mapIndexed { i, option -> "${'A' + i}. $option" }
    val answer = answers[position]
    val canAnswer = !session.finished && (session.isExam || answer == null) && remainingMillis != 0L

    val answeredCount = answers.count { it != null }
    var explanationExpanded by rememberSaveable(session.runId, position) { mutableStateOf(false) }

    key(position, session.finished) {
        Text(session.title, style = MaterialTheme.typography.titleMedium)
        if (remainingMillis != null && !session.finished) {
            val seconds = (remainingMillis + 999) / 1000
            Text("Tempo restante: " + String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60))
        }
        if (!session.finished && !session.isRandomQuestion) {
            Text("$answeredCount de ${ids.size} respondidas")
            LinearProgressIndicator(
                progress = { answeredCount.toFloat() / ids.size },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        val discipline = disciplineFor(question.subject).label
        val heading = if (session.isRandomQuestion) discipline else "Questão ${position + 1} de ${ids.size} · $discipline"
        Text(heading, style = MaterialTheme.typography.titleMedium)
        question.topic?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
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
            if (question.explanation.isNotBlank()) {
                TextButton(onClick = { explanationExpanded = !explanationExpanded }) {
                    Text(if (explanationExpanded) "Ocultar explicação" else "Mostrar explicação")
                }
                if (explanationExpanded) Text(question.explanation)
            }
            if (question.source != "Autoral") Text(question.source, style = MaterialTheme.typography.bodySmall)
        }
        when {
            session.isRandomQuestion -> if (answer != null) {
                Button(onClick = onNextRandom) { Text("Sortear outra questão") }
                TextButton(onClick = onHome) { Text("Voltar ao início") }
            }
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
            else -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = position > 0, onClick = { vm.move(session, position - 1) }) {
                        Text("Anterior")
                    }
                    if (position < ids.lastIndex) {
                        Button(enabled = answer != null, onClick = { vm.move(session, position + 1) }) {
                            Text("Próxima")
                        }
                    }
                }
                if (answeredCount == ids.size) {
                    Button(onClick = { vm.complete(session) }) { Text("Concluir sessão") }
                }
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
    var expandedDiscipline by rememberSaveable { mutableStateOf<Discipline?>(null) }
    val results by calculateInBackground<PerformanceResults?>(null, questions, attempts) {
        PerformanceResults(questions, attempts)
    }
    val data = results
    Text("Seu desempenho", style = MaterialTheme.typography.headlineSmall)
    if (data == null) {
        Text("Carregando desempenho…")
        return
    }
    Text("${data.attemptCount} respostas registradas")
    Spacer(Modifier.height(12.dp))
    PerformanceCard(data.overall)
    Spacer(Modifier.height(16.dp))
    val mostMissed = data.mostMissed
    if (mostMissed.isNotEmpty()) {
        var showMostMissed by rememberSaveable { mutableStateOf(false) }
        TextButton(onClick = { showMostMissed = !showMostMissed }) {
            Text(if (showMostMissed) "Ocultar questões mais erradas" else "Ver questões mais erradas")
        }
        if (showMostMissed) {
            mostMissed.forEach { (question, errors) ->
                Text("$errors ${if (errors == 1) "erro" else "erros"} · ${question.topic ?: disciplineFor(question.subject).label}",
                    style = MaterialTheme.typography.labelMedium)
                Text(question.prompt)
                Spacer(Modifier.height(8.dp))
            }
        }
    }
    Text("Por matéria", style = MaterialTheme.typography.titleLarge)
    data.disciplines.forEach { (discipline, summary) ->
        Spacer(Modifier.height(8.dp))
        PerformanceCard(summary)
        val expanded = expandedDiscipline == discipline
        if (summary.totalQuestions > 0) {
            TextButton(onClick = { expandedDiscipline = if (expanded) null else discipline }) {
                Text(if (expanded) "Ocultar subtemas de ${discipline.label}" else "Ver subtemas de ${discipline.label}")
            }
        }
        if (expanded) {
            Column(
                modifier = Modifier.padding(start = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                data.topics[discipline].orEmpty().forEach { PerformanceCard(it) }
            }
        }
    }
}

private class PerformanceResults(questions: List<Question>, attempts: List<Attempt>) {
    private val bank = questions.associateBy { it.id }
    private val byDiscipline = questions.groupBy { disciplineFor(it.subject) }
    private val attemptsById = attempts.groupBy { it.questionId }
    val attemptCount = attempts.size
    val overall = PerformanceSummary("Todas as matérias", attempts, questions.size)
    val disciplines = Discipline.entries.associateWith { summary(it.label, byDiscipline[it].orEmpty()) }
    val topics = byDiscipline.mapValues { (_, pool) ->
        pool.groupBy { it.topic ?: generalTopic }
            .toSortedMap(java.text.Collator.getInstance(Locale.forLanguageTag("pt-BR")))
            .map { (name, scoped) -> summary(name, scoped) }
    }
    val mostMissed = attempts.asSequence().filter { !it.correct }.groupingBy { it.questionId }.eachCount()
        .entries.asSequence()
        .sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenBy { it.key })
        .mapNotNull { (id, errors) -> bank[id]?.let { it to errors } }.take(5).toList()

    private fun summary(name: String, pool: List<Question>) =
        PerformanceSummary(name, pool.flatMap { attemptsById[it.id].orEmpty() }, pool.size)
}

private class PerformanceSummary(val name: String, attempts: List<Attempt>, val totalQuestions: Int) {
    val correct = attempts.count { it.correct }
    val errors = attempts.size - correct
    val answered = attempts.asSequence().map { it.questionId }.distinct().count()
    val accuracy = if (attempts.isEmpty()) null else correct.toFloat() / attempts.size
    val percent = if (attempts.isEmpty()) "—" else "${correct * 100L / attempts.size}%"
}

@Composable
private fun PerformanceCard(summary: PerformanceSummary) {
    val colors = MaterialTheme.colorScheme
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(summary.name, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(Modifier.size(88.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val stroke = 9.dp.toPx()
                        val inset = Offset(stroke / 2, stroke / 2)
                        val bounds = Size(size.width - stroke, size.height - stroke)
                        drawArc(
                            color = if (summary.accuracy == null) colors.outlineVariant else colors.error,
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = inset,
                            size = bounds,
                            style = Stroke(stroke),
                        )
                        if (summary.correct > 0) {
                            drawArc(
                                color = colors.primary,
                                startAngle = -90f,
                                sweepAngle = 360f * requireNotNull(summary.accuracy),
                                useCenter = false,
                                topLeft = inset,
                                size = bounds,
                                style = Stroke(stroke),
                            )
                        }
                    }
                    Text(summary.percent, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                }
                Column(Modifier.weight(1f)) {
                    if (summary.accuracy == null) {
                        Text("Sem respostas")
                    } else {
                        Text("${summary.correct} acertos", color = colors.primary)
                        Text("${summary.errors} erros", color = colors.error)
                    }
                    Text(
                        "${summary.answered} de ${summary.totalQuestions} questões diferentes respondidas",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}
