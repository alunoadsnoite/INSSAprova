package com.inssaprova.app

import android.os.Bundle
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.snap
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.inssaprova.app.ui.StudyViewModel
import com.inssaprova.app.legislation.LegislationLibrary
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

private val teal = Color(0xFF006D77)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { StudyApp() }
    }
}

@Composable
fun StudyApp(vm: StudyViewModel = viewModel()) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val fontPrefs = remember(context) { context.getSharedPreferences("study_fonts", 0) }
    var appFont by remember { mutableIntStateOf(fontPrefs.getInt("app", 100).coerceIn(85, 150)) }
    var questionFont by remember { mutableIntStateOf(fontPrefs.getInt("question", 100).coerceIn(85, 180)) }
    val systemDensity = androidx.compose.ui.platform.LocalDensity.current
    val effectsPrefs = remember(context) { context.getSharedPreferences("study_effects", android.content.Context.MODE_PRIVATE) }
    var effectsMode by remember { mutableStateOf(effectsPrefs.getString("mode", null)?.takeIf { it in listOf("focus", "balanced", "full") } ?: if (effectsPrefs.getBoolean("animations", true)) "balanced" else "focus") }
    val effectsEnabled = effectsMode != "focus"
    val missionPrefs = remember(context) { context.getSharedPreferences("study_missions", android.content.Context.MODE_PRIVATE) }
    var dailyGoal by remember { mutableIntStateOf(missionPrefs.getInt("daily_goal", 10).coerceAtLeast(1)) }
    val themeMode by vm.themeMode.collectAsStateWithLifecycle()
    val darkTheme = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    val questions = catalog.questions
    val schedule by vm.schedule.collectAsStateWithLifecycle()
    val attempts by vm.attempts.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var browsingDiscipline by rememberSaveable { mutableStateOf<Discipline?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var reviewingErrors by rememberSaveable { mutableStateOf(false) }
    var confirmRandomReplacement by rememberSaveable { mutableStateOf<String?>(null) }
    var setup by remember { mutableStateOf<SessionSource?>(null) }

    val bank = catalog.byId
    val byDiscipline = catalog.byDiscipline
    val currentDiscipline = browsingDiscipline
    val disciplineQuestions = byDiscipline[currentDiscipline].orEmpty()
    val advancedTopics = catalog.advancedTopics[currentDiscipline].orEmpty()
    val previousPrevidenciarioTopics = catalog.previousPrevidenciarioTopics
    val authorQuestions = catalog.authorQuestions
    val recentCebraspeQuestions = catalog.recentCebraspeQuestions
    val examQuestions = catalog.examQuestions

    val snackbarHost = remember { SnackbarHostState() }
    val totalExperience = remember(attempts, bank) { studyExperience(attempts, bank) }
    val competitivePrefs = remember(context) { context.getSharedPreferences("study_competitive", 0) }
    var competitiveStart by remember { mutableLongStateOf(competitivePrefs.getLong("start", 0L)) }
    val sessionPrefs = remember(context) { context.getSharedPreferences("study_session_xp", android.content.Context.MODE_PRIVATE) }
    val sessionRun = session?.runId
    var sessionBaseline by remember(sessionRun) { mutableStateOf<Int?>(sessionRun?.let { if (sessionPrefs.getString("run", null) == it) sessionPrefs.getInt("baseline", 0) else null }) }
    LaunchedEffect(sessionRun, attempts, session?.choices) {
        val current = session ?: return@LaunchedEffect
        if (sessionBaseline == null && !current.finished && current.answers().all { it == null }) {
            sessionBaseline = totalExperience
            sessionPrefs.edit().putString("run", current.runId).putInt("baseline", totalExperience).apply()
        }
    }

    var previousExperience by remember { mutableStateOf<Int?>(null) }
    var rewardMessage by remember { mutableStateOf<String?>(null) }
    var rewardVersion by remember { mutableIntStateOf(0) }
    var showEffectsPreview by remember { mutableStateOf(false) }
    LaunchedEffect(totalExperience) {
        val previous = previousExperience
        previousExperience = totalExperience
        if (previous != null && totalExperience > previous && session != null && session!!.answers().any { it != null }) {
            val gain = totalExperience - previous
            val level = 1 + totalExperience / 500
            rewardMessage = if (level > 1 + previous / 500)
                "+$gain XP · Novo nível $level · ${studyRank(totalExperience)}"
            else "+$gain XP"
            rewardVersion++
        }
    }
    LaunchedEffect(rewardVersion) {
        if (rewardMessage != null) {
            delay(2200)
            rewardMessage = null
        }
    }

    var expiredRunId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(session?.runId, session?.finished, expiredRunId) {
        if (expiredRunId != null && session?.runId == expiredRunId && session?.finished == true) {
            snackbarHost.showSnackbar("Tempo esgotado. Simulado entregue.")
            expiredRunId = null
        }
    }
    val activeSession = session

    val questionAnswered = activeSession?.let {
        it.answers().getOrNull(it.position) != null
    } ?: false

    var questionElapsed by rememberSaveable(
        activeSession?.runId, activeSession?.position
    ) { mutableLongStateOf(0L) }

    LaunchedEffect(
        activeSession?.runId,
        activeSession?.position,
        questionAnswered,
        activeSession?.finished,
        tab
    ) {
        if (tab == 1 && activeSession != null &&
            !activeSession.finished &&
            !activeSession.isExam && !questionAnswered
        ) {
            var previous = android.os.SystemClock.elapsedRealtime()
            while (true) {
                delay(250)
                val current = android.os.SystemClock.elapsedRealtime()
                questionElapsed += current - previous
                previous = current
            }
        }
    }

    val deadline = activeSession?.deadlineMillis?.takeUnless { activeSession.finished }
    var now by remember(deadline) { mutableLongStateOf(System.currentTimeMillis()) }
    val remaining = deadline?.let { (it - now).coerceAtLeast(0) }
    LaunchedEffect(activeSession?.runId, deadline) {
        if (activeSession != null && deadline != null) {
            while (true) {
                now = System.currentTimeMillis()
                if (now >= deadline) {
                    expiredRunId = activeSession.runId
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

    BackHandler(tab == 8) { tab = 0 }

    BackHandler(tab == 3 || tab == 4 || tab == 7) {
        tab = 6
    }

    val colors = if (darkTheme) darkColorScheme(primary = Color(0xFF80DDD9)) else lightColorScheme(primary = teal)
    CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(systemDensity.density, systemDensity.fontScale * appFont / 100f)) {
    MaterialTheme(colorScheme = colors) {
        if (showEffectsPreview) {
            AlertDialog(
                onDismissRequest = { showEffectsPreview = false },
                title = { Text("Prévia dos efeitos visuais") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Demonstração: não altera seu XP nem seu histórico.")
                        if (effectsMode == "full") CelebrationConfetti()
                        var started by remember { mutableStateOf(false) }
                        LaunchedEffect(Unit) { started = true }
                        val animated by animateFloatAsState(if (started) 1f else 0f, animationSpec = if (effectsEnabled) tween(900) else snap(), label = "Preview level")
                        Text(if (effectsMode == "full") "★ Novo nível · Conquista desbloqueada" else "Novo nível · +10 XP (exemplo)")
                        LinearProgressIndicator(progress = { animated }, modifier = Modifier.fillMaxWidth())
                    }
                },
                confirmButton = { TextButton(onClick = { showEffectsPreview = false }) { Text("Fechar") } }
            )
        }
        Scaffold(
            snackbarHost = {
                Column {
                    rewardMessage?.takeIf { effectsMode != "focus" && (activeSession?.isExam != true || activeSession.finished) }?.let { message ->
                        val alpha = remember(rewardVersion) { androidx.compose.animation.core.Animatable(if (effectsEnabled) 0f else 1f) }
                        LaunchedEffect(rewardVersion, effectsEnabled) {
                            if (effectsEnabled) alpha.animateTo(1f, tween(350)) else alpha.snapTo(1f)
                        }
                        Card(Modifier.fillMaxWidth().padding(12.dp).graphicsLayer { this.alpha = alpha.value }) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (effectsMode == "full" && message.contains("Novo nível")) {
                                    val scale by animateFloatAsState(targetValue = alpha.value, animationSpec = tween(350), label = "Level celebration")
                                    CelebrationConfetti()
                                    Text("Nova etapa conquistada!", modifier = Modifier.graphicsLayer { scaleX = 0.9f + scale * 0.1f; scaleY = 0.9f + scale * 0.1f }, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                                    LinearProgressIndicator(progress = { scale }, modifier = Modifier.fillMaxWidth())
                                }
                                Text(message, style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                    SnackbarHost(snackbarHost)
                }
            },
            topBar = {
                Surface(color = if (darkTheme) MaterialTheme.colorScheme.surfaceContainer else teal) {
                    Column(Modifier.fillMaxWidth().statusBarsPadding()) {
                        Text(
                            "INSS Aprova · Estudos independentes",
                            color = Color.White,
                            modifier = Modifier.padding(12.dp)
                        )
                        if (tab == 1 && activeSession != null &&
                            !activeSession.finished
                        ) {
                            val millis = if (activeSession.isExam)
                                remaining ?: 0L
                            else questionElapsed

                            val seconds = if (activeSession.isExam)
                                (millis + 999L) / 1000L
                            else millis / 1000L

                            val urgent = activeSession.isExam && seconds <= 300

                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                color = if (urgent)
                                    MaterialTheme.colorScheme.errorContainer
                                else MaterialTheme.colorScheme.primaryContainer,
                                contentColor = if (urgent)
                                    MaterialTheme.colorScheme.onErrorContainer
                                else MaterialTheme.colorScheme.onPrimaryContainer
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                                ) {
                                    Text(
                                        if (activeSession.isExam) "Tempo restante"
                                        else if (questionAnswered) "Tempo da resposta"
                                        else "Tempo da questão"
                                    )
                                    Text(
                                        String.format(
                                            Locale.ROOT,
                                            "%02d:%02d:%02d",
                                            seconds / 3600,
                                            seconds / 60 % 60,
                                            seconds % 60
                                        ),
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            },
            bottomBar = {
                NavigationBar {
                    listOf(
        Triple(0, "Início", "home"),
        Triple(1, "Questões", "book"),
        Triple(6, "Estudo", "network"),
        Triple(2, "Resultados", "chart"),
        Triple(5, "Config.", "settings")
    )
                        .forEach { (i, name, symbol) ->
                            NavigationBarItem(
        selected = tab == i || (i == 6 && tab in listOf(3, 4, 7)) || (i == 0 && tab == 8),
        onClick = { tab = i }, icon = { StudyLineIcon(symbol, if (tab == i) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant) },
                                label = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                        }
                }
            },
        ) { pad ->
            val scroll = key(tab, browsingDiscipline, reviewingErrors, searching, setup?.title, activeSession?.runId, activeSession?.position) {
                rememberScrollState()
            }
            Column(Modifier.fillMaxSize().padding(pad).then(if (tab == 4) Modifier else Modifier.verticalScroll(scroll)).padding(16.dp)) {
                status?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                when (tab) {
                    0 -> {
                        val source = setup
                        when {
                            source != null -> {
                                EncouragementCard("before")
                                SessionSetup(source, activeSession?.finished == false, { setup = null }) {
                                    pool, size, minutes, correct, wrong, replace ->
                                val cebraspe = source.title.startsWith("Modo Cebraspe")
                                vm.start(source.title, pool, size, minutes, if (cebraspe) 1 else correct, if (cebraspe) -1 else wrong, replace, source.ordered, source.fullExam)
                                setup = null
                                tab = 1
                            }
                            }
                            searching -> QuestionSearch(questions, { searching = false }) {
                                setup = SessionSource("Busca de questões", listOf(it))
                            }
                            reviewingErrors -> ErrorNotebook(questions, attempts, schedule, { reviewingErrors = false }) { setup = it }
                            currentDiscipline != null -> {
                                TextButton(onClick = { browsingDiscipline = null }) { Text("Voltar às matérias") }
                                Text(currentDiscipline.label, style = MaterialTheme.typography.headlineSmall)
                                Button(onClick = { setup = SessionSource(currentDiscipline.label, disciplineQuestions) }) {
                                    Text("Praticar toda a matéria")
                                }
                                if (currentDiscipline.label.lowercase(Locale.ROOT).contains("portugu")) {
                                    GroupedStudyTopics(disciplineQuestions) { title, pool -> setup = SessionSource(title, pool) }
                                } else if (currentDiscipline.label.lowercase(Locale.ROOT).contains("administrativo")) {
                                    GroupedStudyTopics(disciplineQuestions, administrativeTopicGroups, "Administrativo") { title, pool -> setup = SessionSource(title, pool) }
                                } else if (currentDiscipline.label.lowercase(Locale.ROOT).contains("constitucional")) {
                                    GroupedStudyTopics(disciplineQuestions, constitutionalTopicGroups, "Constitucional") { title, pool -> setup = SessionSource(title, pool) }
                                } else if (currentDiscipline.label.lowercase(Locale.ROOT).let { it.contains("informática") || it.contains("informatica") }) {
                                    GroupedStudyTopics(disciplineQuestions, computingTopicGroups, "Informática") { title, pool -> setup = SessionSource(title, pool) }
                                } else if (currentDiscipline.label.lowercase(Locale.ROOT).let { it.contains("raciocínio") || it.contains("raciocinio") || it == "rlm" }) {
                                    GroupedStudyTopics(disciplineQuestions, logicTopicGroups, "RLM") { title, pool -> setup = SessionSource(title, pool) }
                                } else if (currentDiscipline.label.lowercase(Locale.ROOT).let { it.contains("ética") || it.contains("etica") }) {
                                    GroupedStudyTopics(disciplineQuestions, ethicsTopicGroups, "Ética") { title, pool -> setup = SessionSource(title, pool) }
                                } else if (currentDiscipline.label.lowercase(Locale.ROOT).contains("previdenci")) {
                                    GroupedStudyTopics(disciplineQuestions, previdenciarioTopicGroups, "Previdenciário") { title, pool ->
                                        val previousIds = previousPrevidenciarioTopics.values.flatten().map { it.id }.toSet()
                                        setup = SessionSource(title, pool.filterNot { it.id in previousIds }, previousQuestions = pool.filter { it.id in previousIds })
                                    }
                                } else {
                                Text("Subitens", style = MaterialTheme.typography.titleMedium)
                                advancedTopics.forEach { (title, pool) ->
                                    val previous = previousPrevidenciarioTopics[title].orEmpty()
                                    TextButton(onClick = {
                                        setup = SessionSource(title, pool, previousQuestions = previous)
                                    }) {
                                        val label = "$title · ${pool.size + previous.size} questões"
                                        Text(label)
                                    }
                                }
                                previousPrevidenciarioTopics[generalTopic]?.let { pool ->
                                    TextButton(onClick = { setup = SessionSource(generalTopic, pool) }) {
                                        Text("$generalTopic · ${pool.size}")
                                    }
                                }
                                }
                            }
                            else -> {
                                HomeGreeting()
                                EncouragementCard("home")
                                Spacer(Modifier.height(8.dp))
                                HomeExperienceCard(totalExperience)
                                Spacer(Modifier.height(12.dp))
                                HomeDailyOverview(attempts, dailyGoal) { tab = 7 }
                                DailyGoalEncouragement(attempts, dailyGoal)
                                Spacer(Modifier.height(8.dp))
                                if (activeSession != null) {
                                    Button(
                                        onClick = { tab = 1 },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(if (activeSession.finished)
                                            "Ver última sessão"
                                        else "Continuar estudando")
                                    }
                                    Spacer(Modifier.height(8.dp))
                                }
                                DailyDiscipline(byDiscipline, attempts) {
                                    browsingDiscipline = it
                                }
                                Spacer(Modifier.height(8.dp))
                                if (questions.isNotEmpty()) {
                                    val total = NumberFormat.getIntegerInstance(Locale.forLanguageTag("pt-BR"))
                                        .format(questions.size)
                                    Text("$total questões offline", style = MaterialTheme.typography.titleMedium)
                                }
                                Text("Aplicativo independente. Sem vínculo com o INSS ou com o Governo Federal.")
                                Spacer(Modifier.height(12.dp))
                                if (questions.isNotEmpty()) {
                                    val dayQuestion = questions[Math.floorMod(java.time.LocalDate.now().toEpochDay(), questions.size.toLong()).toInt()]
                                    Card(Modifier.fillMaxWidth()) {
                                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text("Questão do dia", style = MaterialTheme.typography.titleMedium)
                                            Text(if (attempts.any { it.questionId == dayQuestion.id && java.time.Instant.ofEpochMilli(it.createdAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate() == java.time.LocalDate.now() }) "Respondida hoje" else "Uma nova oportunidade de praticar.")
                                            Button(onClick = { setup = SessionSource("Questão do dia", listOf(dayQuestion)) }, modifier = Modifier.fillMaxWidth()) { Text("Responder") }
                                        }
                                    }
                                    Spacer(Modifier.height(12.dp))
                                }
                                if (competitiveStart > 0L) {
                                    CompetitivePanel(attempts, competitiveStart,
                                        onPractice = { setup = SessionSource("Desafio competitivo", questions) },
                                        onReview = { tab = 3 })
                                    Spacer(Modifier.height(12.dp))
                                }
                                StudyMissionPanel(attempts, bank, dailyGoal, onPractice = { setup = SessionSource("Missão diária", questions) }, onReview = { tab = 3 })

                                Spacer(Modifier.height(8.dp))

                                OutlinedButton(
                                    onClick = { tab = 8 },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Meu plano de estudo")
                                }

                                Spacer(Modifier.height(12.dp))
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
                                val reviewNow = System.currentTimeMillis()
                                val due = schedule.count { (id, time) -> time <= reviewNow && id in bank }
                                Discipline.entries.firstOrNull { it.label.lowercase(Locale.ROOT).contains("previdenci") }?.let { mainDiscipline ->
                                    Card(onClick = { browsingDiscipline = mainDiscipline }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text("Disciplina principal", style = MaterialTheme.typography.labelLarge)
                                            Text(mainDiscipline.label, style = MaterialTheme.typography.titleLarge)
                                            Text("${byDiscipline[mainDiscipline].orEmpty().size} questões · Estude por assunto")
                                            Text("Acessar conhecimentos específicos ›")
                                        }
                                    }
                                }
                                Text("Acesso rápido", style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    HomeShortcut(
                                        "Simulados", "clipboard",
                                        Modifier.weight(1f),
                                        enabled = examQuestions.isNotEmpty()
                                    ) {
                                        setup = SessionSource(
                                            "Modo Cebraspe · Certo ou Errado",
                                            examQuestions, exam = true
                                        )
                                    }
                                    HomeShortcut(
                                        "Legislação", "scale",
                                        Modifier.weight(1f)
                                    ) { tab = 4 }
                                }
                                Spacer(Modifier.height(8.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        HomeShortcut(label = "Praticar questões", symbol = "book", modifier = Modifier.weight(1f), enabled = questions.isNotEmpty(), onClick = { setup = SessionSource("Todas as matérias", questions) })
                                        HomeShortcut(label = "Meu plano de estudo", symbol = "calendar", modifier = Modifier.weight(1f), onClick = { tab = 8 })
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        HomeShortcut(label = "Revisar hoje · $due", symbol = "refresh", modifier = Modifier.weight(1f), enabled = due > 0, onClick = {
                                            val now = System.currentTimeMillis()
                                            val pool = schedule.entries.filter { it.value <= now }.sortedBy { it.value }.mapNotNull { bank[it.key] }
                                            setup = SessionSource("Revisão espaçada", pool, ordered = true)
                                        })
                                        HomeShortcut(label = "Caderno de erros", symbol = "error", modifier = Modifier.weight(1f), onClick = { tab = 3 })
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                HomeShortcut(label = "Questão aleatória", symbol = "shuffle", modifier = Modifier.weight(1f), enabled = questions.isNotEmpty(), onClick = {
                                    when {
                                        activeSession?.finished != false -> {
                                            vm.startRandomQuestion(questions, activeSession)
                                            tab = 1
                                        }
                                        activeSession.isRandomQuestion -> tab = 1
                                        else -> confirmRandomReplacement = activeSession.runId
                                    }
                                })

                                        HomeShortcut(label = "Buscar questões", symbol = "search", modifier = Modifier.weight(1f), enabled = questions.isNotEmpty(), onClick = { searching = true })
                                    }
                                }
                                val basicCount = catalog.basicExamCount
                                OutlinedButton(
                                    enabled = basicCount >= com.inssaprova.app.data.BASIC_ITEMS &&
                                        examQuestions.size - basicCount >= com.inssaprova.app.data.SPECIFIC_ITEMS,
                                    onClick = {
                                        setup = SessionSource("Simulado completo · Técnico do Seguro Social",
                                            examQuestions, exam = true, fullExam = true)
                                    },
                                ) { Text("Simulado completo · 120 itens") }
                                if (catalog.updatedQuestions.isNotEmpty()) {
                                    OutlinedButton(onClick = {
                                        setup = SessionSource("Atualizações previdenciárias", catalog.updatedQuestions)
                                    }) { Text("Atualizações previdenciárias · ${catalog.updatedQuestions.size}") }
                                }
                                if (recentCebraspeQuestions.isNotEmpty()) {
                                    OutlinedButton(onClick = {
                                        setup = SessionSource("Cebraspe · Curso de formação 2025–2026", recentCebraspeQuestions)
                                    }) { Text("Cebraspe · Curso de formação 2025–2026") }
                                }
                                Spacer(Modifier.height(12.dp))
                                Text("Matérias", style = MaterialTheme.typography.titleMedium)
                                Discipline.entries.forEach { item ->
                                    val pool = byDiscipline[item].orEmpty()
                                    Card(onClick = { browsingDiscipline = item }, enabled = pool.isNotEmpty(), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            StudyLineIcon(when {
                                                item.label.contains("Previd", true) || item.label.contains("Direito", true) -> "scale"
                                                item.label.contains("Inform", true) -> "computer"
                                                item.label.contains("Lógico", true) -> "chart"
                                                else -> "book"
                                            }, MaterialTheme.colorScheme.primary)
                                            Column(Modifier.weight(1f)) {
                                                Text(item.label, style = MaterialTheme.typography.titleSmall)
                                                Text("${pool.size} questões", style = MaterialTheme.typography.bodySmall)
                                            }
                                            StudyLineIcon("chevron", MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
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
                        if (activeSession.finished) {
                            EncouragementCard("after")
                            DailyGoalEncouragement(attempts, dailyGoal)
                        }
                        if (activeSession.finished && sessionBaseline != null) {
                            Text("XP conquistado nesta sessão: +${(totalExperience - sessionBaseline!!).coerceAtLeast(0)} XP", style = MaterialTheme.typography.titleMedium)
                        }
                        CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(systemDensity.density, systemDensity.fontScale * questionFont / 100f)) {
                        SessionContent(
                            activeSession, bank, remaining, vm, scroll,
                            questionElapsed = questionElapsed,
                            onNextRandom = { vm.startRandomQuestion(questions, activeSession) },
                        ) {
                            browsingDiscipline = null
                            reviewingErrors = false
                            searching = false
                            tab = 0
                        }
                        }
                    }
                    2 -> {
                        ExperiencePanel(attempts, bank, effectsEnabled)
                        AchievementPanel(attempts, effectsMode == "full")
                        Spacer(Modifier.height(16.dp))
                        StudyTimePanel(attempts, bank)
                        Spacer(Modifier.height(16.dp))
                        ProductivityCalendar(attempts)
                        Spacer(Modifier.height(16.dp))
                        AdaptiveDiagnosis(byDiscipline, attempts) { source ->
                            setup = source
                            tab = 0
                        }
                        Spacer(Modifier.height(16.dp))
                        Performance(questions, attempts, schedule) {
                            setup = it
                            tab = 0
                        }
                    }
                    3 -> ErrorNotebook(
                        questions, attempts, schedule, { tab = 6 }
                    ) {
                        setup = it
                        tab = 0
                    }
                    8 -> {
                        TextButton(onClick = { tab = 0 }) {
                            Text("Voltar ao início")
                        }
                        AdaptiveStudyPlanCard(
                            questions, attempts, schedule, dailyGoal
                        ) { source ->
                            setup = source
                            tab = 0
                        }
                    }
                    4 -> LegislationLibrary()
                    7 -> {
                        TextButton(onClick = { tab = 6 }) {
                            Text("Voltar à Central de Estudos")
                        }
                        StudyPlanningCard(attempts)
                        Spacer(Modifier.height(16.dp))
                        ExamDayChecklist()
                    }
                    6 -> {
                        StudyCenter(
                            onFinalStretch = { tab = 7 },
                            onLegislation = { tab = 4 },
                            onErrors = { tab = 3 },
                            onExam = {
                                setup = SessionSource(
                                    "Modo Cebraspe · Certo ou Errado",
                                    examQuestions,
                                    exam = true
                                )
                                tab = 0
                            },
                            onReview = {
                                val now = System.currentTimeMillis()
                                val pool = schedule.entries
                                    .filter { it.value <= now }
                                    .sortedBy { it.value }
                                    .mapNotNull { bank[it.key] }
                                if (pool.isNotEmpty()) {
                                    setup = SessionSource(
                                        "Revisão espaçada",
                                        pool,
                                        ordered = true
                                    )
                                    tab = 0
                                }
                            },
                            examAvailable = examQuestions.isNotEmpty(),
                            reviewAvailable = schedule.any {
                                it.value <= System.currentTimeMillis() &&
                                    it.key in bank
                            }
                        )
                    }
                    5 -> {
                        Text("Configurações", style = MaterialTheme.typography.headlineSmall)
                        SettingsGroup("Aparência e acessibilidade") {
                            AppSettings(themeMode, vm::setTheme)
                            HorizontalDivider()
                            Text("Fonte do aplicativo: $appFont%")
                            Slider(value = appFont.toFloat(), onValueChange = { appFont = (it / 5).toInt() * 5; fontPrefs.edit().putInt("app", appFont).apply() }, valueRange = 85f..150f, steps = 12)
                            Text("Minha evolução · Nível ${1 + totalExperience / 500}")
                            Text("Fonte das questões: $questionFont%")
                            Slider(value = questionFont.toFloat(), onValueChange = { questionFont = (it / 5).toInt() * 5; fontPrefs.edit().putInt("question", questionFont).apply() }, valueRange = 85f..180f, steps = 18)
                            CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(systemDensity.density, systemDensity.fontScale * questionFont / 100f)) {
                                Column {
                                    Text("Questão de exemplo: A Previdência Social possui caráter contributivo.")
                                    Text("Certo / Errado")
                                }
                            }
                            OutlinedButton(onClick = { appFont = 100; questionFont = 100; fontPrefs.edit().putInt("app", 100).putInt("question", 100).apply() }) { Text("Restaurar tamanho padrão") }
                        }
                        Spacer(Modifier.height(12.dp))
                        SettingsGroup("Gamificação") {
                        GamificationGuide(totalExperience)
                        HorizontalDivider()
                        Text("Modo competitivo", style = MaterialTheme.typography.titleMedium)
                        Text("Desafio opcional: +10 pontos por primeiro acerto, -5 por primeiro erro e cinco vidas. O XP normal não muda.")
                        Switch(checked = competitiveStart > 0L, onCheckedChange = { enabled ->
                            competitiveStart = if (enabled) System.currentTimeMillis() else 0L
                            competitivePrefs.edit().putLong("start", competitiveStart).apply()
                        })
                        Text("Desativar encerra o desafio atual. Uma nova ativação começa outro desafio.", style = MaterialTheme.typography.bodySmall)
                        HorizontalDivider()
                        Text("Efeitos da gamificação", style = MaterialTheme.typography.titleMedium)
                        listOf(
                            Triple("focus", "Foco profundo", "Sem animações ou avisos imediatos de XP."),
                            Triple("balanced", "Equilibrado", "Animações curtas e recompensas discretas."),
                            Triple("full", "Completo", "Recompensas e celebrações de nível com destaque visual ampliado.")
                        ).forEach { (mode, title, description) ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                RadioButton(selected = effectsMode == mode, onClick = {
                                    effectsMode = mode
                                    rewardMessage = null
                                    effectsPrefs.edit().putString("mode", mode).apply()
                                })
                                Column(Modifier.weight(1f)) {
                                    Text(title)
                                    Text(description, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        OutlinedButton(onClick = { showEffectsPreview = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Testar efeitos visuais")
                        }
                        }
                        Spacer(Modifier.height(12.dp))
                        SettingsGroup("Produtividade") {
                            PomodoroPanel()
                            HorizontalDivider()
                            HorizontalDivider()
                            Text("Modo concentração")
                            Text("Desativa celebrações e avisos de XP.", style = MaterialTheme.typography.bodySmall)
                            Switch(checked = effectsMode == "focus", onCheckedChange = { enabled ->
                                effectsMode = if (enabled) "focus" else "balanced"
                                rewardMessage = null
                                effectsPrefs.edit().putString("mode", effectsMode).apply()
                            })
                        }
                        Spacer(Modifier.height(12.dp))
                        SettingsGroup("Metas de estudo") {
                            DailyGoalSettings(dailyGoal) { goal ->
        dailyGoal = goal
        missionPrefs.edit().putInt("daily_goal", goal).apply()
    }
                            Text("Meta semanal: estudar em 5 dos últimos 7 dias.")
                        }
                        Spacer(Modifier.height(12.dp))
                        SettingsGroup("Planejamento da prova") {
                            StudyPlanningCard(attempts)
                        }
                        Spacer(Modifier.height(12.dp))
                        SettingsGroup("Segurança dos dados") {
                            HistoryBackupControls(vm)
                        }
                        Spacer(Modifier.height(12.dp))
                        SettingsGroup("Mensagens de incentivo") {
                            EncouragementSettings()
                        }
                        Spacer(Modifier.height(12.dp))
                        SettingsGroup("Desenvolvedor e apoio") {
                            DeveloperSupportSettings()
                        }
                        Spacer(Modifier.height(12.dp))
                        SettingsGroup("Sobre") {
                            Text("INSS Aprova")
                            val appContext = androidx.compose.ui.platform.LocalContext.current
                            val appVersion = remember(appContext) {
                                appContext.packageManager
                                    .getPackageInfo(appContext.packageName, 0)
                                    .versionName ?: "Desconhecida"
                            }
                            Text(
                                "Versão $appVersion",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text("Aplicativo independente, sem vínculo com o INSS ou com o Governo Federal.")
                        }
                    }
                }
            }
        }
    }
}

}

@Composable
private fun StudyMissionPanel(attempts: List<com.inssaprova.app.data.Attempt>, bank: Map<Int, com.inssaprova.app.data.Question>, goal: Int, onPractice: () -> Unit, onReview: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(30000) } }
    val zone = java.util.TimeZone.getDefault()
    fun day(time: Long): String = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { timeZone = zone }.format(java.util.Date(time))
    val today = day(now)
    val daily = remember(attempts, today) { attempts.filter { day(it.createdAt) == today }.distinctBy { it.questionId } }
    val studiedDays = remember(attempts, today) { attempts.map { day(it.createdAt) }.toSet() }
    val weekDays = (0..6).map { offset ->
        java.util.Calendar.getInstance(zone).apply { timeInMillis = now; add(java.util.Calendar.DAY_OF_YEAR, -offset) }.let { day(it.timeInMillis) }
    }
    val activeDays = weekDays.count { it in studiedDays }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Missões de estudo", style = MaterialTheme.typography.titleLarge)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Card(Modifier.weight(1f)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Meta diária", style = MaterialTheme.typography.titleSmall)
                    Text("${daily.size}/$goal", style = MaterialTheme.typography.headlineSmall)
                    LinearProgressIndicator(progress = { (daily.size.toFloat() / goal).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    Text(if (daily.size >= goal) "Concluída" else "Faltam ${goal - daily.size}", style = MaterialTheme.typography.bodySmall)
                }
            }
            Card(Modifier.weight(1f)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Meta semanal", style = MaterialTheme.typography.titleSmall)
                    Text("$activeDays/5 dias", style = MaterialTheme.typography.headlineSmall)
                    LinearProgressIndicator(progress = { (activeDays / 5f).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    Text(if (activeDays >= 5) "Concluída" else "Faltam ${5 - activeDays} dias", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Button(onClick = onPractice, modifier = Modifier.fillMaxWidth()) { Text("Praticar questões") }
        OutlinedButton(onClick = onReview, modifier = Modifier.fillMaxWidth()) { Text("Revisar meus erros") }
    }
}

private fun studyExperience(
    attempts: List<com.inssaprova.app.data.Attempt>,
    bank: Map<Int, com.inssaprova.app.data.Question>
): Int =
    attempts.groupBy { it.questionId }.entries.sumOf { (id, rows) ->
        (5 + if (rows.any { it.correct }) 5 else 0) *
            questionXpMultiplier(bank[id])
    } + errorMissionProgress(
        attempts, System.currentTimeMillis(), bank
    ).recoveryXp

@Composable
private fun ExperiencePanel(attempts: List<com.inssaprova.app.data.Attempt>, bank: Map<Int, com.inssaprova.app.data.Question>, effectsEnabled: Boolean) {
    val xp = remember(attempts, bank) { studyExperience(attempts, bank) }
    val level = 1 + xp / 500
    val progress = xp % 500
    val animatedProgress by animateFloatAsState(targetValue = progress / 500f, animationSpec = if (effectsEnabled) tween(450) else snap(), label = "XP progress")
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Minha evolução", style = MaterialTheme.typography.titleLarge)
            Text("$xp XP acumulados", style = MaterialTheme.typography.headlineSmall)
            Text("Nível $level · ${studyRank(xp)}", style = MaterialTheme.typography.titleMedium)
            Text("Progresso para o nível ${level + 1}: ${progress * 100 / 500}%")
            LinearProgressIndicator(progress = { animatedProgress }, modifier = Modifier.fillMaxWidth())
            Text("Faltam ${500 - progress} XP para o próximo nível.")
        }
    }
}

private val studyRanks = listOf(0 to "Iniciante", 500 to "Estudante", 1500 to "Dedicado", 3000 to "Especialista", 5000 to "Veterano", 10000 to "Mestre dos estudos")

private fun studyRank(xp: Int): String = studyRanks.lastOrNull { xp >= it.first }?.second ?: "Iniciante"

@Composable
private fun GamificationGuide(xp: Int) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
        Text(if (expanded) "Ocultar guia de gamificação" else "Como funciona a gamificação?")
    }
    if (expanded) {
        Text("Ganhe experiência estudando. Cada questão inédita respondida vale 5 XP; o primeiro acerto nela acrescenta 5 XP. Previdenciário concede XP em dobro, inclusive na recuperação de erros. Repetições não geram XP ilimitado. Não há perda de XP por erro.")
        Text("A cada 500 XP você sobe um nível. As patentes são marcos de experiência.")
        Text("Sua patente: ${studyRank(xp)}", style = MaterialTheme.typography.titleMedium)
        studyRanks.forEach { (threshold, rank) ->
            val reached = xp >= threshold
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RankEmblem(studyRanks.indexOf(threshold to rank))
                Column(Modifier.weight(1f)) {
                    Text(rank, style = MaterialTheme.typography.titleSmall)
                    Text("Nível ${1 + threshold / 500} · $threshold XP · " + if (rank == studyRank(xp)) "Atual" else if (reached) "Conquistada" else "Faltam ${threshold - xp} XP", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Text("Os perfis de efeitos alteram apenas as animações e avisos, não a pontuação.")
    }
}

@Composable
private fun AchievementPanel(attempts: List<com.inssaprova.app.data.Attempt>, celebrate: Boolean) {
    val achievements = remember(attempts) {
        val ordered = attempts.sortedWith(compareBy<com.inssaprova.app.data.Attempt> { it.createdAt }.thenBy { it.id })
        val groups = ordered.groupBy { it.questionId }
        val date = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
        val days = ordered.map { date.format(java.util.Date(it.createdAt)) }.distinct().size
        var streak = 0
        var best = 0
        val seen = mutableSetOf<Int>()
        ordered.forEach { attempt ->
            if (!attempt.correct) streak = 0
            else if (seen.add(attempt.questionId)) { streak++; best = maxOf(best, streak) }
        }
        val recovered = groups.values.count { history ->
            history.indexOfFirst { !it.correct }.let { index -> index >= 0 && history.drop(index + 1).any { it.correct } }
        }
        listOf(
            Triple("Primeiro passo", "Responder uma questão", groups.isNotEmpty()),
            Triple("Constância", "Estudar em 7 dias diferentes", days >= 7),
            Triple("Centenário", "Responder 100 questões diferentes", groups.size >= 100),
            Triple("Precisão", "Acertar 10 questões diferentes sem erro", best >= 10),
            Triple("Superação", "Corrigir erros em 50 questões diferentes", recovered >= 50)
        )
    }
    Spacer(Modifier.height(12.dp))
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Minhas conquistas", style = MaterialTheme.typography.titleLarge)
            Text("${achievements.count { it.third }} de ${achievements.size} desbloqueadas")
            achievements.forEach { (title, description, unlocked) ->
                val opacity = remember(title, unlocked, celebrate) { androidx.compose.animation.core.Animatable(if (unlocked && celebrate) 0f else 1f) }
                LaunchedEffect(unlocked, celebrate) { if (unlocked && celebrate) opacity.animateTo(1f, tween(450)) }
                Text("${if (unlocked) "★ " else ""}$title · ${if (unlocked) "Conquistada" else "A desbloquear"}", modifier = Modifier.graphicsLayer { alpha = opacity.value }, style = MaterialTheme.typography.titleMedium)
                Text(description, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun CelebrationConfetti() {
    val progress = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(850)) }
    val colors = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.secondary)
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(36.dp)) {
        repeat(18) { i ->
            val x = size.width * (i + 0.5f) / 18f
            val y = size.height * ((i * 7 % 19) / 19f) * progress.value
            drawCircle(colors[i % colors.size].copy(alpha = 1f - progress.value * 0.65f), radius = 3.dp.toPx(), center = androidx.compose.ui.geometry.Offset(x, y))
        }
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            var expanded by rememberSaveable(title) {
                mutableStateOf(title == "Sobre")
            }
            TextButton(
                onClick = { expanded = !expanded },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(if (expanded) "−" else "+")
            }
            if (expanded) content()
        }
    }
}

@Composable
private fun HistoryBackupControls(vm: StudyViewModel) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<Pair<String, Int>?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                try {
                    vm.exportHistory(uri)
                    message = "Backup exportado."
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { message = "Não foi possível exportar o histórico." }
                finally { busy = false }
            }
        }
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                try { pending = vm.readHistory(uri) }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { message = "Arquivo inválido ou incompatível. Nenhum dado alterado." }
                finally { busy = false }
            }
        }
    }
    Text("Backup offline do histórico, tema, gamificação, meta diária, data da prova e duração do Pomodoro. XP, conquistas e revisões são recalculados. Sessões não são exportadas.")
    OutlinedButton(enabled = !busy && pending == null, modifier = Modifier.fillMaxWidth(), onClick = {
        export.launch("INSSAprova-historico-${System.currentTimeMillis()}.json")
    }) { Text("Exportar backup") }
    OutlinedButton(enabled = !busy && pending == null, modifier = Modifier.fillMaxWidth(), onClick = {
        importFile.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
    }) { Text("Restaurar backup") }
    if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    message?.let { Text(it) }
    pending?.let { backup ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Restaurar histórico?") },
            text = { Text("O arquivo contém ${backup.second} tentativas. O histórico atual e a última sessão serão substituídos. As preferências presentes no arquivo também serão restauradas. Exporte um backup atual antes de continuar. Finalize qualquer sessão em andamento.") },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancelar") } },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    busy = true
                    scope.launch {
                        try {
                            vm.restoreHistory(backup.first)
                            message = "Backup restaurado. Feche e reabra o aplicativo para atualizar todas as preferências."
                        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (_: Exception) { message = "Restauração não concluída integralmente. Confira o histórico e as preferências antes de tentar novamente." }
                        finally { busy = false }
                    }
                }) { Text("Restaurar") }
            }
        )
    }
}

@Composable
private fun HomeShortcut(label: String, symbol: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Card(onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 96.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.fillMaxWidth().padding(12.dp),
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StudyLineIcon(symbol, MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable
private fun RankEmblem(index: Int) {
    val colors = listOf(0xFFA87548, 0xFF168C83, 0xFF4785BD, 0xFF9163B9, 0xFFD18B35, 0xFFD4A017)
    val rank = index.coerceIn(0, 5)
    val ink = Color(colors[rank])
    Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp), color = ink.copy(alpha = 0.18f)) {
        androidx.compose.foundation.Canvas(Modifier.size(44.dp).padding(8.dp)) {
            val w = size.width
            val h = size.height
            val path = androidx.compose.ui.graphics.Path().apply {
                if (rank == 5) {
                    moveTo(w*.08f,h*.22f); lineTo(w*.32f,h*.45f); lineTo(w*.5f,h*.08f)
                    lineTo(w*.68f,h*.45f); lineTo(w*.92f,h*.22f); lineTo(w*.8f,h*.83f); lineTo(w*.2f,h*.83f)
                } else {
                    moveTo(w*.5f,h*.05f); lineTo(w*.92f,h*.2f); lineTo(w*.84f,h*.65f)
                    lineTo(w*.5f,h*.95f); lineTo(w*.16f,h*.65f); lineTo(w*.08f,h*.2f)
                }
                close()
            }
            drawPath(path, ink, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
            if (rank < 5) {
                repeat(rank + 1) { i ->
                    drawCircle(ink, w*.045f, androidx.compose.ui.geometry.Offset(w*(.25f + .5f*(i+1)/(rank+2)), h*.43f))
                }
                drawLine(ink, androidx.compose.ui.geometry.Offset(w*.32f,h*.58f), androidx.compose.ui.geometry.Offset(w*.68f,h*.58f), 2.dp.toPx())
            }
        }
    }
}

@Composable
private fun StudyLineIcon(symbol: String, ink: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(24.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 2.dp.toPx()
        fun line(x: Float,y: Float,xx: Float,yy: Float) = drawLine(ink, androidx.compose.ui.geometry.Offset(w*x,h*y), androidx.compose.ui.geometry.Offset(w*xx,h*yy),stroke)
        when(symbol) {
            "cards" -> {
                line(.08f,.25f,.7f,.25f)
                line(.08f,.25f,.08f,.85f)
                line(.08f,.85f,.7f,.85f)
                line(.7f,.25f,.7f,.85f)
                line(.25f,.08f,.92f,.08f)
                line(.92f,.08f,.92f,.7f)
            }
            "flag" -> {
                line(.2f,.1f,.2f,.95f)
                line(.2f,.15f,.85f,.15f)
                line(.85f,.15f,.7f,.35f)
                line(.7f,.35f,.85f,.55f)
                line(.85f,.55f,.2f,.55f)
            }
            "document", "clipboard", "error", "calendar" -> {
                drawRect(ink,
                    androidx.compose.ui.geometry.Offset(w*.15f,h*.1f),
                    androidx.compose.ui.geometry.Size(w*.7f,h*.8f),
                    style=androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                when(symbol) {
                    "error" -> {
                        line(.3f,.3f,.7f,.7f)
                        line(.7f,.3f,.3f,.7f)
                    }
                    "clipboard" -> {
                        line(.3f,.5f,.45f,.65f)
                        line(.45f,.65f,.75f,.3f)
                    }
                    else -> {
                        line(.3f,.35f,.7f,.35f)
                        line(.3f,.55f,.7f,.55f)
                        line(.3f,.75f,.6f,.75f)
                    }
                }
            }
            "search" -> {
                drawCircle(ink,w*.28f,
                    androidx.compose.ui.geometry.Offset(w*.4f,h*.4f),
                    style=androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                line(.6f,.6f,.9f,.9f)
            }
            "refresh" -> {
                drawArc(ink,35f,290f,false,
                    style=androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                line(.1f,.1f,.1f,.4f)
                line(.1f,.4f,.4f,.4f)
            }
            "shuffle" -> {
                line(.1f,.2f,.9f,.8f)
                line(.1f,.8f,.9f,.2f)
                line(.65f,.2f,.9f,.2f)
                line(.9f,.2f,.9f,.45f)
                line(.65f,.8f,.9f,.8f)
                line(.9f,.8f,.9f,.55f)
            }
            "home" -> { line(.1f,.45f,.5f,.1f); line(.5f,.1f,.9f,.45f); line(.2f,.4f,.2f,.9f); line(.8f,.4f,.8f,.9f); line(.2f,.9f,.8f,.9f); line(.45f,.9f,.45f,.6f); line(.55f,.9f,.55f,.6f) }
            "chart" -> { line(.15f,.9f,.9f,.9f); line(.3f,.8f,.3f,.5f); line(.55f,.8f,.55f,.3f); line(.8f,.8f,.8f,.1f) }
            "settings" -> { drawCircle(ink,w*.32f,style=androidx.compose.ui.graphics.drawscope.Stroke(stroke)); drawCircle(ink,w*.12f,style=androidx.compose.ui.graphics.drawscope.Stroke(stroke)); repeat(8) { i -> val a=i*Math.PI/4; line(.5f+.32f*kotlin.math.cos(a).toFloat(),.5f+.32f*kotlin.math.sin(a).toFloat(),.5f+.46f*kotlin.math.cos(a).toFloat(),.5f+.46f*kotlin.math.sin(a).toFloat()) } }
            "shield" -> { line(.5f,.08f,.88f,.22f); line(.88f,.22f,.8f,.65f); line(.8f,.65f,.5f,.92f); line(.5f,.92f,.2f,.65f); line(.2f,.65f,.12f,.22f); line(.12f,.22f,.5f,.08f); line(.32f,.48f,.46f,.62f); line(.46f,.62f,.7f,.34f) }
            "network" -> { line(.5f,.2f,.2f,.75f); line(.5f,.2f,.8f,.75f); line(.2f,.75f,.8f,.75f); listOf(.5f to .2f,.2f to .75f,.8f to .75f).forEach { (x,y) -> drawCircle(ink,w*.09f,androidx.compose.ui.geometry.Offset(w*x,h*y)) } }
            "cloud" -> { drawCircle(ink,w*.23f,androidx.compose.ui.geometry.Offset(w*.38f,h*.48f),style=androidx.compose.ui.graphics.drawscope.Stroke(stroke)); drawCircle(ink,w*.25f,androidx.compose.ui.geometry.Offset(w*.65f,h*.43f),style=androidx.compose.ui.graphics.drawscope.Stroke(stroke)); line(.18f,.72f,.85f,.72f) }
            "mail" -> { drawRect(ink,androidx.compose.ui.geometry.Offset(w*.1f,h*.22f),androidx.compose.ui.geometry.Size(w*.8f,h*.56f),style=androidx.compose.ui.graphics.drawscope.Stroke(stroke)); line(.1f,.22f,.5f,.55f); line(.5f,.55f,.9f,.22f) }
            "table" -> { drawRect(ink,androidx.compose.ui.geometry.Offset(w*.1f,h*.1f),androidx.compose.ui.geometry.Size(w*.8f,h*.8f),style=androidx.compose.ui.graphics.drawscope.Stroke(stroke)); line(.1f,.37f,.9f,.37f); line(.1f,.63f,.9f,.63f); line(.5f,.1f,.5f,.9f) }
            "swap" -> { line(.12f,.3f,.88f,.3f); line(.88f,.3f,.68f,.1f); line(.88f,.3f,.68f,.5f); line(.88f,.7f,.12f,.7f); line(.12f,.7f,.32f,.5f); line(.12f,.7f,.32f,.9f) }
            "percent" -> { line(.2f,.8f,.8f,.2f); drawCircle(ink,w*.12f,androidx.compose.ui.geometry.Offset(w*.25f,h*.25f),style=androidx.compose.ui.graphics.drawscope.Stroke(stroke)); drawCircle(ink,w*.12f,androidx.compose.ui.geometry.Offset(w*.75f,h*.75f),style=androidx.compose.ui.graphics.drawscope.Stroke(stroke)) }
            "calculator" -> { drawRect(ink,androidx.compose.ui.geometry.Offset(w*.2f,h*.08f),androidx.compose.ui.geometry.Size(w*.6f,h*.84f),style=androidx.compose.ui.graphics.drawscope.Stroke(stroke)); line(.2f,.35f,.8f,.35f); for(y in listOf(.5f,.68f,.82f)) for(x in listOf(.35f,.65f)) drawCircle(ink,w*.035f,androidx.compose.ui.geometry.Offset(w*x,h*y)) }
            "chevron" -> { line(.35f,.2f,.65f,.5f); line(.65f,.5f,.35f,.8f) }
            "scale" -> { line(.5f,.1f,.5f,.9f); line(.15f,.25f,.85f,.25f); line(.15f,.25f,.05f,.65f); line(.15f,.25f,.3f,.65f); line(.05f,.65f,.3f,.65f); line(.85f,.25f,.7f,.65f); line(.85f,.25f,.95f,.65f); line(.7f,.65f,.95f,.65f); line(.25f,.9f,.75f,.9f) }
            else -> { drawRect(ink, androidx.compose.ui.geometry.Offset(w*.12f,h*.12f), androidx.compose.ui.geometry.Size(w*.76f,h*.65f),style=androidx.compose.ui.graphics.drawscope.Stroke(stroke)); if(symbol=="computer") { line(.5f,.77f,.5f,.92f); line(.3f,.92f,.7f,.92f) } else { line(.5f,.12f,.5f,.77f); line(.22f,.35f,.4f,.35f); line(.6f,.35f,.78f,.35f) } }
        }
    }
}

@Composable
private fun AdaptiveDiagnosis(
    disciplines: Map<Discipline, List<com.inssaprova.app.data.Question>>,
    attempts: List<com.inssaprova.app.data.Attempt>,
    onPractice: (SessionSource) -> Unit
) {
    var period by rememberSaveable { mutableIntStateOf(30) }
    var selectedDiscipline by rememberSaveable { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf(false) }
    var selectedTopic by rememberSaveable { mutableStateOf<String?>(null) }
    var topicExpanded by remember { mutableStateOf(false) }
    val topics = disciplines.filterKeys { selectedDiscipline == null || it.name == selectedDiscipline }.values.flatten().mapNotNull { it.topic?.trim()?.takeIf { topic -> topic.isNotEmpty() } }.distinct().sorted()
    val recent = remember(attempts, period) {
        val cutoff = System.currentTimeMillis() - period * 86_400_000L
        attempts.filter { period == 0 || it.createdAt >= cutoff }
            .groupBy { it.questionId }.mapValues { (_, history) -> history.maxWithOrNull(compareBy<com.inssaprova.app.data.Attempt> { it.createdAt }.thenBy { it.id })!! }
    }
    val stats = remember(disciplines, recent, selectedTopic) {
        Discipline.entries.map { discipline ->
            val pool = disciplines[discipline].orEmpty().filter { selectedTopic == null || it.topic?.trim() == selectedTopic }
            val answered = pool.mapNotNull { recent[it.id] }
            Triple(discipline, answered.size, answered.count { it.correct })
        }.sortedWith(compareBy<Triple<Discipline, Int, Int>> { if (it.second >= 10) it.third.toFloat()/it.second else 2f }.thenByDescending { it.second })
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Diagnóstico de desempenho", style = MaterialTheme.typography.titleLarge)
            Text("Última resposta de cada questão no período. Prioridades exigem pelo menos 10 questões diferentes.", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(7 to "7 dias", 30 to "30 dias", 0 to "Tudo").forEach { (days, label) ->
                    FilterChip(selected = period == days, onClick = { period = days }, label = { Text(label) })
                }
            }
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text(Discipline.entries.firstOrNull { it.name == selectedDiscipline }?.label ?: "Todas as disciplinas")
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(text = { Text("Todas as disciplinas") }, onClick = { selectedDiscipline = null; selectedTopic = null; expanded = false })
                Discipline.entries.forEach { discipline ->
                    DropdownMenuItem(text = { Text(discipline.label) }, onClick = { selectedDiscipline = discipline.name; selectedTopic = null; expanded = false })
                }
            }
            OutlinedButton(onClick = { topicExpanded = true }, modifier = Modifier.fillMaxWidth()) { Text(selectedTopic ?: "Todos os assuntos") }
            DropdownMenu(expanded = topicExpanded, onDismissRequest = { topicExpanded = false }) {
                DropdownMenuItem(text = { Text("Todos os assuntos") }, onClick = { selectedTopic = null; topicExpanded = false })
                topics.forEach { topic -> DropdownMenuItem(text = { Text(topic) }, onClick = { selectedTopic = topic; topicExpanded = false }) }
            }
            val filtered = stats.filter { selectedDiscipline == null || it.first.name == selectedDiscipline }
            val answeredTotal = filtered.sumOf { it.second }
            val correctTotal = filtered.sumOf { it.third }
            Text(if (answeredTotal == 0) "Sem respostas no filtro" else "Acertos: ${correctTotal * 100 / answeredTotal}% · $correctTotal/$answeredTotal questões", style = MaterialTheme.typography.titleMedium)
            filtered.forEach { (discipline, count, correct) ->
                Text(discipline.label, style = MaterialTheme.typography.titleSmall)
                if (count == 0) Text("Ainda sem dados", style = MaterialTheme.typography.bodySmall)
                else {
                    val rate = correct.toFloat()/count
                    LinearProgressIndicator(progress = { rate }, modifier = Modifier.fillMaxWidth())
                    Text("${(rate*100).toInt()}% · $correct/$count questões" + if (count < 10) " · Amostra pequena" else "", style = MaterialTheme.typography.bodySmall)
                }
            }
            HorizontalDivider()

            Text("Diagnóstico por assunto",
                style = MaterialTheme.typography.titleMedium)

            Text(
                "Desempenho na primeira tentativa de cada questão.",
                style = MaterialTheme.typography.bodySmall
            )

            val topicStats = remember(
                disciplines, attempts, period,
                selectedDiscipline, selectedTopic
            ) {
                val cutoff = if (period == 0) 0L
                    else System.currentTimeMillis() - period * 86_400_000L

                val pool = disciplines.filterKeys {
                    selectedDiscipline == null ||
                        it.name == selectedDiscipline
                }.values.flatten().filter {
                    selectedTopic == null ||
                        it.topic?.trim() == selectedTopic
                }

                diagnoseTopics(pool, attempts, cutoff)
            }

            var showAllTopics by rememberSaveable {
                mutableStateOf(false)
            }

            Text(
                "${topicStats.count { it.answered > 0 }} de " +
                    "${topicStats.size} grupos estudados"
            )

            val visibleTopics = if (showAllTopics)
                topicStats else topicStats.take(8)

            visibleTopics.forEach { item ->
                HorizontalDivider()

                Text(
                    item.topic,
                    style = MaterialTheme.typography.titleSmall
                )

                Text(
                    item.discipline.label,
                    style = MaterialTheme.typography.bodySmall
                )

                val accuracy = item.accuracy

                if (accuracy != null) {
                    val tint = when (item.status) {
                        "Crítico" -> Color(0xFFD32F2F)
                        "Precisa melhorar" -> Color(0xFFB8860B)
                        "Excelente" -> Color(0xFF2E7D32)
                        else -> MaterialTheme.colorScheme.primary
                    }

                    LinearProgressIndicator(
                        progress = { accuracy / 100f },
                        modifier = Modifier.fillMaxWidth(),
                        color = tint
                    )

                    Text("$accuracy% de acertos · ${item.status}")
                } else {
                    Text(item.status)
                }

                Text(
                    "${item.answered}/${item.total} questões · " +
                        "${item.coverage}% de cobertura",
                    style = MaterialTheme.typography.bodySmall
                )

                val practicePool = disciplines[item.discipline]
                    .orEmpty().filter {
                        (it.topic?.trim()?.takeIf { t ->
                            t.isNotEmpty()
                        } ?: "Assunto não classificado") == item.topic
                    }

                OutlinedButton(
                    enabled = practicePool.isNotEmpty(),
                    onClick = {
                        onPractice(
                            SessionSource(item.topic, practicePool)
                        )
                    }
                ) {
                    Text("Praticar assunto")
                }
            }

            if (topicStats.size > 8) {
                TextButton(onClick = {
                    showAllTopics = !showAllTopics
                }) {
                    Text(if (showAllTopics) "Mostrar menos"
                        else "Mostrar todos os assuntos")
                }
            }

            HorizontalDivider()
            Text("Recomendações avançadas", style = MaterialTheme.typography.titleMedium)
            val now = System.currentTimeMillis()
            val eligible = disciplines.filterKeys { selectedDiscipline == null || it.name == selectedDiscipline }
            val topicPriority = eligible.values.flatten()
                .filter { !it.topic.isNullOrBlank() && (selectedTopic == null || it.topic?.trim() == selectedTopic) }
                .groupBy { it.subject to it.topic!!.trim() }
                .values.map { pool -> pool to pool.mapNotNull { recent[it.id] } }
                .filter { (_, history) -> history.size >= 10 && history.count { !it.correct } >= 3 }
                .minByOrNull { (_, history) -> history.count { it.correct }.toDouble() / history.size }
            topicPriority?.let { (pool, history) ->
                val errors = pool.filter { recent[it.id]?.correct == false }.take(10)
                Text("Revisar ${pool.first().topic}: ${history.count { !it.correct }} erros em ${history.size} questões.")
                OutlinedButton(onClick = { onPractice(SessionSource("Revisão por assunto", errors)) }, enabled = errors.isNotEmpty()) { Text("Revisar assunto") }
            }
            eligible.forEach { (discipline, pool) ->
                val ids = pool.map { it.id }.toSet()
                val last = attempts.filter { it.questionId in ids }.maxOfOrNull { it.createdAt }
                if (last != null && now - last >= 7 * 86_400_000L) {
                    Text("Retomar ${discipline.label}: pelo menos 7 dias sem praticar.")
                }
            }
            filtered.filter { it.second >= 20 && it.third.toDouble() / it.second >= .85 }.forEach {
                Text("Bom desempenho em ${it.first.label}. Mantenha revisões periódicas.")
            }
            val priority = filtered.firstOrNull { it.second >= 10 && it.third < it.second }
            if (priority != null) {
                val pool = disciplines[priority.first].orEmpty().filter { recent[it.id]?.correct == false && (selectedTopic == null || it.topic?.trim() == selectedTopic) }
                Text("Prioridade sugerida: ${priority.first.label}", style = MaterialTheme.typography.titleMedium)
                Button(enabled = pool.isNotEmpty(), modifier = Modifier.fillMaxWidth(), onClick = {
                    onPractice(SessionSource("Estudo adaptativo · ${priority.first.label}", pool))
                }) { Text("Praticar questões com erro") }
            } else Text("Continue estudando para receber recomendações com dados suficientes.")
        }
    }
}

@Composable
private fun ProductivityCalendar(attempts: List<com.inssaprova.app.data.Attempt>) {
    val zone = java.util.TimeZone.getDefault()
    val format = remember { java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT) }
    format.timeZone = zone
    val now = System.currentTimeMillis()
    val today = format.format(java.util.Date(now))
    val grouped = remember(attempts, today) { attempts.groupBy { format.format(java.util.Date(it.createdAt)) } }
    val days = remember(today) {
        (27 downTo 0).map { offset ->
            java.util.Calendar.getInstance(zone).apply { timeInMillis = now; add(java.util.Calendar.DAY_OF_YEAR, -offset) }.let { format.format(it.time) }
        }
    }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Calendário de produtividade", style = MaterialTheme.typography.titleLarge)
            Text("Últimos 28 dias · ${days.count { grouped[it].orEmpty().isNotEmpty() }} dias estudados")
            days.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    week.forEach { day ->
                        val count = grouped[day].orEmpty().size
                        val tint = if (count == 0) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primary.copy(alpha = when { count >= 20 -> 1f; count >= 10 -> .75f; else -> .4f })
                        Surface(onClick = { selected = day }, modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp), color = tint, contentColor = if(count >= 10) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) {
                            Box(contentAlignment = androidx.compose.ui.Alignment.Center) { Text(day.takeLast(2), style = MaterialTheme.typography.labelMedium) }
                        }
                    }
                }
            }
            Text("Toque em um dia para ver suas tentativas.", style = MaterialTheme.typography.bodySmall)
            selected?.let { day ->
                val entries = grouped[day].orEmpty()
                Text("${day.takeLast(2)}/${day.substring(5,7)} · ${entries.size} tentativas · ${entries.count { it.correct }} acertos")
            }
            HorizontalDivider()
            Text("Evolução semanal", style = MaterialTheme.typography.titleMedium)
            val currentWeek = days.takeLast(7).flatMap { grouped[it].orEmpty() }
            val previousWeek = days.dropLast(7).takeLast(7).flatMap { grouped[it].orEmpty() }
            if (currentWeek.isNotEmpty() && previousWeek.isNotEmpty()) {
                val currentRate = currentWeek.count { it.correct } * 100.0 / currentWeek.size
                val previousRate = previousWeek.count { it.correct } * 100.0 / previousWeek.size
                Text(String.format(Locale.ROOT, "Precisão: %+.1f pontos percentuais frente aos 7 dias anteriores", currentRate - previousRate))
                Text("Volume: ${currentWeek.size} contra ${previousWeek.size} tentativas")
                if (currentWeek.size < 10 || previousWeek.size < 10) Text("Amostra pequena: interprete a comparação com cautela.", style = MaterialTheme.typography.bodySmall)
            } else Text("Estude nos dois períodos para comparar sua evolução.", style = MaterialTheme.typography.bodySmall)

            days.chunked(7).forEach { week ->
                val entries = week.flatMap { grouped[it].orEmpty() }
                val rate = if (entries.isEmpty()) 0f else entries.count { it.correct }.toFloat()/entries.size
                Text("${week.first().takeLast(2)}/${week.first().substring(5,7)} – ${week.last().takeLast(2)}/${week.last().substring(5,7)} · ${entries.size} tentativas")
                if(entries.isNotEmpty()) {
                    LinearProgressIndicator(progress = { rate }, modifier = Modifier.fillMaxWidth())
                    Text("${(rate*100).toInt()}% de acertos", style = MaterialTheme.typography.bodySmall)
                } else Text("Sem atividade", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun StudyPlanningCard(attempts: List<com.inssaprova.app.data.Attempt>) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("study_planning", android.content.Context.MODE_PRIVATE) }
    var examDate by remember { mutableLongStateOf(prefs.getLong("exam_date", 0L)) }
    val today = java.time.LocalDate.now()
    val studied = remember(attempts) { attempts.map { java.time.Instant.ofEpochMilli(it.createdAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate() }.distinct().sorted() }
    var current = 0
    var cursor = if (today in studied) today else today.minusDays(1)
    val dates = studied.toHashSet()
    while (cursor in dates) { current++; cursor = cursor.minusDays(1) }
    var best = 0
    var run = 0
    var previous: java.time.LocalDate? = null
    studied.forEach { date ->
        run = if (previous?.plusDays(1) == date) run + 1 else 1
        best = maxOf(best, run)
        previous = date
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Planejamento", style = MaterialTheme.typography.titleMedium)
            Text("Sequência atual: $current dias · Recorde: $best dias")
            if (examDate != 0L) {
                val date = java.time.LocalDate.ofEpochDay(examDate)
                val remaining = java.time.temporal.ChronoUnit.DAYS.between(today, date)
                Text(when { remaining > 0 -> "$remaining dias até a prova"; remaining == 0L -> "Hoje é o dia da prova"; else -> "Data da prova já passou" }, style = MaterialTheme.typography.headlineSmall)
                Text(date.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")))
            } else Text("Defina a data da sua prova.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val initial = if (examDate == 0L) today else java.time.LocalDate.ofEpochDay(examDate)
                    android.app.DatePickerDialog(context, { _, year, month, day ->
                        examDate = java.time.LocalDate.of(year, month + 1, day).toEpochDay()
                        prefs.edit().putLong("exam_date", examDate).apply()
                    }, initial.year, initial.monthValue - 1, initial.dayOfMonth).show()
                }) { Text("Definir prova") }
                if (examDate != 0L) TextButton(onClick = { examDate = 0L; prefs.edit().remove("exam_date").apply() }) { Text("Limpar") }
            }
        }
    }
}

@Composable
private fun PomodoroPanel() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("study_pomodoro", android.content.Context.MODE_PRIVATE) }
    var duration by remember { mutableIntStateOf(prefs.getInt("duration", 25).coerceIn(5, 60)) }
    var remaining by remember { mutableLongStateOf(prefs.getLong("remaining", duration * 60L).coerceAtLeast(0)) }
    var deadline by remember { mutableLongStateOf(prefs.getLong("deadline", 0L)) }
    fun save() { prefs.edit().putInt("duration", duration).putLong("remaining", remaining).putLong("deadline", deadline).apply() }
    LaunchedEffect(deadline) {
        while (deadline > 0L) {
            remaining = ((deadline - System.currentTimeMillis() + 999L) / 1000L).coerceAtLeast(0)
            if (remaining == 0L) { deadline = 0L; save(); break }
            delay(250)
        }
    }
    Text("Pomodoro", style = MaterialTheme.typography.titleMedium)
    Text("Cronômetro de estudo local. A contagem continua ao sair desta tela.", style = MaterialTheme.typography.bodySmall)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(5, 25, 50).forEach { minutes ->
            FilterChip(selected = duration == minutes, enabled = deadline == 0L, onClick = { duration = minutes; remaining = minutes * 60L; save() }, label = { Text("$minutes min") })
        }
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    ) {
        Column(
            Modifier.fillMaxWidth().padding(20.dp),
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
        ) {
            Text("TEMPO DE ESTUDO")
            Text(
                String.format(Locale.ROOT, "%02d:%02d", remaining / 60, remaining % 60),
                style = MaterialTheme.typography.displayMedium,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            if (deadline > 0L) {
                remaining = ((deadline - System.currentTimeMillis() + 999L) / 1000L).coerceAtLeast(0)
                deadline = 0L
            } else {
                if (remaining == 0L) remaining = duration * 60L
                deadline = System.currentTimeMillis() + remaining * 1000L
            }
            save()
        }) { Text(if (deadline > 0L) "Pausar" else "Iniciar") }
        OutlinedButton(onClick = { deadline = 0L; remaining = duration * 60L; save() }) { Text("Reiniciar") }
    }
    if (remaining == 0L) Text("Sessão concluída. Faça uma pausa.")
}


@Composable
private fun CompetitivePanel(
    attempts: List<com.inssaprova.app.data.Attempt>,
    start: Long,
    onPractice: () -> Unit,
    onReview: () -> Unit,
) {
    val score = remember(attempts, start) {
        var points = 0
        var lives = 5
        val seen = mutableSetOf<Int>()
        val missed = mutableSetOf<Int>()
        attempts.filter { it.createdAt >= start }.sortedWith(compareBy({ it.createdAt }, { it.id })).forEach { a ->
            if (seen.add(a.questionId)) {
                if (a.correct) points += 10
                else { points -= 5; lives = (lives - 1).coerceAtLeast(0); missed.add(a.questionId) }
            } else if (a.correct && missed.remove(a.questionId)) {
                lives = (lives + 1).coerceAtMost(5)
            }
        }
        points to lives
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Modo competitivo", style = MaterialTheme.typography.titleLarge)
            Text("${score.first} pontos · ${score.second}/5 vidas")
            LinearProgressIndicator(progress = { score.second / 5f }, modifier = Modifier.fillMaxWidth())
            Text(if (score.second == 0) "Recupere vidas revisando questões erradas. O estudo normal continua disponível." else "Corrija questões erradas para recuperar vidas.")
            Button(onClick = onPractice, enabled = score.second > 0, modifier = Modifier.fillMaxWidth()) { Text("Praticar desafio") }
            OutlinedButton(onClick = onReview, modifier = Modifier.fillMaxWidth()) { Text("Revisar erros") }
        }
    }
}


private val portugueseTopicGroups = listOf(
    "Texto e sentido" to listOf(
        "Compreensão e interpretação de textos" to listOf("interpreta", "compreens", "inferên", "pressupost", "subentendid", "ideia central"),
        "Coesão e coerência" to listOf("coesão", "coerência", "conectiv", "anáfora", "catáfora", "referencia"),
        "Semântica e tipologia textual" to listOf("semânt", "tipologia", "sinôn", "parôn", "denota", "conota", "gênero textual")
    ),
    "Gramática e reescrita" to listOf(
        "Pontuação" to listOf("pontua", "vírgula", "travessão", "dois-pontos"),
        "Reescrita de frases" to listOf("reescrit", "reescr", "voz verbal", "vozes verbais", "equivalência"),
        "Concordância verbal e nominal" to listOf("concordância"),
        "Regência verbal e nominal e crase" to listOf("regência", "crase"),
        "Sintaxe e classes de palavras" to listOf("sintax", "oração", "orações", "classe", "pronome", "advérbio", "verbo", "período")
    )
)

@Composable
private fun GroupedStudyTopics(questions: List<com.inssaprova.app.data.Question>, topicGroups: List<Pair<String, List<Pair<String, List<String>>>>> = portugueseTopicGroups, subjectLabel: String = "Português", onSelect: (String, List<com.inssaprova.app.data.Question>) -> Unit) {
    val groups = remember(questions, topicGroups) {
        topicGroups.flatMap { it.second }.associate { (title, terms) ->
            title to questions.filter { q ->
                val topic = q.topic.orEmpty().lowercase(Locale.ROOT)
                terms.any { topic.contains(it) }
            }
        }
    }
    val classified = groups.values.flatten().map { it.id }.toSet()
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(16.dp)) {
            Text("Estude por assunto", style = MaterialTheme.typography.titleLarge)
            Text("Escolha o conteúdo que deseja praticar.")
        }
    }
    topicGroups.forEach { (section, topics) ->
        Spacer(Modifier.height(12.dp))
        Text(section, style = MaterialTheme.typography.titleMedium)
        topics.forEach { (title, _) ->
            val pool = groups[title].orEmpty()
            Card(onClick = { onSelect(title, pool) }, enabled = pool.isNotEmpty(), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(Modifier.padding(14.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StudyLineIcon(when {
                        subjectLabel == "Administrativo" || subjectLabel == "Constitucional" || subjectLabel == "Previdenciário" -> "scale"
                        title.startsWith("Segurança") -> "shield"
                        title.startsWith("Redes") || title.startsWith("Lógica de argumentação") -> "network"
                        title.startsWith("Computação") -> "cloud"
                        title.startsWith("Sistemas") -> "computer"
                        title.startsWith("Correio") -> "mail"
                        title.startsWith("Editores") || title.startsWith("Estruturas lógicas") -> "table"
                        title.startsWith("Equivalências") -> "swap"
                        title.startsWith("Porcentagem") -> "percent"
                        title.startsWith("Análise combinatória") -> "calculator"
                        else -> "book"
                    }, MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleSmall)
                        Text("${pool.size} questões", style = MaterialTheme.typography.bodySmall)
                    }
                    Text("›")
                }
            }
        }
    }
    val other = questions.filter { it.id !in classified }
    if (other.isNotEmpty()) {
        OutlinedButton(onClick = { onSelect("$subjectLabel · Outros assuntos", other) }, modifier = Modifier.fillMaxWidth()) {
            Text("Outros assuntos · ${other.size} questões")
        }
    }
}


