package com.inssaprova.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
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
import com.inssaprova.app.data.FULL_EXAM_ITEMS
import com.inssaprova.app.data.FULL_EXAM_MINUTES
import com.inssaprova.app.data.QuestionSource
import com.inssaprova.app.data.RANDOM_QUESTION_TITLE
import com.inssaprova.app.data.Question
import com.inssaprova.app.data.StudySession
import com.inssaprova.app.ui.DAY_MILLIS
import com.inssaprova.app.ui.StudyViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Normalizer
import java.util.Locale


internal val errorCauses = listOf(
    "Desatenção", "Interpretação", "Conteúdo", "Lei desatualizada",
    "Confundi conceitos", "Respondi por chute",
)

internal fun canonicalErrorCause(reason: String): String = when (reason.trim()) {
    "Falta de atenção" -> "Desatenção"
    "Interpretei incorretamente" -> "Interpretação"
    "Não conhecia o conteúdo" -> "Conteúdo"
    else -> reason.trim()
}

internal data class SessionSource(
    val title: String,
    val pool: List<Question>,
    val exam: Boolean = false,
    val fullExam: Boolean = false,
    val ordered: Boolean = false,
    val previousQuestions: List<Question> = emptyList(),
    val fixedSize: Int? = null,
)

@Composable
internal fun SessionSetup(source: SessionSource, active: Boolean, onCancel: () -> Unit,
    attempts: List<Attempt> = emptyList(),
    onStart: (List<Question>, Int, Int?, Int, Int, Boolean) -> Unit,
) {
    val random = source.title == RANDOM_QUESTION_TITLE
    var topic by rememberSaveable(source.title) { mutableStateOf<String?>(null) }
    var topicMenu by remember { mutableStateOf(false) }
    var priority by rememberSaveable(source.title) { mutableStateOf("Todas") }
    val latest = remember(random, attempts) {
        if (random) attempts.sortedBy { it.createdAt }.associateBy { it.questionId } else emptyMap()
    }
    val advancedPool = remember(source) { source.pool.filter { it.advancedNotebookTopic == source.title } }
    val advancedNotebook = advancedPool.isNotEmpty()
    val levelPools = remember(source) { (source.pool + source.previousQuestions).distinctBy { it.id }.groupBy { effectiveDifficulty(it) } }
    var level by rememberSaveable(source.title) { mutableStateOf<String?>(null) }
    var examDiscipline by rememberSaveable(source.title) {
        mutableStateOf<Discipline?>(null)
    }
    var disciplineMenu by remember { mutableStateOf(false) }
    var advancedOnly by rememberSaveable { mutableStateOf(false) }
    var count by rememberSaveable { mutableIntStateOf(if (advancedNotebook) 30 else 20) }
    val basePool = remember(source, advancedOnly, level) {
        when {
            advancedOnly -> advancedPool
            level == "Misto" -> (source.pool + source.previousQuestions)
                .distinctBy { it.id }
                .filter { effectiveDifficulty(it) != null }
            level != null -> levelPools[level].orEmpty()
            else -> source.pool + source.previousQuestions
        }
    }
    val pool = remember(basePool, examDiscipline, source.fullExam) {
        basePool.filter {
            source.fullExam || examDiscipline == null ||
                disciplineFor(it.subject) == examDiscipline
        }
    }

    val topics = remember(random, pool) {
        if (random) pool.mapNotNull { it.topic?.takeIf(String::isNotBlank) }.distinct().sorted()
        else emptyList()
    }
    val selectedPool = remember(pool, level, count, random, topic, priority, latest, source.fullExam) {
        when {
            random -> {
                val matching = pool.filter { topic == null || topic == it.topic }
                val preferred = when (priority) {
                    "Inéditas" -> matching.filter { it.id !in latest }
                    "Erros" -> matching.filter { latest[it.id]?.correct == false }
                    else -> emptyList()
                }
                preferred.ifEmpty { matching }
            }
            level == "Misto" && source.exam && !source.fullExam -> balancedExamPool(pool, count)
            else -> pool
        }
    }

    var minutes by rememberSaveable { mutableIntStateOf(30) }
    var points by rememberSaveable { mutableIntStateOf(1) }
    var penalty by rememberSaveable { mutableIntStateOf(-1) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    val amount = if (source.fullExam) FULL_EXAM_ITEMS else (source.fixedSize ?: count).coerceAtMost(selectedPool.size)
    val duration = if (source.fullExam) FULL_EXAM_MINUTES else minutes.takeIf { source.exam }

    TextButton(onClick = onCancel) { Text("Voltar") }
    Text(source.title, style = MaterialTheme.typography.headlineSmall)
    if (source.title == "Questões comentadas · Cebraspe") {
        Text("Provas de 2022 a 2025. Gabaritos e comentários conforme a compilação.")
    }
    if (advancedNotebook && (source.previousQuestions.isNotEmpty() || levelPools.keys.any { it != null })) {
        FilterChip(selected = advancedOnly, onClick = { level = null; advancedOnly = !advancedOnly },
            label = { Text("Só Caderno avançado") })
    }
    if (!source.exam && !source.ordered) {
        (listOf("Todos") + listOf("Fácil", "Médio", "Difícil").filter { it in levelPools })
            .chunked(2).forEach { options ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.forEach { option ->
                        val difficulty = option.takeUnless { it == "Todos" }
                        FilterChip(
                            selected = !advancedOnly && level == difficulty,
                            onClick = {
                                advancedOnly = false
                                level = difficulty
                            },
                            label = {
                                Text(if (difficulty == null) option else "$option · ${levelPools[option].orEmpty().size}")
                            },
                        )
                    }
                }
            }
    }
    if ((source.exam || random) && !source.fullExam) {
        Text("Disciplina", style = MaterialTheme.typography.titleMedium)

        Box {
            OutlinedButton(onClick = { disciplineMenu = true }) {
                Text(examDiscipline?.label ?: "Todas as disciplinas")
            }

            DropdownMenu(
                expanded = disciplineMenu,
                onDismissRequest = { disciplineMenu = false }
            ) {
                DropdownMenuItem(
                    text = { Text("Todas as disciplinas") },
                    onClick = {
                        examDiscipline = null
                        topic = null
                        disciplineMenu = false
                    }
                )

                knownDisciplines.forEach { discipline ->
                    DropdownMenuItem(
                        text = { Text(discipline.label) },
                        onClick = {
                            examDiscipline = discipline
                            topic = null
                            disciplineMenu = false
                        }
                    )
                }
            }
        }

        if (random) {
            Box {
                OutlinedButton(onClick = { topicMenu = true }) { Text(topic ?: "Todos os assuntos") }
                DropdownMenu(expanded = topicMenu, onDismissRequest = { topicMenu = false }) {
                    DropdownMenuItem(text = { Text("Todos os assuntos") }, onClick = { topic = null; topicMenu = false })
                    topics.forEach { option ->
                        DropdownMenuItem(text = { Text(option) }, onClick = { topic = option; topicMenu = false })
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Todas", "Inéditas", "Erros").forEach { option ->
                    FilterChip(selected = priority == option, onClick = { priority = option }, label = { Text(option) })
                }
            }
        } else {
            Text("Dificuldade", style = MaterialTheme.typography.titleMedium)

            listOf("Todos", "Fácil", "Médio", "Difícil", "Misto")
                .chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { option ->
                            FilterChip(
                                selected = if (option == "Todos")
                                    level == null else level == option,
                                onClick = {
                                    level = option.takeUnless { it == "Todos" }
                                },
                                label = { Text(option) }
                            )
                        }
                    }
                }

            if (level == "Misto") {
                Text(
                    "40% fáceis, 40% médias e 20% difíceis. " +
                    "A quantidade pode ser reduzida se faltarem questões.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }

    Text("${selectedPool.size} questões disponíveis")

    if (level == "Misto" && selectedPool.size < count) {
        Text(
            "Apenas ${selectedPool.size} questões selecionadas " +
            "para a distribuição solicitada.",
            color = MaterialTheme.colorScheme.error
        )
    }
    Spacer(Modifier.height(12.dp))
    if (pool.size > 1 && !source.fullExam && source.fixedSize == null) {
        Text("Questões por sessão")
        val sizes = when {
            source.exam -> listOf(10, 20, 30, 60, 120)
            !advancedNotebook -> listOf(10, 20, 40)
            pool.size <= 30 -> listOf(10, 20, 30)
            else -> listOf(10, 20, 30, 40)
        }
        sizes.chunked(3).forEach { row ->
            NumberOptions(row, count, { it.toString() }) { count = it }
        }
    }
    if (source.fullExam) {
        Text("50 itens de conhecimentos básicos e 70 de específicos · 3h30")
        Text("+1 por acerto, −1 por erro e zero em branco")
        Text("Formato baseado no edital de 2022, com questões do banco atual.")
    } else if (source.exam) {
        Text("Tempo de prova")
        NumberOptions(listOf(15, 30, 60, 120), minutes, { "$it min" }) { minutes = it }
        Text("Pontos por acerto")
        NumberOptions(listOf(1, 2), points, { "+$it" }) { points = it }
        Text("Pontos por erro")
        NumberOptions(listOf(-2, -1, 0), penalty, { it.toString() }) { penalty = it }
        Text("Itens em branco valem 0. O gabarito aparece ao entregar ou quando o tempo acabar.")
    } else {
        Text(if (source.ordered) "As questões seguem a ordem da fila."
            else "As questões são embaralhadas. Você pode retomar a sessão depois.")
    }
    Spacer(Modifier.height(12.dp))
    Button(enabled = amount > 0, onClick = {
        if (active) confirm = true else onStart(selectedPool, amount, duration, if (source.fullExam) 1 else points, if (source.fullExam) -1 else penalty, false)
    }) { Text(if (amount == 1) "Resolver questão" else "Iniciar com $amount questões") }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Substituir a sessão em andamento?") },
            text = { Text("A sessão atual será encerrada e as marcações de um simulado ainda não entregue serão descartadas.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    onStart(selectedPool, amount, duration, if (source.fullExam) 1 else points, if (source.fullExam) -1 else penalty, true)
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
    questions: List<Question>, attempts: List<Attempt>, schedule: Map<Int, Long>,
    legacyIds: Map<Int, List<Int>>, onBack: () -> Unit, onPractice: (SessionSource) -> Unit,
) {
    val context = LocalContext.current
    val personal = remember(context) { context.getSharedPreferences("error_notebook_personal", android.content.Context.MODE_PRIVATE) }
    var personalVersion by remember { mutableIntStateOf(0) }
    var favoritesOnly by rememberSaveable { mutableStateOf(false) }
    var discipline by rememberSaveable { mutableStateOf<Discipline?>(null) }
    var stateFilter by rememberSaveable { mutableStateOf("Ativas") }
    var savedTopicFilter by rememberSaveable { mutableStateOf("") }
    val topicFilter = if (discipline == null || discipline == Discipline.PREVIDENCIARIO) {
        unifiedPrevidenciarioTopic(savedTopicFilter) ?: savedTopicFilter
    } else savedTopicFilter
    var difficultyFilter by rememberSaveable { mutableStateOf("Todas") }
    var topicMenu by remember { mutableStateOf(false) }
    var difficultyMenu by remember { mutableStateOf(false) }
    var stateMenu by remember { mutableStateOf(false) }
    val records = remember(attempts) { attempts.groupBy { it.questionId }.filterValues { rows -> rows.any { !it.correct } }.mapValues { (_, rows) ->
        val streak = rows.takeWhile { it.correct == rows.first().correct }.size
        when { !rows.first().correct && streak >= 3 -> "Crítica"; !rows.first().correct -> "Pendente"; streak >= 3 -> "Superada"; else -> "Em recuperação" }
    } }
    var recentOnly by rememberSaveable { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var visibleLimit by rememberSaveable(discipline, stateFilter, topicFilter, difficultyFilter, recentOnly, favoritesOnly) { mutableIntStateOf(20) }
    var selected by rememberSaveable(discipline, stateFilter, topicFilter, difficultyFilter, recentOnly, favoritesOnly) { mutableStateOf(intArrayOf()) }
    val currentDiscipline = discipline
    val state = stateFilter
    val recent = recentOnly
    val filtered by calculateInBackground(emptyList<Question>(), questions, attempts, currentDiscipline, state, topicFilter, difficultyFilter, recent, favoritesOnly, personalVersion, legacyIds) {
        val cutoff = System.currentTimeMillis() - 7 * DAY_MILLIS
        val latest = attempts.distinctBy { it.questionId }.associateBy { it.questionId }
        val errors = attempts.asSequence()
            .filter { !it.correct && (!recent || it.createdAt >= cutoff) }
            .distinctBy { it.questionId }
            .associateBy { it.questionId }
        val matches = questions.filter {
            it.id in errors && (!favoritesOnly || personal.isFavorite(it.id, legacyIds)) && (state == "Todas" || (state == "Ativas" && records[it.id] != "Superada") || records[it.id] == state) &&
                (topicFilter.isEmpty() || effectiveTopic(it) == topicFilter) &&
                (difficultyFilter == "Todas" || (if (it.sourceType == QuestionSource.AVANCADO) "Avançada" else effectiveDifficulty(it) ?: "Não classificada") == difficultyFilter) &&
                (currentDiscipline == null || disciplineFor(it.subject) == currentDiscipline)
        }
        matches.sortedWith(
            compareBy<Question> {
                if (records[it.id] == "Superada") 1 else 0
            }.thenByDescending {
                confidenceReviewPriority(latest[it.id])
            }.thenBy {
                when (records[it.id]) {
                    "Crítica" -> 0
                    "Pendente" -> 1
                    "Em recuperação" -> 2
                    else -> 3
                }
            }.thenBy {
                if (disciplineFor(it.subject) ==
                    Discipline.PREVIDENCIARIO) 0 else 1
            }.thenByDescending {
                errors[it.id]?.createdAt ?: 0L
            }
        )
    }

    TextButton(onClick = onBack) { Text("Voltar") }
    Text("Caderno de erros", style = MaterialTheme.typography.headlineSmall)

    val conceptualErrors = remember(questions, attempts) {
        val ids = questions.map { it.id }.toHashSet()

        latestConfidenceAttempts(attempts).count {
            it.questionId in ids &&
                !it.correct && it.confidence == 3
        }
    }

    if (conceptualErrors > 0) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor =
                    MaterialTheme.colorScheme.errorContainer
            )
        ) {
            Column(
                Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "Atenção: falsa certeza",
                    style = MaterialTheme.typography.titleMedium
                )

                Text("$conceptualErrors questões erradas com certeza.")

                Text(
                    "Revise os conceitos dessas questões antes de respondê-las novamente.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }


    val confidenceReviewGroups = remember(questions, attempts) {
        val latest = latestConfidenceAttempts(attempts)
            .associateBy { it.questionId }

        val ordered = questions.sortedWith(
            compareByDescending<Question> {
                confidenceReviewPriority(latest[it.id])
            }.thenBy {
                if (disciplineFor(it.subject) ==
                    Discipline.PREVIDENCIARIO) 0 else 1
            }
        )

        listOf(
            "Erros com certeza" to ordered.filter {
                latest[it.id]?.let { a ->
                    !a.correct && a.confidence == 3
                } == true
            },
            "Acertos por chute" to ordered.filter {
                latest[it.id]?.let { a ->
                    a.correct && a.confidence == 1
                } == true
            },
            "Acertos com dúvida" to ordered.filter {
                latest[it.id]?.let { a ->
                    a.correct && a.confidence == 2
                } == true
            }
        )
    }

    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "Revisão inteligente",
                style = MaterialTheme.typography.titleMedium
            )

            Text(
                "Reforce os conceitos e os conhecimentos ainda instáveis.",
                style = MaterialTheme.typography.bodySmall
            )

            confidenceReviewGroups.forEach { (label, pool) ->
                OutlinedButton(
                    enabled = pool.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        onPractice(
                            SessionSource(
                                label,
                                pool,
                                ordered = true
                            )
                        )
                    }
                ) {
                    Text("$label (${pool.size})")
                }
            }
        }
    }

    val knownRecords = remember(questions, records) { val ids = questions.map { it.id }.toHashSet(); records.filterKeys { it in ids } }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Painel de recuperação", style = MaterialTheme.typography.titleMedium)
            listOf("Pendente", "Crítica", "Em recuperação", "Superada").forEach { status ->
                TextButton(onClick = { stateFilter = status; discipline = null; savedTopicFilter = ""; difficultyFilter = "Todas"; recentOnly = false }) {
                    Text("$status: ${knownRecords.values.count { it == status }}")
                }
            }
        }
    }
    val recovered = knownRecords.values.count { it == "Superada" }
    val recoveryRate = safeProgressFraction(recovered, knownRecords.size)
    Text("Recuperação: ${(recoveryRate * 100).toInt()}%")
    LinearProgressIndicator(progress = { recoveryRate.safeProgress() }, modifier = Modifier.fillMaxWidth())
    val ranking = remember(questions, records) {
        questions.filter { it.id in records && records[it.id] != "Superada" }
            .groupingBy { disciplineFor(it.subject).label + " · " + (effectiveTopic(it) ?: "Sem tópico") }
            .eachCount().entries.sortedByDescending { it.value }.take(5)
    }
    if (ranking.isNotEmpty()) {
        Text("Tópicos prioritários", style = MaterialTheme.typography.titleMedium)
        ranking.forEach { Text("${it.key}: ${it.value} questões ativas") }
    }
    val causeCounts = remember(questions, records, personalVersion, legacyIds) {
        questions.filter { it.id in records }
            .mapNotNull { personal.readNotebookText("reason", it.id, legacyIds).firstOrNull() }
            .map { canonicalErrorCause(it) }
            .filter { it.isNotBlank() }
            .groupingBy { it }.eachCount()
    }
    if (causeCounts.isNotEmpty()) {
        Text("Causas dos erros", style = MaterialTheme.typography.titleMedium)
        causeCounts.entries.sortedByDescending { it.value }.forEach {
            Text("${it.key}: ${it.value}")
        }
        Text("Registre a causa em Histórico e anotações de cada questão.",
            style = MaterialTheme.typography.bodySmall)
    }
    val mission = remember(attempts, questions) {
        errorMissionProgress(
            attempts,
            System.currentTimeMillis(),
            questions.associateBy { it.id }
        )
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Missões de recuperação", style = MaterialTheme.typography.titleMedium)
            Text("Revisar 10 questões distintas hoje: ${mission.reviewedToday}/10")
            LinearProgressIndicator(progress = { safeProgressFraction(mission.reviewedToday.toFloat(), 10f) }, modifier = Modifier.fillMaxWidth())
            Text("Superar 5 questões críticas: ${mission.criticalRecovered}/5")
            LinearProgressIndicator(progress = { safeProgressFraction(mission.criticalRecovered.toFloat(), 5f) }, modifier = Modifier.fillMaxWidth())
            Text("XP de recuperação conquistado: ${mission.recoveryXp}")
            Text("Cada questão concede o bônus de recuperação uma única vez.", style = MaterialTheme.typography.bodySmall)
        }
    }
    val now = System.currentTimeMillis()
    val due = remember(questions, records, schedule, now) {
        questions.filter { it.id in records && (schedule[it.id] ?: Long.MAX_VALUE) <= now }
            .sortedWith(compareBy<Question> { if (records[it.id] == "Crítica") 0 else 1 }.thenBy { schedule[it.id] ?: Long.MAX_VALUE })
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Revisão de hoje", style = MaterialTheme.typography.titleMedium)
            Text("${due.size} questões com revisão vencida ou prevista")
            Button(enabled = due.isNotEmpty(), onClick = { onPractice(SessionSource("Revisão de hoje", due, ordered = true)) }) { Text("Iniciar revisão") }
        }
    }
    val summary = remember(questions, attempts) {
        val latest = attempts.distinctBy { it.questionId }
            .associateBy { it.questionId }
        val wrongIds = attempts.filter { !it.correct }
            .map { it.questionId }.toSet()

        questions.filter { it.id in wrongIds }
            .groupBy { disciplineFor(it.subject) }
            .mapValues { (_, pool) ->
                val pendingCount = pool.count {
                    records[it.id] != "Superada"
                }
                pendingCount to (pool.size - pendingCount)
            }
    }

    Text("Erros por matéria",
        style = MaterialTheme.typography.titleMedium)

    val orderedDisciplines = listOf(Discipline.PREVIDENCIARIO) +
        knownDisciplines.filter {
            it != Discipline.PREVIDENCIARIO
        }

    orderedDisciplines.forEach { item ->
        val (pendingCount, recoveredCount) =
            summary[item] ?: (0 to 0)

        Card(
            onClick = { discipline = item; savedTopicFilter = "" },
            modifier = Modifier.fillMaxWidth()
                .padding(vertical = 4.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (discipline == item)
                    MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(Modifier.padding(12.dp)) {
                Text(item.label,
                    style = MaterialTheme.typography.titleMedium)
                Text("$pendingCount pendentes · $recoveredCount recuperadas")

                LinearProgressIndicator(
                    progress = {
                        safeProgressFraction(
                            recoveredCount,
                            pendingCount + recoveredCount,
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                        .padding(top = 8.dp)
                )
            }
        }
    }

    Spacer(Modifier.height(16.dp))
    Box {
        OutlinedButton(onClick = { expanded = true }) { Text(discipline?.label ?: "Todas as matérias") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            (listOf(null) + knownDisciplines).forEach { item ->
                DropdownMenuItem(text = { Text(item?.label ?: "Todas as matérias") }, onClick = {
                    discipline = item; savedTopicFilter = ""
                    expanded = false
                })
            }
        }
    }
    Box {
        OutlinedButton(onClick = { stateMenu = true }) { Text("Estado: $stateFilter") }
        DropdownMenu(expanded = stateMenu, onDismissRequest = { stateMenu = false }) {
            listOf("Ativas", "Todas", "Pendente", "Crítica", "Em recuperação", "Superada").forEach { item ->
                DropdownMenuItem(text = { Text(item) }, onClick = { stateFilter = item; stateMenu = false })
            }
        }
    }
    val topics = remember(questions, records, discipline) {
        questions.filter { it.id in records && (discipline == null || disciplineFor(it.subject) == discipline) }
            .mapNotNull { effectiveTopic(it) }
            .distinct()
            .sortedWith(studyTopicComparator(discipline))
    }
    Box {
        OutlinedButton(onClick = { topicMenu = true }) { Text(topicFilter.ifEmpty { "Todos os tópicos" }) }
        DropdownMenu(expanded = topicMenu, onDismissRequest = { topicMenu = false }) {
            (listOf("") + topics).forEach { item ->
                DropdownMenuItem(text = { Text(item.ifEmpty { "Todos os tópicos" }) }, onClick = { savedTopicFilter = item; topicMenu = false })
            }
        }
    }
    Box {
        OutlinedButton(onClick = { difficultyMenu = true }) { Text("Dificuldade: $difficultyFilter") }
        DropdownMenu(expanded = difficultyMenu, onDismissRequest = { difficultyMenu = false }) {
            listOf("Todas", "Fácil", "Médio", "Difícil", "Avançada", "Não classificada").forEach { item ->
                DropdownMenuItem(text = { Text(item) }, onClick = { difficultyFilter = item; difficultyMenu = false })
            }
        }
    }
    FilterChip(selected = favoritesOnly, onClick = { favoritesOnly = !favoritesOnly }, label = { Text("Somente favoritas") })
    FilterChip(selected = recentOnly, onClick = { recentOnly = !recentOnly },
        label = { Text("Erros dos últimos 7 dias") })
    Text(if (filtered.isEmpty()) "Nenhuma questão errada neste filtro." else "${filtered.size} questões para revisar.")
    val pool = if (selected.isEmpty()) filtered else filtered.filter { it.id in selected }
    Button(enabled = pool.isNotEmpty(), onClick = {
        onPractice(SessionSource("Revisão de erros", pool, ordered = recentOnly))
    }) {
        Text(if (selected.isEmpty()) "Refazer questões" else "Refazer selecionadas · ${pool.size}")
    }
    OutlinedButton(enabled = pool.isNotEmpty(), onClick = {
        onPractice(SessionSource("Simulado de erros", pool, exam = true))
    }) { Text("Simulado de erros") }
    var historyId by rememberSaveable { mutableStateOf<Int?>(null) }
    val history = historyId?.let { selected ->
        legacyIds.entries.firstOrNull { selected in it.value }?.key ?: selected
    }
    if (history != null) {
        val rows = attempts.filter { it.questionId == history }
        var note by rememberSaveable(history) { mutableStateOf(personal.readNotebookText("note", history, legacyIds).joinToString("\n\n")) }
        var reason by rememberSaveable(history) { mutableStateOf(personal.readNotebookText("reason", history, legacyIds).firstOrNull().orEmpty()) }
        val reasons = errorCauses
        var reasonMenu by remember { mutableStateOf(false) }
        AlertDialog(onDismissRequest = { historyId = null }, title = { Text("Histórico de tentativas") }, text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                Text("${rows.size} tentativas · ${rows.count { it.correct }} acertos · ${rows.count { !it.correct }} erros")
                schedule[history]?.let { Text("Próxima revisão: " + java.text.DateFormat.getDateInstance().format(java.util.Date(it))) }
                Text("Motivo do erro (opcional)")
                Box {
                    OutlinedButton(onClick = { reasonMenu = true }) { Text(reason.ifEmpty { "Selecionar motivo" }) }
                    DropdownMenu(expanded = reasonMenu, onDismissRequest = { reasonMenu = false }) {
                        (listOf("") + reasons).forEach { item ->
                            DropdownMenuItem(text = { Text(item.ifEmpty { "Sem motivo" }) }, onClick = { reason = item; reasonMenu = false })
                        }
                    }
                }
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Anotação pessoal") }, modifier = Modifier.fillMaxWidth())
                rows.forEach { attempt ->
                    Text((if (attempt.correct) "Acerto" else "Erro") + " · " + java.text.DateFormat.getDateTimeInstance().format(java.util.Date(attempt.createdAt)))
                }
            }
        }, confirmButton = { TextButton(onClick = { personal.edit().putString(notebookKey("note", history, legacyIds), note)
            .putString(notebookKey("reason", history, legacyIds), reason).apply(); personalVersion++; historyId = null }) { Text("Salvar") } }, dismissButton = { TextButton(onClick = { historyId = null }) { Text("Cancelar") } })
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
            Column(Modifier.weight(1f)) {
                Text(records[question.id].orEmpty(), style = MaterialTheme.typography.labelMedium)
                Text(effectiveTopic(question) ?: disciplineFor(question.subject).label, style = MaterialTheme.typography.labelSmall)
                Text(question.prompt, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                TextButton(onClick = { historyId = question.id }) { Text("Histórico e anotações") }
                val favorite = remember(question.id, personalVersion, legacyIds) { personal.isFavorite(question.id, legacyIds) }
                TextButton(onClick = { personal.edit().putBoolean(notebookKey("favorite", question.id, legacyIds), !favorite).apply(); personalVersion++ }) {
                    Text(if (favorite) "Remover dos favoritos" else "Favoritar")
                }
            }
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
    questionElapsed: Long = 0L,
    onNextRandom: () -> Unit,
    onReviewCard: (Question) -> Unit,
    onHome: () -> Unit,
) {
    val ids = remember(session.questionOrder) { session.questionIds() }
    val answers = remember(session.choices) { session.answers() }
    val flags = remember(session.flaggedPositions) { session.flags() }
    val context = LocalContext.current
    val examPreferences = remember(context) {
        context.getSharedPreferences("exam_confidence", android.content.Context.MODE_PRIVATE)
    }
    val examConfidence = remember(session.runId) {
        androidx.compose.runtime.mutableStateMapOf<Int, Int>().apply {
            if (examPreferences.getString("run", null) == session.runId) {
                ids.indices.forEach { index ->
                    examPreferences.getInt(index.toString(), 0).takeIf { it in 1..3 }?.let { put(index, it) }
                }
            }
        }
    }
    fun saveExamConfidence(index: Int, value: Int?) {
        val editor = examPreferences.edit()
        if (examPreferences.getString("run", null) != session.runId) {
            editor.clear().putString("run", session.runId)
        }
        if (value == null) {
            examConfidence.remove(index)
            editor.remove(index.toString())
        } else {
            examConfidence[index] = value
            editor.putInt(index.toString(), value)
        }
        editor.apply()
    }
    var showMap by rememberSaveable(session.runId) { mutableStateOf(false) }
    var confirmFinish by rememberSaveable(session.runId) { mutableStateOf(false) }
    var reviewPosition by rememberSaveable(session.runId) { mutableIntStateOf(-1) }
    var showTopics by rememberSaveable(session.runId) { mutableStateOf(false) }
    val position = if (session.finished && reviewPosition >= 0) reviewPosition else session.position
    val question = bank[ids[position]]
    LaunchedEffect(reviewPosition) { if (session.finished) scroll.scrollTo(0) }
    if (showMap && session.isExam) {
        val currentItem = if (session.finished) reviewPosition else position
        ExamMap(answers, flags, currentItem, session.basicItems, onClose = { showMap = false }) { target ->
            showMap = false
            if (session.finished) reviewPosition = target else vm.move(session, target)
        }
    }
    if (session.finished && reviewPosition < 0 && !session.isRandomQuestion) {
        val result = remember(session, bank) {
            val loaded = ids.mapNotNull(bank::get)
            if (loaded.size == ids.size) examResult(session, loaded, answers) else null
        }
        if (result == null) {
            Text("Carregando a sessão…")
            return
        }
        if (session.title.isGuidedStudyTitle()) {
            val score = result.overall
            val card = ids.zip(answers).firstNotNullOfOrNull { (id, answer) ->
                bank[id]?.takeIf { answer != null && it.correctIndex != answer }
            } ?: bank[ids.first()]
            val colors = MaterialTheme.colorScheme
            Card(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                colors = CardDefaults.cardColors(
                    containerColor = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                ),
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Lição concluída", style = MaterialTheme.typography.labelLarge)
                    Text(session.title.stripGuidedStudyPrefix(), style = MaterialTheme.typography.headlineSmall)
                    Text("${score.correct} de ${ids.size} acertos")
                    LinearProgressIndicator(
                        progress = { safeProgressFraction(score.correct, ids.size) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (card != null) {
                Button(onClick = { onReviewCard(card) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Revisar flashcard")
                }
            }
            OutlinedButton(onClick = { reviewPosition = 0 }, modifier = Modifier.fillMaxWidth()) {
                Text("Revisar gabarito")
            }
            TextButton(onClick = onHome, modifier = Modifier.fillMaxWidth()) { Text("Voltar ao Circuito de Estudo") }
            return
        }
        Text(if (session.isExam) "Resultado do simulado" else "Sessão concluída", style = MaterialTheme.typography.headlineSmall)
        Text(session.title.guidedStudyDisplayTitle())
        val score = result.overall
        Text("Acertos: ${score.correct} · Erros: ${score.wrong} · Em branco: ${score.blank}")
        if (session.isExam) {
            Text("Nota líquida: ${score.net}", style = MaterialTheme.typography.titleMedium)
            if (session.basicItems > 0) {
                Text(session.examElapsedMillis?.let { "Tempo utilizado: ${examElapsedLabel(it)}" }
                    ?: "Tempo utilizado indisponível para este simulado.")
                val basic = requireNotNull(result.basic)
                val specific = requireNotNull(result.specific)
                ExamScoreSummary("Conhecimentos básicos", basic)
                ExamScoreSummary("Conhecimentos específicos", specific)
                Text("Mínimos eliminatórios · INSS 2022", style = MaterialTheme.typography.titleSmall)
                val thresholds = listOf(
                    Triple("Básicos", basic.net, 10),
                    Triple("Específicos", specific.net, 21),
                    Triple("Total", score.net, 36),
                )
                thresholds.forEach { (label, net, minimum) ->
                    val status = if (net >= minimum) "atingido" else "abaixo do mínimo"
                    Text("$label: $net / $minimum · $status")
                }
                if (score.wrong > 0) {
                    Button(onClick = { vm.reviewExamErrors(session) }) {
                        Text("Refazer erros · ${score.wrong}")
                    }
                }
                OutlinedButton(onClick = { showTopics = !showTopics }) {
                    Text(if (showTopics) "Ocultar desempenho por assunto" else "Ver desempenho por assunto")
                }
                if (showTopics) {
                    result.topics.forEach { topic ->
                        ExamScoreSummary("${topic.discipline.label} · ${topic.topic}", topic.score)
                    }
                }
            }
            val confidentErrors = ids.indices.filter { index ->
                val correctIndex = bank[ids[index]]?.correctIndex
                val marked = answers.getOrNull(index)
                examConfidence[index] == 3 && marked != null && correctIndex != null && marked != correctIndex
            }
            if (confidentErrors.isNotEmpty()) {
                Text("Erros com alta confiança: ${confidentErrors.size}")
                TextButton(onClick = { reviewPosition = confidentErrors.first() }) { Text("Ver primeiro erro com confiança alta") }
            }
            TextButton(onClick = { showMap = true }) { Text("Mapa de itens") }
        }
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

    var confidence by rememberSaveable(session.runId, position) {
        mutableStateOf<Int?>(null)
    }
    // Prática: seleção pendente até confirmar (evita toque acidental virar resposta).
    var pendingSelection by rememberSaveable(session.runId, position) {
        mutableStateOf<Int?>(null)
    }

    val answeredCount = answers.count { it != null }
    val isPrevidenciario = disciplineFor(question.subject) == Discipline.PREVIDENCIARIO
    var explanationExpanded by rememberSaveable(session.runId, position) { mutableStateOf(isPrevidenciario) }

    key(position, session.finished) {
        val guided = session.title.isGuidedStudyTitle()
        Text(session.title.guidedStudyDisplayTitle(), style = MaterialTheme.typography.titleMedium)
        if (!session.finished && !session.isRandomQuestion) {
            Text(if (guided) "Lição · ${position + 1} de ${ids.size}" else "$answeredCount de ${ids.size} respondidas")
            LinearProgressIndicator(
                progress = { safeProgressFraction(answeredCount, ids.size) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (session.isExam) {
            if (session.basicItems > 0) {
                Text(if (position < session.basicItems) "Conhecimentos básicos" else "Conhecimentos específicos")
            }
            TextButton(onClick = { showMap = true }) { Text("Mapa de itens") }
        }
        val discipline = disciplineFor(question.subject).label
        val heading = if (session.isRandomQuestion) discipline else "Questão ${position + 1} de ${ids.size} · $discipline"
        Text(heading, style = MaterialTheme.typography.titleMedium)
        if (questionXpMultiplier(question) == 2 && !session.isExam) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
            ) {
                Text(
                    "PREVIDENCIÁRIO · 2× XP",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                )
            }
        }
        question.topic?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        if (!session.isExam || session.finished) {
            trainingLevel(question.source)?.let { Text("Nível $it", style = MaterialTheme.typography.labelMedium) }
        }
        Spacer(Modifier.height(12.dp))
        Text(question.prompt)
        Spacer(Modifier.height(8.dp))
        if (canAnswer) {
            val selectedConfidence = if (session.isExam) examConfidence[position] else confidence
            Text(
                "Qual sua confiança? (opcional)",
                style = MaterialTheme.typography.labelMedium
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AnswerConfidence.entries.reversed().forEach { level ->
                    androidx.compose.material3.FilterChip(
                        selected = selectedConfidence == level.value,
                        onClick = {
                            val value = if (selectedConfidence == level.value) null else level.value
                            if (session.isExam) saveExamConfidence(position, value) else confidence = value
                        },
                        label = { Text(level.label) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        val answerButton: @Composable (Int, String, Modifier) -> Unit = { index, label, modifier ->
            val click = {
                if (session.isExam) {
                    vm.choose(session, question, index, null, null)
                } else {
                    // Só marca; a resposta vale ao tocar em "Confirmar resposta".
                    pendingSelection = index
                }
            }
            val marked = answer == index || (answer == null && pendingSelection == index)
            if (marked) {
                Button(enabled = canAnswer, onClick = click, modifier = modifier.heightIn(min = 48.dp)) { Text("Marcada: $label") }
            } else {
                OutlinedButton(enabled = canAnswer, onClick = click, modifier = modifier.heightIn(min = 48.dp)) { Text(label) }
            }
        }
        if (options == listOf("Certo", "Errado")) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                labels.forEachIndexed { index, label ->
                    answerButton(index, label, Modifier.weight(1f))
                }
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                labels.forEachIndexed { index, label ->
                    answerButton(index, label, Modifier.fillMaxWidth())
                }
            }
        }
        if (!session.isExam && !session.finished && answer == null) {
            Button(
                enabled = pendingSelection != null && canAnswer,
                onClick = {
                    pendingSelection?.let { selected ->
                        vm.choose(session, question, selected, questionElapsed, confidence)
                    }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text("Confirmar resposta") }
            if (pendingSelection != null) {
                Text("Você pode trocar a marcação antes de confirmar.", style = MaterialTheme.typography.bodySmall)
            }
        }
        if (session.finished || (!session.isExam && answer != null)) {
            Text(when (answer) {
                null -> "Em branco"
                question.correctIndex -> "Resposta correta"
                else -> "Resposta incorreta"
            }, style = MaterialTheme.typography.titleMedium, color = when (answer) {
                null -> MaterialTheme.colorScheme.onSurfaceVariant
                question.correctIndex -> MaterialTheme.colorScheme.secondary
                else -> MaterialTheme.colorScheme.error
            })
            Text("Gabarito: ${labels[question.correctIndex]}")
            if (!session.isExam && answer != null && confidence != null) {
                Text(
                    confidenceDiagnosis(
                        answer == question.correctIndex,
                        confidence
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            if (question.explanation.isNotBlank()) {
                TextButton(onClick = { explanationExpanded = !explanationExpanded }) {
                    Text(if (explanationExpanded) "Ocultar explicação" else "Mostrar explicação")
                }
                if (explanationExpanded) Text(question.explanation)
            }
            QuestionEditorialInfo(question)
            if (answer != null && answer != question.correctIndex) {
                if (!session.isExam) {
                    val notebookPrefs = remember(context) {
                        context.getSharedPreferences("error_notebook_personal", android.content.Context.MODE_PRIVATE)
                    }
                    var savedCause by rememberSaveable(question.id) {
                        mutableStateOf(notebookPrefs.getString("reason_${question.id}", "").orEmpty())
                    }
                    Text("Qual foi a causa do erro?", style = MaterialTheme.typography.labelMedium)
                    errorCauses.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            row.forEach { cause ->
                                FilterChip(
                                    selected = savedCause == cause,
                                    onClick = {
                                        savedCause = if (savedCause == cause) "" else cause
                                        notebookPrefs.edit().putString("reason_${question.id}", savedCause).apply()
                                    },
                                    label = { Text(cause) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
                TextButton(onClick = { onReviewCard(question) }) { Text("Revisar este erro em flashcard") }
            }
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
                val marked = position in flags
                TextButton(enabled = canAnswer, onClick = { vm.setFlag(session, !marked) }) {
                    Text(if (marked) "Remover marcação" else "Marcar para voltar")
                }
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
                    Button(onClick = { vm.complete(session, examConfidence.toMap()) }) { Text("Concluir sessão") }
                }
            }
        }
    }
    if (confirmFinish && !session.finished) {
        AlertDialog(
            onDismissRequest = { confirmFinish = false },
            title = { Text("Entregar simulado?") },
            text = { Text("${answers.count { it == null }} itens estão em branco. Após a entrega você poderá revisar o gabarito.") },
            confirmButton = { TextButton(onClick = { confirmFinish = false; vm.complete(session, examConfidence.toMap()) }) { Text("Entregar") } },
            dismissButton = { TextButton(onClick = { confirmFinish = false }) { Text("Continuar prova") } },
        )
    }
}

private fun examElapsedLabel(elapsedMillis: Long): String {
    val seconds = elapsedMillis / 1_000
    return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
}

@Composable
private fun ExamScoreSummary(label: String, score: ExamScore) {
    Text(label, style = MaterialTheme.typography.titleSmall)
    Text("${score.correct} acertos · ${score.wrong} erros · ${score.blank} em branco · ${score.net} pontos líquidos")
}

@Composable
private fun ExamMap(
    answers: List<Int?>, flags: Set<Int>, current: Int, basicItems: Int,
    onClose: () -> Unit, onSelect: (Int) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Mapa de itens") },
        text = {
            Column(Modifier.heightIn(max = 330.dp).verticalScroll(rememberScrollState())) {
                Text("✓ Respondida · — Em branco · ★ Marcada")
                val blocks = if (basicItems == 0) listOf("" to answers.indices)
                    else listOf("Básicos" to (0 until basicItems), "Específicos" to (basicItems until answers.size))
                for ((label, block) in blocks) {
                    if (label.isNotEmpty()) Text(label, style = MaterialTheme.typography.titleSmall)
                    for (row in block.chunked(3)) {
                        Row(Modifier.fillMaxWidth()) {
                            for (index in row) {
                                val answered = answers[index] != null
                                val marked = index in flags
                                val status = if (answered) "✓" else "—"
                                val description = buildString {
                                    append("Questão ${index + 1}, ")
                                    append(if (answered) "respondida" else "em branco")
                                    if (marked) append(", marcada")
                                    if (index == current) append(", questão atual")
                                }
                                TextButton(
                                    modifier = Modifier.weight(1f),
                                    enabled = index != current,
                                    onClick = { onSelect(index) },
                                ) {
                                    Text(
                                        "${index + 1} $status${if (marked) "★" else ""}",
                                        modifier = Modifier.clearAndSetSemantics { contentDescription = description },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Fechar") } },
    )
}

@Composable
private fun QuestionEditorialInfo(question: Question) {
    val origin = when (question.sourceType) {
        QuestionSource.CEBRASPE -> "Item de banca"
        QuestionSource.IMPORTADO -> "Material importado"
        else -> "Questão autoral"
    }
    Text("Origem · $origin", style = MaterialTheme.typography.labelMedium)
    Text(question.source, style = MaterialTheme.typography.bodySmall)
    val review = editorialReview(question.id)
    val reference = review?.reference ?: question.legalReference?.takeIf { it.isNotBlank() }
    if (review != null) {
        Text("Regra decisiva", style = MaterialTheme.typography.titleSmall)
        Text(review.decisivePoint, style = MaterialTheme.typography.bodySmall)
        Text("Conferida em ${review.checkedOn}", style = MaterialTheme.typography.bodySmall)
    }
    if (reference != null) Text("Referência · $reference", style = MaterialTheme.typography.bodySmall)
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    officialLegislationLinks(reference).forEach { (label, url) ->
        TextButton(onClick = { uriHandler.openUri(url) }) { Text("Consultar $label") }
    }
    if (question.sourceType == QuestionSource.CEBRASPE &&
        disciplineFor(question.subject) == Discipline.PREVIDENCIARIO
    ) {
        Text(
            "Gabarito registrado para o item. Para estudar a regra vigente, confira a redação e a data de vigência da norma.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
    val context = LocalContext.current
    val email = stringResource(R.string.developer_email)
    TextButton(onClick = {
        val subject = Uri.encode("INSSAprova · Revisão da questão #${question.id}")
        val body = Uri.encode(
            "Questão #${question.id}\nFonte: ${question.source}\n\nDescreva o problema e, se possível, informe a referência:",
        )
        val message = Uri.parse("mailto:$email?subject=$subject&body=$body")
        try {
            context.startActivity(Intent(Intent.ACTION_SENDTO, message))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "Envie a questão #${question.id} para $email", Toast.LENGTH_LONG).show()
        }
    }) { Text("Reportar problema") }
}

@Composable
internal fun Performance(
    questions: List<Question>, attempts: List<Attempt>, schedule: Map<Int, Long>,
    onPractice: (SessionSource) -> Unit,
) {
    var expandedDiscipline by rememberSaveable { mutableStateOf<Discipline?>(null) }
    val results by calculateInBackground<PerformanceResults?>(null, questions, attempts) {
        PerformanceResults(questions, attempts)
    }
    val training by calculateInBackground<TrainingRecommendation?>(null, questions, attempts, schedule) {
        recommendTraining(questions, attempts, schedule, System.currentTimeMillis())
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
    val next = training
    if (next != null) {
        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Seu próximo treino", style = MaterialTheme.typography.titleMedium)
                Text("${next.discipline.label} · ${next.topic}")
                Text(
                    next.reason,
                    style = MaterialTheme.typography.bodyMedium
                )
                if (next.discipline == Discipline.PREVIDENCIARIO) {
                    Text(
                        "Disciplina prioritária · 2× XP",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    "${next.pool.size} questões disponíveis",
                    style = MaterialTheme.typography.bodySmall
                )

                if (next.recentFirstAttempts >= 5) {
                    Text("${next.recentErrors} erros em ${next.recentFirstAttempts} primeiras tentativas recentes")
                }
                if (next.due > 0) Text("${next.due} questões com revisão vencida")
                Button(onClick = { onPractice(SessionSource(next.topic, next.pool, ordered = true)) }) {
                    Text("Iniciar treino recomendado")
                }
            }
        }
    }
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
    val disciplines = knownDisciplines.associateWith { summary(it.label, byDiscipline[it].orEmpty()) }
    val topics = byDiscipline.mapValues { (discipline, pool) ->
        pool.groupBy { effectiveTopic(it)?.takeIf { t -> t.isNotBlank() } ?: generalTopic }
            .toSortedMap(studyTopicComparator(discipline))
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
    private val first = attempts.asReversed().distinctBy { it.questionId }
    val answered = first.size
    val firstCorrect = first.count { it.correct }
    val reviewCount = attempts.size - answered
    val reviewCorrect = correct - firstCorrect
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
                        Text("Primeira tentativa · ${summary.firstCorrect * 100L / summary.answered}% (${summary.answered} itens)",
                            style = MaterialTheme.typography.bodySmall)
                        if (summary.reviewCount > 0) {
                            Text("Revisões · ${summary.reviewCorrect * 100L / summary.reviewCount}% (${summary.reviewCount} respostas)",
                                style = MaterialTheme.typography.bodySmall)
                        }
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

private fun notebookKey(field: String, id: Int, legacyIds: Map<Int, List<Int>>): String =
    if (id in legacyIds) "merged_${field}_$id" else "${field}_$id"

private fun SharedPreferences.isFavorite(id: Int, legacyIds: Map<Int, List<Int>>): Boolean {
    val key = notebookKey("favorite", id, legacyIds)
    if (contains(key)) return getBoolean(key, false)
    return (listOf(id) + legacyIds[id].orEmpty()).any { getBoolean("favorite_$it", false) }
}

private fun SharedPreferences.readNotebookText(
    field: String,
    id: Int,
    legacyIds: Map<Int, List<Int>>,
): List<String> {
    val key = notebookKey(field, id, legacyIds)
    if (contains(key)) return listOf(getString(key, "").orEmpty())
    return (listOf(id) + legacyIds[id].orEmpty()).mapNotNull { previousId ->
        getString("${field}_$previousId", null)?.takeIf { it.isNotBlank() }
    }.distinct()
}
