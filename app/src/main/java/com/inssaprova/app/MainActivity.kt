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
import com.inssaprova.app.ui.StudyViewModel
import java.text.Collator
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
    var browsingTopics by rememberSaveable { mutableStateOf(false) }
    var reviewingErrors by rememberSaveable { mutableStateOf(false) }
    var setup by remember { mutableStateOf<SessionSource?>(null) }

    val bank = remember(questions) { questions.associateBy { it.id } }
    val byDiscipline = remember(questions) { questions.groupBy { disciplineFor(it.subject) } }
    val previdenciario = byDiscipline[Discipline.PREVIDENCIARIO].orEmpty()
    val topics = remember(previdenciario) {
        previdenciario.groupBy { previdenciarioTopic(it.subject) ?: generalTopic }
            .toSortedMap(Collator.getInstance(Locale.forLanguageTag("pt-BR")))
    }
    val authorQuestions = remember(questions) {
        questions.filter { it.source.startsWith("Banco autoral INSS Aprova · Nível difícil · ") }
    }
    val examQuestions = remember(questions) {
        questions.filter { it.optionsJson == """["Certo","Errado"]""" }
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
    BackHandler(tab == 0 && (setup != null || browsingTopics || reviewingErrors)) {
        when {
            setup != null -> setup = null
            reviewingErrors -> reviewingErrors = false
            else -> browsingTopics = false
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
            val scroll = key(tab, browsingTopics, reviewingErrors, setup?.title, activeSession?.runId, activeSession?.position) {
                rememberScrollState()
            }
            Column(Modifier.fillMaxSize().padding(pad).verticalScroll(scroll).padding(16.dp)) {
                status?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                when (tab) {
                    0 -> {
                        val source = setup
                        when {
                            source != null -> SessionSetup(source, activeSession?.finished == false, { setup = null }) {
                                    size, minutes, correct, wrong, replace ->
                                vm.start(source.title, source.pool, size, minutes, correct, wrong, replace)
                                setup = null
                                tab = 1
                            }
                            reviewingErrors -> ErrorNotebook(questions, attempts, { reviewingErrors = false }) { setup = it }
                            browsingTopics -> {
                                TextButton(onClick = { browsingTopics = false }) { Text("Voltar às matérias") }
                                Text("Previdenciário", style = MaterialTheme.typography.headlineSmall)
                                Button(onClick = { setup = SessionSource("Previdenciário", previdenciario) }) {
                                    Text("Praticar todo o Previdenciário")
                                }
                                Text("Temas", style = MaterialTheme.typography.titleMedium)
                                topics.forEach { (title, pool) ->
                                    TextButton(onClick = { setup = SessionSource(title, pool) }) { Text("$title · ${pool.size}") }
                                }
                            }
                            else -> {
                                Text(stringResource(R.string.app_description), style = MaterialTheme.typography.headlineSmall)
                                Text("Aplicativo independente. Sem vínculo com o INSS ou com o Governo Federal.")
                                Spacer(Modifier.height(12.dp))
                                if (activeSession != null) {
                                    Button(onClick = { tab = 1 }) {
                                        Text(if (activeSession.finished) "Ver última sessão" else "Retomar sessão")
                                    }
                                }
                                OutlinedButton(enabled = examQuestions.isNotEmpty(), onClick = {
                                    setup = SessionSource("Simulado Certo ou Errado", examQuestions, exam = true)
                                }) { Text("Novo simulado") }
                                OutlinedButton(onClick = { reviewingErrors = true }) { Text("Caderno de erros") }
                                Spacer(Modifier.height(12.dp))
                                Text("Matérias", style = MaterialTheme.typography.titleMedium)
                                Discipline.entries.forEach { item ->
                                    val pool = byDiscipline[item].orEmpty()
                                    TextButton(enabled = pool.isNotEmpty(), onClick = {
                                        if (item == Discipline.PREVIDENCIARIO) browsingTopics = true
                                        else setup = SessionSource(item.label, pool)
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
                        SessionContent(activeSession, bank, remaining, vm, scroll) {
                            browsingTopics = false
                            reviewingErrors = false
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