private val administrativeTopicGroups = listOf(
    "Estrutura e fundamentos" to listOf(
        "Organização da Administração Pública" to listOf("organização", "administração direta", "administração indireta", "autarquia", "fundação", "fundações", "empresa pública", "economia mista", "desconcentra", "descentraliza"),
        "Princípios da Administração Pública" to listOf("princípio", "princípios", "limpe", "legalidade", "impessoalidade", "moralidade", "publicidade", "eficiência", "supremacia", "indisponibilidade", "autotutela", "razoabilidade", "proporcionalidade")
    ),
    "Atuação administrativa" to listOf(
        "Atos administrativos" to listOf("ato administrativo", "atos administrativos", "convalida", "revogação", "anulação", "autoexecutoriedade", "imperatividade", "tipicidade", "presunção de legitimidade"),
        "Poderes administrativos" to listOf("poder", "discricion", "hierárquico", "disciplinar", "regulamentar", "polícia", "abuso", "desvio de finalidade"),
        "Agentes públicos e Lei nº 8.112/1990" to listOf("agente", "servidor", "8.112", "8112", "provimento", "vacância", "vantagens", "regime disciplinar", "penalidade", "processo administrativo disciplinar", "deveres", "proibições")
    ),
    "Responsabilidade e fiscalização" to listOf(
        "Responsabilidade civil do Estado" to listOf("responsabilidade civil", "responsabilidade do estado", "risco administrativo", "regresso", "excludente"),
        "Controle e improbidade administrativa" to listOf("controle", "improbidade", "8.429", "8429", "14.230", "14230")
    )
)


