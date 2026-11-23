package com.inssaprova.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.inssaprova.app.data.QuestionSource
import com.inssaprova.app.ui.StudyViewModel
import com.inssaprova.app.ui.reviewSchedule
import java.text.Collator
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.delay

private val teal = Color(0xFF006D77)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { StudyApp() }
    }
}

@Composable
fun StudyApp(vm: StudyViewModel = viewModel()) {
    val context = LocalContext.current
    val preferences = remember(context) { context.appSettingsPreferences() }
    var themeMode by remember { mutableStateOf(ThemeMode.fromStored(preferences.getString("theme_mode", null))) }
    val darkTheme = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val questions by vm.questions.collectAsState()
    val attempts by vm.attempts.collectAsState()
    val session by vm.session.collectAsState()
    val status by vm.status.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var browsingDiscipline by rememberSaveable { mutableStateOf<Discipline?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var reviewingErrors by rememberSaveable { mutableStateOf(false) }
    var confirmRandomReplacement by rememberSaveable { mutableStateOf<String?>(null) }
    var setup by remember { mutableStateOf<SessionSource?>(null) }

    val bank = remember(questions) { questions.associateBy { it.id } }
    val schedule = remember(attempts) { reviewSchedule(attempts) }
    val byDiscipline = remember(questions) { questions.groupBy { disciplineFor(it.subject) } }
    val currentDiscipline = browsingDiscipline
    val disciplineQuestions = currentDiscipline?.let { byDiscipline[it] }.orEmpty()
    val advancedTopics = remember(disciplineQuestions) {
        disciplineQuestions.filter { it.advancedNotebookTopic != null }
            .groupBy { it.advancedNotebookTopic.orEmpty() }
            .toSortedMap(Collator.getInstance(Locale.forLanguageTag("pt-BR")))
    }
    val previousPrevidenciarioTopics = remember(currentDiscipline, disciplineQuestions) {
        if (currentDiscipline == Discipline.PREVIDENCIARIO) {
            disciplineQuestions.filter { it.advancedNotebookTopic == null }
                .groupBy { previdenciarioTopic(it.subject) ?: generalTopic }
        } else emptyMap()
    }
    val authorQuestions = remember(questions) {
        questions.filter { it.source.startsWith("Banco autoral INSS Aprova · Nível difícil · ") }
    }
    val recentCebraspeQuestions = remember(questions) {
        questions.filter { it.sourceType == QuestionSource.CEBRASPE && it.source.contains("INSS · Curso de Formação,") }
    }
    val examQuestions = remember(questions) {
        questions.filter { it.options == listOf("Certo", "Errado") }
    }

    val activeSession = session
    val deadline = activeSession?.deadlineMillis?.takeUnless { activeSession.finished }
    var now by remember(deadline) { mutableLongStateOf(System.currentTimeMillis()) }
    val remaining = deadline?.let { (it - now).coerceAtLeast(0) }
    LaunchedEffect(activeSession?.runId, deadline) {
        if (activeSession != null && deadline != null) {
            while (true) {
                now = System.currentTimeMillis()
                if (now >= deadline) {
                    vm.expire(activeSession)
                    break
                }
                delay(minOf(500, deadline - now))
            }
        }
    }
    BackHandler(tab == 0 && (setup != null || browsingDiscipline != null || reviewingErrors || searching)) {
        when {
            setup != null -> setup = null
            reviewingErrors -> reviewingErrors = false
            searching -> searching = false
            else -> browsingDiscipline = null
        }
    }

    val colors = if (darkTheme) darkColorScheme(primary = Color(0xFF80DDD9)) else lightColorScheme(primary = teal)
    MaterialTheme(colorScheme = colors) {
        Scaffold(
            topBar = {
                Surface(color = if (darkTheme) MaterialTheme.colorScheme.surfaceContainer else teal) {
                    Text("INSS Aprova · Estudos independentes", color = Color.White,
                        modifier = Modifier.fillMaxWidth().padding(18.dp))
                }
            },
            bottomBar = {
                NavigationBar {
                    listOf("Início" to "⌂", "Questões" to "?", "Resultados" to "%", "Configurações" to "⚙")
                        .forEachIndexed { i, (name, symbol) ->
                            NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Text(symbol) },
                                label = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                        }
                }
            },
        ) { pad ->
            val scroll = key(tab, browsingDiscipline, reviewingErrors, searching, setup?.title, activeSession?.runId, activeSession?.position) {
                rememberScrollState()
            }
            Column(Modifier.fillMaxSize().padding(pad).verticalScroll(scroll).padding(16.dp)) {
                status?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                when (tab) {
                    0 -> {
                        val source = setup
                        when {
                            source != null -> SessionSetup(source, activeSession?.finished == false, { setup = null }) {
                                    pool, size, minutes, correct, wrong, replace ->
                                vm.start(source.title, pool, size, minutes, correct, wrong, replace, source.ordered)
                                setup = null
                                tab = 1
                            }
                            searching -> QuestionSearch(questions, { searching = false }) {
                                setup = SessionSource("Busca de questões", listOf(it))
                            }
                            reviewingErrors -> ErrorNotebook(questions, attempts, { reviewingErrors = false }) { setup = it }
                            currentDiscipline != null -> {
                                TextButton(onClick = { browsingDiscipline = null }) { Text("Voltar às matérias") }
                                Text(currentDiscipline.label, style = MaterialTheme.typography.headlineSmall)
                                Button(onClick = { setup = SessionSource(currentDiscipline.label, disciplineQuestions) }) {
                                    Text("Praticar toda a matéria")
                                }
                                Text("Subitens", style = MaterialTheme.typography.titleMedium)
                                advancedTopics.forEach { (title, pool) ->
                                    val previous = previousPrevidenciarioTopics[title].orEmpty()
                                    TextButton(onClick = {
                                        setup = SessionSource(title, pool, previousQuestions = previous)
                                    }) {
                                        val label = if (previous.isEmpty()) title
                                            else "$title · ${pool.size + previous.size} questões"
                                        Text(label)
                                    }
                                }
                                previousPrevidenciarioTopics[generalTopic]?.let { pool ->
                                    TextButton(onClick = { setup = SessionSource(generalTopic, pool) }) {
                                        Text("$generalTopic · ${pool.size}")
                                    }
                                }
                            }
                            else -> {
                                Text(stringResource(R.string.app_description), style = MaterialTheme.typography.headlineSmall)
                                if (questions.isNotEmpty()) {
                                    val total = NumberFormat.getIntegerInstance(Locale.forLanguageTag("pt-BR"))
                                        .format(questions.size)
                                    Text("$total questões offline", style = MaterialTheme.typography.titleMedium)
                                }
                                Text("Aplicativo independente. Sem vínculo com o INSS ou com o Governo Federal.")
                                Spacer(Modifier.height(12.dp))
                                if (activeSession != null) {
                                    Button(onClick = { tab = 1 }) {
                                        Text(if (activeSession.finished) "Ver última sessão" else "Retomar sessão")
                                    }
                                }
                                Button(enabled = questions.isNotEmpty(), onClick = {
                                    when {
                                        activeSession?.finished != false -> {
                                            vm.startRandomQuestion(questions, activeSession)
                                            tab = 1
                                        }
                                        activeSession.isRandomQuestion -> tab = 1
                                        else -> confirmRandomReplacement = activeSession.runId
                                    }
                                }) { Text("Questão aleatória") }
                                if (confirmRandomReplacement != null && activeSession?.runId == confirmRandomReplacement) {
                                    AlertDialog(
                                        onDismissRequest = { confirmRandomReplacement = null },
                                        title = { Text("Substituir sessão em andamento?") },
                                        text = { Text("O progresso da sessão atual será descartado. As tentativas já registradas ficam no histórico.") },
                                        confirmButton = {
                                            TextButton(onClick = {
                                                confirmRandomReplacement = null
                                                vm.startRandomQuestion(questions, activeSession, replace = true)
                                                tab = 1
                                            }) { Text("Sortear questão") }
                                        },
                                        dismissButton = {
                                            TextButton(onClick = { confirmRandomReplacement = null }) { Text("Cancelar") }
                                        },
                                    )
                                }
                                OutlinedButton(enabled = examQuestions.isNotEmpty(), onClick = {
                                    setup = SessionSource("Simulado Certo ou Errado", examQuestions, exam = true)
                                }) { Text("Novo simulado") }
                                val reviewNow = System.currentTimeMillis()
                                val due = schedule.count { (id, time) -> time <= reviewNow && id in bank }
                                OutlinedButton(enabled = due > 0, onClick = {
                                    val now = System.currentTimeMillis()
                                    val pool = schedule.entries.asSequence()
                                        .filter { it.value <= now }
                                        .sortedBy { it.value }
                                        .mapNotNull { bank[it.key] }
                                        .toList()
                                    setup = SessionSource("Revisão espaçada", pool, ordered = true)
                                }) { Text("Revisar hoje · $due") }
                                OutlinedButton(enabled = questions.isNotEmpty(), onClick = { searching = true }) {
                                    Text("Buscar questões")
                                }
                                OutlinedButton(onClick = { reviewingErrors = true }) { Text("Caderno de erros") }
                                if (recentCebraspeQuestions.isNotEmpty()) {
                                    OutlinedButton(onClick = {
                                        setup = SessionSource("Cebraspe · 2025 e 2026", recentCebraspeQuestions)
                                    }) { Text("Questões Cebraspe · 2025 e 2026") }
                                }
                                Spacer(Modifier.height(12.dp))
                                Text("Matérias", style = MaterialTheme.typography.titleMedium)
                                Discipline.entries.forEach { item ->
                                    val pool = byDiscipline[item].orEmpty()
                                    TextButton(enabled = pool.isNotEmpty(), onClick = {
                                        browsingDiscipline = item
                                    }) { Text("${item.label} · ${pool.size}") }
                                }
                                Button(enabled = questions.isNotEmpty(), onClick = {
                                    setup = SessionSource("Todas as matérias", questions)
                                }) { Text("Praticar todas as questões") }
                                if (authorQuestions.isNotEmpty()) {
                                    OutlinedButton(onClick = { setup = SessionSource("Questões autorais", authorQuestions) }) {
                                        Text("Questões autorais · ${authorQuestions.size}")
                                    }
                                }
                            }
                        }
                    }
                    1 -> if (activeSession == null) {
                        Text("Escolha uma matéria para iniciar uma sessão.")
                        TextButton(onClick = { tab = 0 }) { Text("Ir para o início") }
                    } else {
                        SessionContent(
                            activeSession, bank, remaining, vm, scroll,
                            onNextRandom = { vm.startRandomQuestion(questions, activeSession) },
                        ) {
                            browsingDiscipline = null
                            reviewingErrors = false
                            searching = false
                            tab = 0
                        }
                    }
                    2 -> Performance(questions, attempts)
                    3 -> AppSettings(themeMode) { next ->
                        themeMode = next
                        preferences.edit().putString("theme_mode", next.name).apply()
                    }
                }
            }
        }
    }
}