private val constitutionalTopicGroups = listOf(
    "Direitos fundamentais" to listOf(
        "Direitos e deveres individuais e coletivos · Art. 5º" to listOf("direitos individuais", "direitos e deveres individuais", "direitos fundamentais", "art. 5", "artigo 5", "domicílio", "sigilo", "liberdade", "propriedade", "habeas corpus", "habeas data", "mandado de segurança", "mandado de injunção", "ação popular", "extradição", "remédios constitucionais"),
        "Direitos sociais · Arts. 6º a 11" to listOf("direitos sociais", "trabalhadores", "sindical", "greve", "art. 6", "art. 7", "art. 8", "art. 9"),
        "Nacionalidade · Arts. 12 e 13" to listOf("nacionalidade", "brasileiro nato", "naturaliza", "art. 12", "art. 13"),
        "Direitos políticos · Arts. 14 a 16" to listOf("direitos políticos", "alistamento", "elegibilidade", "inelegibilidade", "art. 14", "art. 15", "art. 16")
    ),
    "Estado e Administração" to listOf(
        "Organização político-administrativa · Arts. 18 a 31" to listOf("organização político", "organização do estado", "repartição de competências", "competências constitucionais", "federalismo", "entes federativos", "art. 18", "art. 21", "art. 22", "art. 23", "art. 24", "art. 30"),
        "Administração Pública · Arts. 37 a 41" to listOf("administração pública", "servidor público", "cargos públicos", "acumulação", "teto constitucional", "estabilidade", "improbidade", "art. 37", "art. 38", "art. 39", "art. 40", "art. 41")
    ),
    "Ordem social" to listOf(
        "Seguridade Social · Arts. 194 a 204" to listOf("seguridade", "ordem social", "previdência", "assistência social", "saúde", "art. 194", "art. 195", "art. 196", "art. 197", "art. 198", "art. 199", "art. 200", "art. 201", "art. 202", "art. 203", "art. 204")
    )
)


private val computingTopicGroups = listOf(
    "Segurança e conectividade" to listOf(
        "Segurança da informação" to listOf("segurança", "malware", "vírus", "virus", "worm", "trojan", "ransomware", "spyware", "phishing", "antivírus", "antivirus", "firewall", "antispam", "backup", "assinatura digital", "certificado digital", "criptografia"),
        "Redes, Internet e Intranet" to listOf("rede", "internet", "intranet", "extranet", "protocolo", "http", "ftp", "smtp", "pop3", "imap", "dns", "tcp/ip", "navegador", "chrome", "firefox", "edge", "busca", "pesquisa"),
        "Computação na nuvem" to listOf("nuvem", "cloud", "saas", "paas", "iaas", "google drive", "onedrive")
    ),
    "Sistemas e produtividade" to listOf(
        "Sistemas operacionais · Windows 10/11" to listOf("sistema operacional", "sistemas operacionais", "windows", "arquivos e pastas", "explorador de arquivos", "painel de controle", "atalhos de teclado"),
        "Editores de texto e planilhas" to listOf("editor de texto", "editores de texto", "planilha", "word", "writer", "excel", "calc", "libreoffice", "office", "mala direta", "controle de alterações", "fórmula", "funções", "procv", "procx", "cont.se", "referências relativas", "referências absolutas", "gráficos")
    ),
    "Comunicação digital" to listOf(
        "Correio eletrônico" to listOf("correio eletrônico", "e-mail", "email", "webmail", "outlook", "thunderbird", "cco", "anexo", "smtp", "pop3", "imap", "phishing")
    )
)


private val logicTopicGroups = listOf(
    "Lógica proposicional e argumentação" to listOf(
        "Estruturas lógicas e tabela-verdade" to listOf("estrutura lógica", "proposi", "tabela-verdade", "tabela verdade", "conectivo", "tautologia", "contradição", "contingência", "valoração", "bicondicional", "disjunção exclusiva"),
        "Equivalências e negações lógicas" to listOf("equivalência", "negação", "negações", "de morgan", "contrapositiva", "condicional", "disjuntiva", "mané"),
        "Lógica de argumentação e diagramas lógicos" to listOf("argumenta", "argumento", "quantificador", "quantifica", "diagrama lógico", "silogismo", "validade", "lógica de predicados")
    ),
    "Matemática aplicada" to listOf(
        "Porcentagem e operações com conjuntos" to listOf("porcentagem", "percentual", "percentagem", "desconto", "aumento", "conjunto", "união", "intersec", "interseç", "venn", "gráfico", "tabelas"),
        "Análise combinatória e probabilidade" to listOf("combinatória", "contagem", "arranjo", "combinação", "permutação", "probabilidade", "casos favoráveis", "espaço amostral")
    )
)


private val previdenciarioTopicGroups = listOf(
    "Fundamentos da Previdência" to listOf(
        "Seguridade Social: origem, evolução e princípios" to listOf("seguridade", "origem", "evolução", "princípios", "histórico"),
        "Legislação previdenciária" to listOf("legislação", "fontes", "interpretação", "vigência", "hierarquia"),
        "Regime Geral de Previdência Social (RGPS)" to listOf("rgps", "regime geral", "regimes previdenciários")
    ),
    "Segurados e dependentes" to listOf(
        "Segurados obrigatórios e facultativos" to listOf("segurados", "segurado obrigatório", "facultativo", "contribuinte individual", "segurado especial", "avulso", "empregado"),
        "Filiação e inscrição" to listOf("filiação", "inscrição"),
        "Dependentes" to listOf("dependente", "dependência"),
        "Qualidade de segurado e período de graça" to listOf("qualidade de segurado", "período de graça", "perda da qualidade"),
        "Carência" to listOf("carência")
    ),
    "Custeio da Previdência Social" to listOf(
        "Financiamento da Seguridade Social" to listOf("financiamento", "custeio", "receitas"),
        "Salário de contribuição" to listOf("salário de contribuição", "salário-de-contribuição"),
        "Contribuições previdenciárias" to listOf("contribuições", "contribuição previdenciária", "alíquota"),
        "Arrecadação e recolhimento" to listOf("arrecadação", "recolhimento", "prazo", "retenção")
    ),
    "Benefícios e serviços previdenciários" to listOf(
        "Aposentadorias e regras de transição" to listOf("aposentadoria", "transição", "ec 103"),
        "Benefícios por incapacidade" to listOf("incapacidade", "auxílio-doença", "auxílio doença", "auxílio-acidente", "auxílio acidente", "invalidez"),
        "Pensão por morte e auxílio-reclusão" to listOf("pensão", "reclusão"),
        "Salário-maternidade e salário-família" to listOf("maternidade", "salário-família", "salário família"),
        "Serviço social e reabilitação profissional" to listOf("serviço social", "reabilitação")
    ),
    "Assistência Social" to listOf(
        "LOAS e Benefício de Prestação Continuada (BPC)" to listOf("loas", "bpc", "prestação continuada", "assistência social", "8.742")
    )
)


private val ethicsTopicGroups = listOf(
    "Fundamentos e conduta" to listOf(
        "Ética e moral" to listOf("ética e moral", "etica e moral", "valores", "cidadania", "conduta ética", "princípios éticos"),
        "Código de Ética · Decreto 1.171/1994" to listOf("código de ética", "codigo de etica", "1.171", "1171", "deontológ"),
        "Deveres do servidor" to listOf("deveres", "probidade", "zelo", "cortesia", "responsabilidade", "eficiência"),
        "Vedações ao servidor" to listOf("vedações", "vedação", "proibições", "favorecimento", "uso indevido", "condutas proibidas")
    ),
    "Gestão e fiscalização da ética" to listOf(
        "Comissões de Ética" to listOf("comissão de ética", "comissões de ética", "censura", "processo ético"),
        "Sistema de Gestão da Ética · Decreto 6.029/2007" to listOf("gestão da ética", "6.029", "6029", "comissão de ética pública", "sistema de ética")
    )
)


@Composable
private fun StudyTimePanel(
    attempts: List<com.inssaprova.app.data.Attempt>,
    bank: Map<Int, com.inssaprova.app.data.Question>
) {
    var days by rememberSaveable { mutableIntStateOf(7) }
    val cutoff = System.currentTimeMillis() - days * 86_400_000L
    val durations = attempts.filter { days == 0 || it.createdAt >= cutoff }.mapNotNull { it.durationMillis }
    val total = durations.sum()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Tempo de estudo", style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(7 to "7 dias", 30 to "30 dias", 0 to "Tudo").forEach { (value, label) ->
                    FilterChip(selected = days == value, onClick = { days = value }, label = { Text(label) })
                }
            }
            Text("Tempo registrado: ${total / 3600000}h ${total / 60000 % 60}min")
            Text(if (durations.isEmpty()) "Tempo médio: sem dados" else "Tempo médio por questão: ${total / durations.size / 1000}s")

            HorizontalDivider()

            Text(
                "Tempo médio por disciplina",
                style = MaterialTheme.typography.titleMedium
            )

            val byDiscipline = remember(attempts, bank, days) {
                attempts.filter {
                    (days == 0 || it.createdAt >= cutoff) &&
                        (it.durationMillis ?: 0L) > 0L
                }.mapNotNull { attempt ->
                    bank[attempt.questionId]?.let { question ->
                        disciplineFor(question.subject) to
                            requireNotNull(attempt.durationMillis)
                    }
                }.groupBy({ it.first }, { it.second })
            }

            Discipline.entries.forEach { discipline ->
                val times = byDiscipline[discipline].orEmpty()
                val seconds = if (times.isEmpty()) 0L
                    else times.sum() / times.size / 1000L

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        discipline.label,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        if (times.isEmpty()) "Sem dados"
                        else "${seconds / 60}m ${seconds % 60}s"
                    )
                }

                if (times.isNotEmpty()) {
                    Text(
                        "${times.size} respostas cronometradas",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Text("${durations.size} respostas cronometradas. Inclui apenas questões de treino respondidas após a atualização.", style = MaterialTheme.typography.bodySmall)
        }
    }
}


@Composable
private fun StudyCenter(
    onFinalStretch: () -> Unit,
    onLegislation: () -> Unit,
    onErrors: () -> Unit,
    onExam: () -> Unit,
    onReview: () -> Unit,
    examAvailable: Boolean,
    reviewAvailable: Boolean
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "Central de Estudos",
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            "Escolha como deseja estudar.",
            style = MaterialTheme.typography.bodyMedium
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HomeShortcut(
                "Mapas mentais · Em breve",
                "network", Modifier.weight(1f), false
            ) {}
            HomeShortcut(
                "Flashcards · Em breve",
                "cards", Modifier.weight(1f), false
            ) {}
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HomeShortcut(
                "Resumos teóricos · Em breve",
                "document", Modifier.weight(1f), false
            ) {}
            HomeShortcut(
                "Legislação",
                "scale", Modifier.weight(1f),
                onClick = onLegislation
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HomeShortcut(
                "Simulados",
                "clipboard", Modifier.weight(1f),
                enabled = examAvailable,
                onClick = onExam
            )
            HomeShortcut(
                "Caderno de erros",
                "error", Modifier.weight(1f),
                onClick = onErrors
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HomeShortcut(
                "Revisão espaçada",
                "refresh", Modifier.weight(1f),
                enabled = reviewAvailable,
                onClick = onReview
            )
            HomeShortcut(
                "Reta final",
                "flag", Modifier.weight(1f),
                onClick = onFinalStretch
            )
        }
    }
}

@Composable
private fun HomeExperienceCard(xp: Int) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = teal, contentColor = Color.White)
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Nível ${1 + xp / 500}", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(studyRank(xp), modifier = Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    RankEmblem(studyRanks.indexOfLast { xp >= it.first })
                }
                Text("$xp XP acumulados")
                LinearProgressIndicator(progress = { (xp % 500) / 500f }, modifier = Modifier.fillMaxWidth(), color = Color(0xFFFCD36B), trackColor = Color.White.copy(alpha = 0.25f))
                Text("${xp % 500}/500 XP · Próximo nível: ${2 + xp / 500}")
                val nextRank = studyRanks.firstOrNull { it.first > xp }
                Text(nextRank?.let { "Próxima patente: ${it.second} · faltam ${it.first - xp} XP" }
                    ?: "Patente máxima conquistada", style = MaterialTheme.typography.bodyMedium)
            }
        }
}


@Composable
private fun ExamDayChecklist() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences("exam_checklist", 0)
    }

    val items = listOf(
        "Documento oficial com foto",
        "Cartão de confirmação da inscrição",
        "Conferir local e horário da prova",
        "Caneta preta de material transparente",
        "Planejar deslocamento",
        "Separar água e lanche, se permitidos",
        "Conferir regras do edital",
        "Organizar horário de descanso"
    )

    val checked = remember {
        mutableStateListOf<Boolean>().apply {
            items.indices.forEach {
                add(prefs.getBoolean("item_$it", false))
            }
        }
    }

    val completed = checked.count { it }

    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "Checklist do dia da prova",
                style = MaterialTheme.typography.titleLarge
            )

            Text("$completed/${items.size} preparativos concluídos")

            LinearProgressIndicator(
                progress = { completed.toFloat() / items.size },
                modifier = Modifier.fillMaxWidth()
            )

            items.forEachIndexed { index, item ->
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = checked[index],
                        onCheckedChange = { value ->
                            checked[index] = value
                            prefs.edit()
                                .putBoolean("item_$index", value)
                                .apply()
                        }
                    )
                    Text(item, modifier = Modifier.weight(1f))
                }
            }

            if (completed == items.size) {
                Text("Todos os preparativos concluídos!")
            }

            OutlinedButton(
                onClick = {
                    checked.indices.forEach { checked[it] = false }
                    prefs.edit().clear().apply()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Reiniciar checklist")
            }

            Text(
                "Confira sempre as exigências do edital vigente.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}


@Composable
private fun HomeGreeting() {
    var hour by remember {
        mutableIntStateOf(java.time.LocalTime.now().hour)
    }
    LaunchedEffect(Unit) {
        while (true) {
            hour = java.time.LocalTime.now().hour
            delay(60000)
        }
    }
    val greeting = when (hour) {
        in 5..11 -> "Bom dia"
        in 12..17 -> "Boa tarde"
        else -> "Boa noite"
    }
    Text(
        "$greeting, estudante!",
        style = MaterialTheme.typography.headlineSmall
    )
}

@Composable
private fun HomeDailyOverview(
    attempts: List<com.inssaprova.app.data.Attempt>,
    goal: Int,
    onPlanning: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences("study_planning", 0)
    }
    var today by remember {
        mutableStateOf(java.time.LocalDate.now())
    }
    LaunchedEffect(Unit) {
        while (true) {
            today = java.time.LocalDate.now()
            delay(30000)
        }
    }
    val answered = remember(attempts, today) {
        attempts.filter {
            java.time.Instant.ofEpochMilli(it.createdAt)
                .atZone(java.time.ZoneId.systemDefault())
                .toLocalDate() == today
        }.distinctBy { it.questionId }.size
    }
    val progress = (answered.toFloat() / goal.coerceAtLeast(1))
        .coerceIn(0f, 1f)
    val date = prefs.getLong("exam_date", 0L)

    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Card(Modifier.weight(1f)) {
            Column(
                Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Meta diária")
                Text("$answered/$goal",
                    style = MaterialTheme.typography.headlineSmall)
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    if (answered >= goal) "Meta concluída!"
                    else "Faltam \${goal - answered} questões",
                    style = MaterialTheme.typography.bodySmall
                )
                Text("\${(progress * 100).toInt()}% concluída")
            }
        }
        Card(
            onClick = onPlanning,
            modifier = Modifier.weight(1f)
        ) {
            Column(
                Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Reta final")
                if (date == 0L) {
                    Text("Definir prova")
                } else {
                    val days = date - today.toEpochDay()
                    Text(
                        when {
                            days > 0 -> "$days dias"
                            days == 0L -> "É hoje!"
                            else -> "Data passada"
                        },
                        style = MaterialTheme.typography.titleLarge
                    )
                }
                Text("Ver planejamento",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun DailyDiscipline(
    disciplines: Map<Discipline, List<com.inssaprova.app.data.Question>>,
    attempts: List<com.inssaprova.app.data.Attempt>,
    onOpen: (Discipline) -> Unit
) {
    val recommendation = remember(disciplines, attempts) {
        val cutoff = System.currentTimeMillis() - 30L * 86400000L
        val latest = attempts.filter { it.createdAt >= cutoff }
            .groupBy { it.questionId }
            .mapValues { (_, rows) ->
                rows.maxWithOrNull(
                    compareBy<com.inssaprova.app.data.Attempt> {
                        it.createdAt
                    }.thenBy { it.id }
                )!!
            }

        val stats = disciplines.map { (discipline, pool) ->
            val answered = pool.mapNotNull { latest[it.id] }
            Triple(discipline, answered.size, answered.count { it.correct })
        }

        stats.filter { it.second >= 10 }
            .minByOrNull { it.third.toFloat() / it.second }
    }

    val discipline = recommendation?.first
        ?: disciplines.keys.firstOrNull {
            it.label.contains("previdenci", ignoreCase = true)
        }
        ?: return

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(
            Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("Disciplina do dia",
                style = MaterialTheme.typography.labelLarge)
            Text(discipline.label,
                style = MaterialTheme.typography.titleLarge)
            Text(
                if (recommendation == null)
                    "Prioridade do concurso. Diagnóstico em avaliação."
                else "Acertos recentes: \${recommendation.third * 100 / recommendation.second}% · \${recommendation.second} questões avaliadas",
                style = MaterialTheme.typography.bodySmall
            )
            Button(
                onClick = { onOpen(discipline) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Estudar agora")
            }
        }
    }
}
