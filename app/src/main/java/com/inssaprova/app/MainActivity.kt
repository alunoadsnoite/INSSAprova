package com.inssaprova.app

import android.os.Bundle
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.snap
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Balance
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.FindInPage
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.inssaprova.app.ui.StudyViewModel
import com.inssaprova.app.ui.InssBlue
import com.inssaprova.app.ui.InssGreen
import com.inssaprova.app.ui.InssYellow
import com.inssaprova.app.ui.InssDarkColorScheme
import com.inssaprova.app.ui.InssLightColorScheme
import com.inssaprova.app.legislation.LegislationLibrary
import com.inssaprova.app.data.RANDOM_QUESTION_TITLE
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts


class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLog.install(this)
        setContent { CommercialAccessGate { StudyApp() } }
    }
}

@Composable
fun StudyApp(vm: StudyViewModel = viewModel()) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        var firstStart = true
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_START) {
                // initialize() already checked on cold start; foreground returns
                // re-check while the engine still enforces the six-hour window.
                if (firstStart) firstStart = false else vm.checkQuestionBank()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val fontPrefs = remember(context) { context.getSharedPreferences("study_fonts", 0) }
    var appFont by remember { mutableIntStateOf(fontPrefs.getInt("app", 100).coerceIn(85, 150)) }
    var questionFont by remember { mutableIntStateOf(fontPrefs.getInt("question", 100).coerceIn(85, 180)) }
    val systemDensity = androidx.compose.ui.platform.LocalDensity.current
    val effectsPrefs = remember(context) { context.getSharedPreferences("study_effects", android.content.Context.MODE_PRIVATE) }
    var effectsMode by remember { mutableStateOf(effectsPrefs.getString("mode", null)?.takeIf { it in listOf("focus", "balanced", "full") } ?: if (effectsPrefs.getBoolean("animations", true)) "balanced" else "focus") }
    val effectsEnabled = effectsMode != "focus"
    val missionPrefs = remember(context) { context.getSharedPreferences("study_missions", android.content.Context.MODE_PRIVATE) }
    var manualDailyGoal by remember { mutableIntStateOf(missionPrefs.getInt("daily_goal", 10).coerceAtLeast(1)) }
    val planningPrefs = remember(context) { context.getSharedPreferences("study_planning", 0) }
    var planningRevision by remember { mutableIntStateOf(0) }
    var planToday by remember { mutableStateOf(java.time.LocalDate.now()) }
    DisposableEffect(planningPrefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> planningRevision++ }
        planningPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { planningPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    LaunchedEffect(Unit) {
        while (true) { planToday = java.time.LocalDate.now(); delay(30000) }
    }
    val dailyGoal = remember(planningRevision, planToday, manualDailyGoal) {
        val exam = planningPrefs.getLong("exam_date", 0L)
        if (planningPrefs.getBoolean("progressive_goal", false) && exam != 0L) {
            preparationTarget(
                java.time.LocalDate.ofEpochDay(planningPrefs.getLong("plan_start", planToday.toEpochDay())),
                java.time.LocalDate.ofEpochDay(exam), planToday
            ).daily.takeIf { it > 0 } ?: manualDailyGoal
        } else manualDailyGoal
    }
    val themeMode by vm.themeMode.collectAsStateWithLifecycle()
    val darkTheme = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    val questions = catalog.questions
    val schedule by vm.schedule.collectAsStateWithLifecycle()
    val rawAttempts by vm.attempts.collectAsStateWithLifecycle()
    val attempts by vm.studyAttempts.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var browsingDiscipline by rememberSaveable { mutableStateOf<Discipline?>(null) }
    var studyMaterial by rememberSaveable { mutableStateOf<String?>(null) }
    var correctionCardId by rememberSaveable { mutableStateOf<Int?>(null) }
    var theoryFullScreen by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(tab, studyMaterial) {
        if (tab != 6 || studyMaterial != "theory") {
            theoryFullScreen = false
        }
    }
    var searching by rememberSaveable { mutableStateOf(false) }
    var reviewingErrors by rememberSaveable { mutableStateOf(false) }
    var setup by remember { mutableStateOf<SessionSource?>(null) }

    val bank = catalog.byId
    val byDiscipline = catalog.byDiscipline
    val currentDiscipline = browsingDiscipline
    val disciplineQuestions = byDiscipline[currentDiscipline].orEmpty()
    val previousPrevidenciarioTopics = catalog.previousPrevidenciarioTopics
    val authorQuestions = catalog.authorQuestions
    val recentCebraspeQuestions = catalog.recentCebraspeQuestions
    val examQuestions = catalog.examQuestions
    val practicedFlashcards = remember(questions, attempts) { studiedQuestionsForCards(questions, attempts) }

    val snackbarHost = remember { SnackbarHostState() }
    val totalExperience = remember(rawAttempts, bank) { studyExperience(rawAttempts, bank) }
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
            val level = studyLevel(totalExperience)
            rewardMessage = if (level > studyLevel(previous))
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
                    val examPrefs = context.getSharedPreferences("exam_confidence", android.content.Context.MODE_PRIVATE)
                    val confidences = if (examPrefs.getString("run", null) == activeSession.runId) {
                        activeSession.questionIds().indices.mapNotNull { i ->
                            examPrefs.getInt(i.toString(), 0).takeIf { it in 1..3 }?.let { i to it }
                        }.toMap()
                    } else emptyMap()
                    vm.expire(activeSession, confidences)
                    break
                }
                delay(minOf(500, deadline - now))
            }
        }
    }
    BackHandler(tab == 0 && (setup != null || browsingDiscipline != null || reviewingErrors || searching || studyMaterial != null)) {
        when {
            setup != null -> setup = null
            reviewingErrors -> reviewingErrors = false
            searching -> searching = false
            studyMaterial != null -> studyMaterial = null
            else -> browsingDiscipline = null
        }
    }

    BackHandler(tab == 8) { tab = 0 }

    BackHandler(tab == 3 || tab == 4 || tab == 7) {
        tab = 6
    }

    val colors = if (darkTheme) InssDarkColorScheme else InssLightColorScheme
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
                        LinearProgressIndicator(progress = { animated.safeProgress() }, modifier = Modifier.fillMaxWidth())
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
                                    LinearProgressIndicator(progress = { scale.safeProgress() }, modifier = Modifier.fillMaxWidth())
                                }
                                Text(message, style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                    SnackbarHost(snackbarHost)
                }
            },
            topBar = {
                Surface(color = if (darkTheme) MaterialTheme.colorScheme.surfaceContainer else InssBlue) {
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
                if (!theoryFullScreen) NavigationBar {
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
        onClick = { correctionCardId = null; studyMaterial = null; tab = i },
        icon = { StudyLineIcon(symbol, if (tab == i || (i == 6 && tab in listOf(3, 4, 7)) || (i == 0 && tab == 8))
            MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant, description = name) },
                                label = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                        }
                }
            },
        ) { pad ->
            val scroll = key(tab, browsingDiscipline, reviewingErrors, searching, setup?.title, activeSession?.runId, activeSession?.position) {
                rememberScrollState()
            }
            Column(Modifier.fillMaxSize().padding(pad).then(if (tab == 0 && !darkTheme) Modifier.background(Color(0xFFF2F5F8)) else Modifier).then(if (tab == 4 || ((tab == 0 || tab == 6) && studyMaterial != null)) Modifier else Modifier.verticalScroll(scroll)).padding(16.dp)) {
                status?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                when (tab) {
                    0 -> {
                        val source = setup
                        when {
                            source != null -> {
                                EncouragementCard("before")
                                SessionSetup(source, activeSession?.finished == false, { setup = null }, attempts) {
                                    pool, size, minutes, correct, wrong, replace ->
                                if (source.title == RANDOM_QUESTION_TITLE) {
                                    vm.startRandomQuestion(pool, activeSession, replace)
                                } else {
                                    vm.start(source.title, pool, size, minutes, correct, wrong, replace, source.ordered, source.fullExam)
                                }
                                setup = null
                                tab = 1
                            }
                            }
                            searching -> QuestionSearch(questions, { searching = false }) {
                                setup = SessionSource("Busca de questões", listOf(it))
                            }
                            studyMaterial != null -> StudyMaterials(
                                showMaps = studyMaterial == "maps",
                                reviewQuestions = latestMistakes(attempts, bank),
                                practicedQuestions = practicedFlashcards,
                                onBack = { studyMaterial = null }
                            )
                            reviewingErrors -> ErrorNotebook(
                                catalog.notebookQuestions, attempts, schedule, catalog.legacyIdsByQuestion,
                                { reviewingErrors = false },
                            ) { setup = it }
                            currentDiscipline != null -> {
                                TextButton(onClick = { browsingDiscipline = null }) { Text("Voltar às matérias") }
                                Text(currentDiscipline.label, style = MaterialTheme.typography.headlineSmall)
                                Button(onClick = { setup = SessionSource(currentDiscipline.label, disciplineQuestions) }) {
                                    Text("Praticar toda a matéria")
                                }
                                val olderIds = remember(previousPrevidenciarioTopics) {
                                    previousPrevidenciarioTopics.values.flatten().map { it.id }.toSet()
                                }
                                GroupedStudyTopics(currentDiscipline, disciplineQuestions) { title, pool ->
                                    setup = if (currentDiscipline == Discipline.PREVIDENCIARIO) {
                                        val (older, current) = pool.partition { it.id in olderIds }
                                        SessionSource(title, current, previousQuestions = older)
                                    } else {
                                        SessionSource(title, pool)
                                    }
                                }
                            }
                            else -> {
                                AppUpdateBanner()
                                HomeHeader(totalExperience, attempts, dailyGoal) { tab = 7 }
                                val onboardingPrefs = remember(context) {
                                    context.getSharedPreferences("study_onboarding", android.content.Context.MODE_PRIVATE)
                                }
                                var onboardingSeen by remember {
                                    mutableStateOf(onboardingPrefs.getBoolean("seen_v1", false))
                                }
                                if (!onboardingSeen) {
                                    Card(
                                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                        ),
                                    ) {
                                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                                AprovinhoImage(AprovinhoPose.ACENANDO, size = 72.dp)
                                                Text("Comece por aqui", style = MaterialTheme.typography.titleLarge)
                                            }
                                            Text("1. Defina sua meta diária no topo da tela.")
                                            Text("2. Pratique questões e leia a explicação de cada uma.")
                                            Text("3. Revise os erros quando o app chamar — é assim que fixa.")
                                            Button(
                                                onClick = {
                                                    onboardingPrefs.edit().putBoolean("seen_v1", true).apply()
                                                    onboardingSeen = true
                                                },
                                                modifier = Modifier.fillMaxWidth(),
                                            ) { Text("Entendi, vamos estudar") }
                                        }
                                    }
                                }
                                val reviewNow = System.currentTimeMillis()
                                val reviewPool = dueReviewPool(schedule, attempts, bank, reviewNow)
                                val due = reviewPool.size
                                if (due > 0) {
                                    HomeStudyCard(
                                        heading = "Revisão espaçada",
                                        title = "Revisar hoje",
                                        detail = if (due == 1) "1 questão vencida esperando você."
                                            else "$due questões vencidas esperando você.",
                                        action = "Revisar agora · $due",
                                    ) {
                                        setup = SessionSource("Revisão espaçada", reviewPool, ordered = true)
                                    }
                                }
                                val lessonAvailableAt = System.currentTimeMillis() / 60_000 * 60_000
                                val lesson = remember(questions, attempts, schedule, lessonAvailableAt) {
                                    nextGuidedLesson(questions, attempts, schedule, lessonAvailableAt)
                                }
                                if (activeSession?.finished == false) {
                                    val count = activeSession.questionIds().size
                                    val answered = activeSession.answers().count { it != null }
                                    HomeStudyCard(
                                        heading = "Sessão em andamento",
                                        title = activeSession.title.stripGuidedStudyPrefix(),
                                        detail = "$answered de $count respondidas",
                                        action = "Continuar estudando",
                                        progress = if (count > 0) safeProgressFraction(answered, count) else null,
                                    ) { tab = 1 }
                                } else if (lesson != null) {
                                    val count = lesson.questions.size
                                    HomeStudyCard(
                                        heading = "Circuito de Estudo",
                                        mascot = AprovinhoPose.CHAVE_FENDA,
                                        title = lesson.topic,
                                        detail = "${lesson.discipline.label} · ${lesson.reason}",
                                        action = "Começar lição · " + if (count == 1) "1 questão" else "$count questões",
                                    ) {
                                        setup = SessionSource(
                                            guidedStudyPrefix + lesson.topic,
                                            lesson.questions,
                                            ordered = true,
                                            fixedSize = count,
                                        )
                                    }
                                }
                                val today = java.time.LocalDate.now(studyDayZone)
                                val dayQuestion = remember(questions, today) { questionOfTheDay(questions, today) }
                                val dayAnswered = dayQuestion != null && attempts.any {
                                    it.questionId == dayQuestion.id &&
                                        java.time.Instant.ofEpochMilli(it.createdAt)
                                            .atZone(studyDayZone).toLocalDate() == today
                                }
                                if (activeSession?.finished == true) {
                                    TextButton(onClick = { tab = 1 }) { Text("Ver última sessão") }
                                }
                                HomeSectionTitle("Atalhos")
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    HomeShortcut(
                                        if (dayAnswered) "Questão do dia · respondida" else "Questão do dia",
                                        "calendar", Modifier.weight(1f), enabled = dayQuestion != null, accent = InssYellow,
                                    ) { dayQuestion?.let { setup = SessionSource("Questão do dia", listOf(it), fixedSize = 1) } }
                                    HomeShortcut(
                                        "Simulado", "clipboard", Modifier.weight(1f),
                                        enabled = examQuestions.isNotEmpty(), accent = InssBlue,
                                    ) { setup = SessionSource("Modo Cebraspe · Certo ou Errado", examQuestions, exam = true) }
                                    HomeShortcut(
                                        "Simulado personalizado", "settings", Modifier.weight(1f),
                                        enabled = examQuestions.isNotEmpty(), accent = InssGreen,
                                    ) { setup = SessionSource("Simulado personalizado", examQuestions, exam = true) }
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    HomeShortcut("Caderno de erros", "error", Modifier.weight(1f), accent = InssBlue) { tab = 3 }
                                    HomeShortcut("Mapas mentais", "network", Modifier.weight(1f), accent = InssGreen) { studyMaterial = "maps" }
                                    HomeShortcut("Legislação", "scale", Modifier.weight(1f), accent = InssYellow) { tab = 4 }
                                }
                                Spacer(Modifier.height(16.dp))
                                HomeSectionTitle("Materiais de estudo")
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    HomeShortcut("Flashcards", "refresh", Modifier.weight(1f), accent = InssGreen) { studyMaterial = "cards" }
                                    Spacer(Modifier.weight(1f))
                                    Spacer(Modifier.weight(1f))
                                }
                                Spacer(Modifier.height(16.dp))
                                HomeSectionTitle("Prática e planejamento")
                                Spacer(Modifier.height(8.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        HomeShortcut(label = "Praticar questões", symbol = "book", modifier = Modifier.weight(1f), enabled = questions.isNotEmpty(), onClick = { setup = SessionSource("Todas as matérias", questions) })
                                        HomeShortcut(label = "Meu plano de estudo", symbol = "calendar", modifier = Modifier.weight(1f), onClick = { tab = 8 })
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        HomeShortcut("Buscar questões", "search", Modifier.weight(1f), enabled = questions.isNotEmpty(), accent = InssYellow) { searching = true }
                                        Spacer(Modifier.weight(1f))
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            if (activeSession?.finished == false && activeSession.isRandomQuestion) {
                                                tab = 1
                                            } else {
                                                setup = SessionSource(RANDOM_QUESTION_TITLE, questions, fixedSize = 1)
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        enabled = questions.isNotEmpty(),
                                    ) { Text("Questão aleatória") }
                                }
                                EncouragementCard("home")
                                DailyGoalEncouragement(attempts, dailyGoal)
                                Spacer(Modifier.height(8.dp))
                                DailyDiscipline(byDiscipline, attempts) {
                                    browsingDiscipline = it
                                }
                                Spacer(Modifier.height(8.dp))
                                if (questions.isNotEmpty()) {
                                    val total = NumberFormat.getIntegerInstance(Locale.forLanguageTag("pt-BR"))
                                        .format(questions.size)
                                    Text("$total questões offline", style = MaterialTheme.typography.titleMedium)
                                }
                                Text("Aplicativo independente. Sem vínculo com o INSS ou com o Governo Federal.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(12.dp))

                                var showMissions by rememberSaveable { mutableStateOf(false) }
                                OutlinedButton(onClick = { showMissions = !showMissions }, modifier = Modifier.fillMaxWidth()) {
                                    Text(if (showMissions) "Ocultar missões e desafios" else "Missões e desafios · Ver tudo")
                                }
                                if (showMissions) {
                                if (competitiveStart > 0L) {
                                    CompetitivePanel(attempts, competitiveStart,
                                        onPractice = { setup = SessionSource("Desafio competitivo", questions) },
                                        onReview = { tab = 3 })
                                    Spacer(Modifier.height(12.dp))
                                }
                                StudyMissionPanel(rawAttempts, bank, dailyGoal, onPractice = { setup = SessionSource("Missão diária", questions) }, onReview = { tab = 3 })

                                Spacer(Modifier.height(8.dp))

                                }
                                var showCatalog by rememberSaveable { mutableStateOf(false) }
                                OutlinedButton(onClick = { showCatalog = !showCatalog }, modifier = Modifier.fillMaxWidth()) {
                                    Text(if (showCatalog) "Ocultar matérias e simulados" else "Matérias e simulados · Ver tudo")
                                }
                                if (showCatalog) {
                                val basicCount = catalog.basicExamCount
                                OutlinedButton(
                                    enabled = basicCount >= com.inssaprova.app.data.BASIC_ITEMS &&
                                        examQuestions.size - basicCount >= com.inssaprova.app.data.SPECIFIC_ITEMS,
                                    onClick = {
                                        setup = SessionSource("Simulado completo · Técnico do Seguro Social",
                                            examQuestions, exam = true, fullExam = true)
                                    },
                                ) { Text("Simulado completo · 120 itens") }
                                var showUpdates by rememberSaveable { mutableStateOf(false) }
                                OutlinedButton(
                                    onClick = { showUpdates = !showUpdates },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text("Atualizações previdenciárias") }
                                if (showUpdates) {
                                    if (catalog.updatedQuestions.isNotEmpty()) {
                                        TextButton(onClick = {
                                            setup = SessionSource("Treino de atualizações", catalog.updatedQuestions)
                                        }) { Text("Praticar seleção anterior · ${catalog.updatedQuestions.size}") }
                                    }
                                    com.inssaprova.app.ui.previdenciarioUpdates.forEach { update ->
                                        val pool = catalog.updateGroups[update].orEmpty()
                                        OutlinedButton(
                                            enabled = pool.isNotEmpty(),
                                            modifier = Modifier.fillMaxWidth(),
                                            onClick = { setup = SessionSource(update.title, pool) },
                                        ) {
                                            Column {
                                                Text(update.title)
                                                Text(
                                                    "${update.reference} · ${update.priority} · ${pool.size} questões",
                                                    style = MaterialTheme.typography.bodySmall,
                                                )
                                            }
                                        }
                                    }
                                }
                                if (recentCebraspeQuestions.isNotEmpty()) {
                                    OutlinedButton(onClick = {
                                        setup = SessionSource("Cebraspe · Curso de formação 2025–2026", recentCebraspeQuestions)
                                    }) { Text("Cebraspe · Curso de formação 2025–2026") }
                                }
                                Spacer(Modifier.height(12.dp))
                                Text("Matérias", style = MaterialTheme.typography.titleMedium)
                                knownDisciplines.forEach { item ->
                                    val pool = byDiscipline[item].orEmpty()
                                    Card(onClick = { browsingDiscipline = item }, enabled = pool.isNotEmpty(), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            StudyLineIcon(when {
                                                item in listOf(Discipline.PREVIDENCIARIO, Discipline.ADMINISTRATIVO, Discipline.CONSTITUCIONAL) -> "scale"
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
                            onReviewCard = { question ->
                                correctionCardId = question.id
                                studyMaterial = "cards"
                                tab = 6
                            },
                            onNextRandom = { vm.nextRandomQuestion(questions, activeSession) },
                        ) {
                            browsingDiscipline = null
                            reviewingErrors = false
                            searching = false
                            tab = 0
                        }
                        }
                    }
                    2 -> {
                        ConfidenceAnalyticsPanel(questions, attempts)
                        Spacer(Modifier.height(16.dp))
                        ExperiencePanel(rawAttempts, bank, effectsEnabled)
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
                        catalog.notebookQuestions, attempts, schedule, catalog.legacyIdsByQuestion, { tab = 6 }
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
                    6 -> if (studyMaterial == "theory") {
                        TheorySummaries(
                            onBack = {
                                theoryFullScreen = false
                                studyMaterial = null
                            },
                            fullScreen = theoryFullScreen,
                            onFullScreenChange = {
                                theoryFullScreen = it
                            }
                        )
                    } else if (studyMaterial != null) {
                        StudyMaterials(
                            showMaps = studyMaterial == "maps",
                            reviewQuestions = latestMistakes(attempts, bank),
                            practicedQuestions = practicedFlashcards,
                            correctionQuestion = correctionCardId?.let(bank::get),
                            onBack = {
                                studyMaterial = null
                                if (correctionCardId != null) {
                                    correctionCardId = null
                                    tab = 1
                                }
                            }
                        )
                    } else {
                        StudyCenter(
                            onMaps = { studyMaterial = "maps" },
                            onCards = { studyMaterial = "cards" },
                            onTheory = { studyMaterial = "theory" },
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
                                val pool = dueReviewPool(schedule, attempts, bank, now)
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
                        SettingsGroup("Conta e sincronização") {
                            AccountSettings()
                        }
                        Spacer(Modifier.height(12.dp))
                        SettingsGroup("Aparência e acessibilidade") {
                            AppSettings(themeMode, vm::setTheme)
                            HorizontalDivider()
                            Text("Fonte do aplicativo: $appFont%")
                            Slider(value = appFont.toFloat(), onValueChange = { appFont = (it / 5).toInt() * 5; fontPrefs.edit().putInt("app", appFont).apply() }, valueRange = 85f..150f, steps = 12, modifier = Modifier.semantics { contentDescription = "Tamanho da fonte do aplicativo, $appFont por cento" })
                            Text("Minha evolução · Nível ${studyLevel(totalExperience)}")
                            Text("Fonte das questões: $questionFont%")
                            Slider(value = questionFont.toFloat(), onValueChange = { questionFont = (it / 5).toInt() * 5; fontPrefs.edit().putInt("question", questionFont).apply() }, valueRange = 85f..180f, steps = 18, modifier = Modifier.semantics { contentDescription = "Tamanho da fonte das questões, $questionFont por cento" })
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
        manualDailyGoal = goal
        planningPrefs.edit().putBoolean("progressive_goal", false).apply()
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
                            CrashLogSettings()
                            val unknownSubjects = remember(questions) {
                                unknownSubjectCounts(questions.map { it.subject })
                            }
                            if (unknownSubjects.isNotEmpty()) {
                                Text(
                                    "Matérias desconhecidas em quarentena: " +
                                        unknownSubjects.entries.joinToString { "${it.key} (${it.value})" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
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
                    LinearProgressIndicator(progress = { safeProgressFraction(daily.size, goal) }, modifier = Modifier.fillMaxWidth())
                    Text(if (daily.size >= goal) "Concluída" else "Faltam ${goal - daily.size}", style = MaterialTheme.typography.bodySmall)
                }
            }
            Card(Modifier.weight(1f)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Meta semanal", style = MaterialTheme.typography.titleSmall)
                    Text("$activeDays/5 dias", style = MaterialTheme.typography.headlineSmall)
                    LinearProgressIndicator(progress = { safeProgressFraction(activeDays.toFloat(), 5f) }, modifier = Modifier.fillMaxWidth())
                    Text(if (activeDays >= 5) "Concluída" else "Faltam ${5 - activeDays} dias", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Button(onClick = onPractice, modifier = Modifier.fillMaxWidth()) { Text("Praticar questões") }
        OutlinedButton(onClick = onReview, modifier = Modifier.fillMaxWidth()) { Text("Revisar meus erros") }
    }
}


private fun dueReviewPool(
    schedule: Map<Int, Long>,
    attempts: List<com.inssaprova.app.data.Attempt>,
    bank: Map<Int, com.inssaprova.app.data.Question>,
    now: Long,
): List<com.inssaprova.app.data.Question> {
    val latest = attempts.sortedWith(
        compareByDescending<com.inssaprova.app.data.Attempt> { it.createdAt }.thenByDescending { it.id }
    ).distinctBy { it.questionId }.associateBy { it.questionId }
    fun priority(id: Int): Int {
        val attempt = latest[id] ?: return 3
        return when {
            !attempt.correct && attempt.confidence == 3 -> 0
            !attempt.correct -> 1
            attempt.confidence in 1..2 -> 2
            else -> 3
        }
    }
    return schedule.entries.filter { it.value <= now }
        .sortedWith(compareBy<Map.Entry<Int, Long>> { priority(it.key) }.thenBy { it.value })
        .mapNotNull { bank[it.key] }
}

private fun studyExperience(
    attempts: List<com.inssaprova.app.data.Attempt>,
    bank: Map<Int, com.inssaprova.app.data.Question>
): Int =
    attempts.groupBy { it.questionId }.entries.sumOf { (id, rows) ->
        val first = rows.minWithOrNull(compareBy({ it.createdAt }, { it.id }))
        val base = when {
            first?.correct == true -> 10
            rows.any { it.correct } -> 5
            else -> 2
        }
        base * questionXpMultiplier(bank[id])
    } + errorMissionProgress(
        attempts, System.currentTimeMillis(), bank
    ).recoveryXp

@Composable
private fun ExperiencePanel(attempts: List<com.inssaprova.app.data.Attempt>, bank: Map<Int, com.inssaprova.app.data.Question>, effectsEnabled: Boolean) {
    val xp = remember(attempts, bank) { studyExperience(attempts, bank) }
    val level = studyLevel(xp)
    val progress = xp % XP_PER_LEVEL
    val animatedProgress by animateFloatAsState(targetValue = safeProgressFraction(progress, XP_PER_LEVEL), animationSpec = if (effectsEnabled) tween(450) else snap(), label = "XP progress")
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Minha evolução", style = MaterialTheme.typography.titleLarge)
            Text("$xp XP acumulados", style = MaterialTheme.typography.headlineSmall)
            Text("Nível $level · ${studyRank(xp)}", style = MaterialTheme.typography.titleMedium)
            Text("Progresso para o nível ${level + 1}: ${progress * 100 / XP_PER_LEVEL}%")
            LinearProgressIndicator(progress = { animatedProgress.safeProgress() }, modifier = Modifier.fillMaxWidth())
            Text("Faltam ${XP_PER_LEVEL - progress} XP para o próximo nível.")
        }
    }
}

@Composable
private fun GamificationGuide(xp: Int) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
        Text(if (expanded) "Ocultar guia de gamificação" else "Como funciona a gamificação?")
    }
    if (expanded) {
        Text("Ganhe experiência estudando. Questão inédita acertada de primeira vale 10 XP; errar de primeira e acertar depois vale 5 XP; questão ainda não acertada vale 2 XP. Recuperar um erro com três acertos seguidos rende bônus de recuperação. Previdenciário concede XP em dobro. Repetições não geram XP ilimitado e não há perda de XP por erro.")
        Text("A cada $XP_PER_LEVEL XP você sobe um nível. As patentes são marcos de experiência.")
        Text("Sua patente: ${studyRank(xp)}", style = MaterialTheme.typography.titleMedium)
        studyRanks.forEach { (threshold, rank) ->
            val reached = xp >= threshold
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RankEmblem(studyRanks.indexOf(threshold to rank))
                Column(Modifier.weight(1f)) {
                    Text(rank, style = MaterialTheme.typography.titleSmall)
                    Text("Nível ${studyLevel(threshold)} · $threshold XP · " + if (rank == studyRank(xp)) "Atual" else if (reached) "Conquistada" else "Faltam ${threshold - xp} XP", style = MaterialTheme.typography.bodySmall)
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
    var expanded by rememberSaveable(title) {
        mutableStateOf(title == "Sobre")
    }
    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable { expanded = !expanded }
                    .semantics {
                        role = Role.Button
                        contentDescription = title
                        stateDescription = if (expanded) "Expandido" else "Recolhido"
                    },
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Box(
                    modifier = Modifier.size(32.dp),
                    contentAlignment = androidx.compose.ui.Alignment.Center
                ) {
                    Text(
                        if (expanded) "−" else "+",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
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
    Text("Backup offline do histórico, última sessão, favoritos, anotações e preferências. XP, conquistas e revisões são recalculados. O prazo de simulados em andamento continua a contar.")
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
            title = { Text("Restaurar backup?") },
            text = { Text("O arquivo contém ${backup.second} tentativas. O histórico atual e a última sessão serão substituídos. Os favoritos, as anotações e as preferências presentes no arquivo também serão restaurados. Exporte uma cópia atual e finalize qualquer sessão em andamento antes de continuar.") },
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
private fun HomeStudyCard(
    heading: String,
    title: String,
    detail: String,
    action: String,
    progress: Float? = null,
    mascot: AprovinhoPose? = null,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
        colors = CardDefaults.cardColors(containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (mascot != null) AprovinhoImage(mascot, size = 64.dp)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(heading, style = MaterialTheme.typography.labelLarge)
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    Text(detail, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (progress != null) LinearProgressIndicator(progress = { progress.safeProgress() }, modifier = Modifier.fillMaxWidth())
            Button(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(action) }
        }
    }
}

@Composable
private fun HomeShortcut(
    label: String,
    symbol: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    emoji: String? = null,
    accent: Color = InssBlue,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick, enabled = enabled,
        modifier = modifier.heightIn(min = 104.dp).semantics { contentDescription = label },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 14.dp),
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = if (enabled) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(48.dp),
            ) {
                Box(contentAlignment = androidx.compose.ui.Alignment.Center) {
                    if (emoji != null) {
                        Text(emoji, fontSize = 24.sp, modifier = Modifier.clearAndSetSemantics { })
                    } else {
                        StudyLineIcon(
                            symbol,
                            if (!enabled) MaterialTheme.colorScheme.onSurfaceVariant
                            else if (accent == InssYellow) Color(0xFF7A5410) else accent,
                        )
                    }
                }
            }
            Text(
                label, style = MaterialTheme.typography.labelLarge,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HomeSectionTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun RankEmblem(index: Int) {
    val colors = listOf(0xFFA87548, 0xFF168C83, 0xFF4785BD, 0xFF9163B9, 0xFFD18B35, 0xFFD4A017, 0xFFB64061, 0xFF725DD2)
    val rank = index.coerceIn(colors.indices)
    val ink = Color(colors[rank])
    Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp), color = ink.copy(alpha = 0.18f)) {
        androidx.compose.foundation.Canvas(Modifier.size(44.dp).padding(8.dp)) {
            val w = size.width
            val h = size.height
            val path = androidx.compose.ui.graphics.Path().apply {
                if (rank >= 5) {
                    moveTo(w*.08f,h*.22f); lineTo(w*.32f,h*.45f); lineTo(w*.5f,h*.08f)
                    lineTo(w*.68f,h*.45f); lineTo(w*.92f,h*.22f); lineTo(w*.8f,h*.83f); lineTo(w*.2f,h*.83f)
                } else {
                    moveTo(w*.5f,h*.05f); lineTo(w*.92f,h*.2f); lineTo(w*.84f,h*.65f)
                    lineTo(w*.5f,h*.95f); lineTo(w*.16f,h*.65f); lineTo(w*.08f,h*.2f)
                }
                close()
            }
            drawPath(path, ink, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
            if (rank >= 5) {
                repeat(rank - 4) { star ->
                    drawCircle(ink, w * .045f, androidx.compose.ui.geometry.Offset(w * (.35f + .15f * star), h * .66f))
                }
            } else {
                repeat(rank + 1) { i ->
                    drawCircle(ink, w*.045f, androidx.compose.ui.geometry.Offset(w*(.25f + .5f*(i+1)/(rank+2)), h*.43f))
                }
                drawLine(ink, androidx.compose.ui.geometry.Offset(w*.32f,h*.58f), androidx.compose.ui.geometry.Offset(w*.68f,h*.58f), 2.dp.toPx())
            }
        }
    }
}

@Composable
private fun StudyLineIcon(symbol: String, ink: Color, description: String? = null) {
    val vector = when (symbol) {
        "home" -> Icons.Outlined.Home
        "chart" -> Icons.Outlined.BarChart
        "settings" -> Icons.Outlined.Settings
        "scale" -> Icons.Outlined.Balance
        "computer" -> Icons.Outlined.Computer
        "chevron" -> Icons.Outlined.ChevronRight
        "error" -> Icons.Outlined.FindInPage
        "clipboard" -> Icons.AutoMirrored.Outlined.Assignment
        "refresh" -> Icons.Outlined.Replay
        "shuffle" -> Icons.Outlined.Shuffle
        "search" -> Icons.Outlined.Search
        "network" -> Icons.Outlined.School
        "calendar" -> Icons.Outlined.CalendarMonth
        "flag" -> Icons.Outlined.Flag
        "document" -> Icons.Outlined.Description
        else -> Icons.AutoMirrored.Outlined.MenuBook
    }
    Icon(imageVector = vector, contentDescription = description, tint = ink)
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
    var savedTopic by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedTopic = if (selectedDiscipline == null || selectedDiscipline == Discipline.PREVIDENCIARIO.name) {
        unifiedPrevidenciarioTopic(savedTopic) ?: savedTopic
    } else savedTopic
    var topicExpanded by remember { mutableStateOf(false) }
    val discipline = knownDisciplines.firstOrNull { it.name == selectedDiscipline }
    val topics = remember(disciplines, discipline) {
        disciplines.filterKeys { discipline == null || it == discipline }.values.flatten()
            .mapNotNull { it.topic?.trim()?.takeIf(String::isNotEmpty) }
            .distinct()
            .sortedWith(studyTopicComparator(discipline))
    }
    val recent = remember(attempts, period) {
        val cutoff = System.currentTimeMillis() - period * 86_400_000L
        attempts.filter { period == 0 || it.createdAt >= cutoff }
            .groupBy { it.questionId }.mapValues { (_, history) -> history.maxWithOrNull(compareBy<com.inssaprova.app.data.Attempt> { it.createdAt }.thenBy { it.id })!! }
    }
    val stats = remember(disciplines, recent, selectedTopic) {
        knownDisciplines.map { discipline ->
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
                Text(knownDisciplines.firstOrNull { it.name == selectedDiscipline }?.label ?: "Todas as disciplinas")
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(text = { Text("Todas as disciplinas") }, onClick = { selectedDiscipline = null; savedTopic = null; expanded = false })
                knownDisciplines.forEach { discipline ->
                    DropdownMenuItem(text = { Text(discipline.label) }, onClick = { selectedDiscipline = discipline.name; savedTopic = null; expanded = false })
                }
            }
            OutlinedButton(onClick = { topicExpanded = true }, modifier = Modifier.fillMaxWidth()) { Text(selectedTopic ?: "Todos os assuntos") }
            DropdownMenu(expanded = topicExpanded, onDismissRequest = { topicExpanded = false }) {
                DropdownMenuItem(text = { Text("Todos os assuntos") }, onClick = { savedTopic = null; topicExpanded = false })
                topics.forEach { topic -> DropdownMenuItem(text = { Text(topic) }, onClick = { savedTopic = topic; topicExpanded = false }) }
            }
            val filtered = stats.filter { selectedDiscipline == null || it.first.name == selectedDiscipline }
            val answeredTotal = filtered.sumOf { it.second }
            val correctTotal = filtered.sumOf { it.third }
            Text(if (answeredTotal == 0) "Sem respostas no filtro" else "Acertos: ${correctTotal * 100 / answeredTotal}% · $correctTotal/$answeredTotal questões", style = MaterialTheme.typography.titleMedium)
            filtered.forEach { (discipline, count, correct) ->
                Text(discipline.label, style = MaterialTheme.typography.titleSmall)
                if (count == 0) Text("Ainda sem dados", style = MaterialTheme.typography.bodySmall)
                else {
                    val rate = safeProgressFraction(correct, count)
                    LinearProgressIndicator(progress = { rate.safeProgress() }, modifier = Modifier.fillMaxWidth())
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
                        "Precisa melhorar" -> InssYellow
                        "Excelente" -> InssGreen
                        else -> MaterialTheme.colorScheme.primary
                    }

                    LinearProgressIndicator(
                        progress = { safeProgressFraction(accuracy.toFloat(), 100f) },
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
                .groupBy { disciplineFor(it.subject) to it.topic!!.trim() }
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
                val rate = safeProgressFraction(entries.count { it.correct }, entries.size)
                Text("${week.first().takeLast(2)}/${week.first().substring(5,7)} – ${week.last().takeLast(2)}/${week.last().substring(5,7)} · ${entries.size} tentativas")
                if(entries.isNotEmpty()) {
                    LinearProgressIndicator(progress = { rate.safeProgress() }, modifier = Modifier.fillMaxWidth())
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
    var progressive by remember { mutableStateOf(prefs.getBoolean("progressive_goal", false)) }
    var estimated by remember { mutableStateOf(prefs.getBoolean("exam_estimated", true)) }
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
                Text(date.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")) + if (estimated) " · Estimativa, sem confirmação oficial" else " · Data informada pelo usuário")
            } else Text("Defina a data da sua prova.")
            Button(onClick = {
                examDate = today.plusDays(210).toEpochDay()
                progressive = true
                estimated = true
                prefs.edit().putLong("exam_date", examDate)
                    .putLong("plan_start", today.toEpochDay())
                    .putBoolean("exam_estimated", true)
                    .putBoolean("progressive_goal", true).apply()
            }) { Text("Iniciar plano de 210 dias") }
            Text("30 questões/dia por 30 dias; depois 50; nos últimos 60 dias, 60. Total de referência: 10.500 resoluções, incluindo revisões.", style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Meta progressiva", Modifier.weight(1f))
                Switch(checked = progressive, enabled = examDate > today.toEpochDay(), onCheckedChange = {
                    progressive = it
                    val edit = prefs.edit().putBoolean("progressive_goal", it)
                    if (!prefs.contains("plan_start")) edit.putLong("plan_start", today.toEpochDay())
                    edit.apply()
                })
            }
            if (examDate != 0L) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("Data estimada", Modifier.weight(1f))
                    Switch(checked = estimated, onCheckedChange = {
                        estimated = it
                        prefs.edit().putBoolean("exam_estimated", it).apply()
                    })
                }
                if (progressive) {
                    val start = java.time.LocalDate.ofEpochDay(prefs.getLong("plan_start", today.toEpochDay()))
                    val target = preparationTarget(start, java.time.LocalDate.ofEpochDay(examDate), today)
                    Text("Meta de hoje: ${target.daily} questões · Aproximadamente 60% de Previdenciário")
                    Text("Projeção desde o início: ${projectedResolutions(start, java.time.LocalDate.ofEpochDay(examDate))} resoluções")
                }
            }
            Text("Dias perdidos não acumulam carga para amanhã. A meta manual desativa a progressão. O volume não garante classificação.", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val initial = if (examDate == 0L) today else java.time.LocalDate.ofEpochDay(examDate)
                    android.app.DatePickerDialog(context, { _, year, month, day ->
                        examDate = java.time.LocalDate.of(year, month + 1, day).toEpochDay()
                        prefs.edit().putLong("exam_date", examDate).apply()
                    }, initial.year, initial.monthValue - 1, initial.dayOfMonth).show()
                }) { Text("Definir prova") }
                if (examDate != 0L) TextButton(onClick = { examDate = 0L; progressive = false; prefs.edit().remove("exam_date").putBoolean("progressive_goal", false).apply() }) { Text("Limpar") }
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
            LinearProgressIndicator(progress = { safeProgressFraction(score.second.toFloat(), 5f) }, modifier = Modifier.fillMaxWidth())
            Text(if (score.second == 0) "Recupere vidas revisando questões erradas. O estudo normal continua disponível." else "Corrija questões erradas para recuperar vidas.")
            Button(onClick = onPractice, enabled = score.second > 0, modifier = Modifier.fillMaxWidth()) { Text("Praticar desafio") }
            OutlinedButton(onClick = onReview, modifier = Modifier.fillMaxWidth()) { Text("Revisar erros") }
        }
    }
}


@Composable
private fun GroupedStudyTopics(
    discipline: Discipline,
    questions: List<com.inssaprova.app.data.Question>,
    onSelect: (String, List<com.inssaprova.app.data.Question>) -> Unit
) {
    val groups = remember(discipline, questions) {
        questions.groupBy { it.topic ?: it.subject }
            .toSortedMap(studyTopicComparator(discipline))
    }
    Text("Estude por assunto", style = MaterialTheme.typography.titleLarge)
    groups.forEach { (title, pool) ->
        Card(
            onClick = { onSelect(title, pool) },
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
        ) {
            Column(Modifier.padding(14.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text("${pool.size} questões", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}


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

            knownDisciplines.forEach { discipline ->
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
    onMaps: () -> Unit,
    onCards: () -> Unit,
    onTheory: () -> Unit,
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
                "Mapas mentais", "book", Modifier.weight(1f),
                emoji = "🧠", onClick = onMaps
            )
            HomeShortcut(
                "Flashcards", "refresh", Modifier.weight(1f),
                emoji = "🗂️", onClick = onCards
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HomeShortcut(
                "Resumos teóricos",
                "document", Modifier.weight(1f),
                onClick = onTheory
            )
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
                progress = { safeProgressFraction(completed, items.size) },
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
private fun HomeHeader(
    xp: Int,
    attempts: List<com.inssaprova.app.data.Attempt>,
    goal: Int,
    onPlanning: () -> Unit,
) {
    var hour by remember { mutableIntStateOf(java.time.LocalTime.now().hour) }
    var today by remember { mutableStateOf(java.time.LocalDate.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            hour = java.time.LocalTime.now().hour
            today = java.time.LocalDate.now()
            delay(60000)
        }
    }
    val greeting = when (hour) {
        in 5..11 -> "Bom dia"
        in 12..17 -> "Boa tarde"
        else -> "Boa noite"
    }
    val answered = remember(attempts, today) {
        attempts.filter {
            java.time.Instant.ofEpochMilli(it.createdAt)
                .atZone(java.time.ZoneId.systemDefault())
                .toLocalDate() == today
        }.distinctBy { it.questionId }.size
    }
    val progress = safeProgressFraction(answered, goal)
    val context = androidx.compose.ui.platform.LocalContext.current
    val examDate = remember(context) {
        context.getSharedPreferences("study_planning", 0).getLong("exam_date", 0L)
    }
    Box(Modifier.fillMaxWidth()) {
        Surface(
            color = InssBlue, contentColor = Color.White,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 44.dp),
        ) {
            Column(
                Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 64.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("INSS Aprova", style = MaterialTheme.typography.labelLarge, color = InssYellow)
                Text("$greeting, estudante!", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Nível ${studyLevel(xp)} · ${studyRank(xp)} · $xp XP",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        Card(
            onClick = onPlanning,
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                .align(androidx.compose.ui.Alignment.BottomCenter)
                .semantics { contentDescription = "Meta do dia: $answered de $goal questões. Ver planejamento" },
        ) {
            Row(
                Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
              Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    Text("Meta do dia", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "$answered/$goal",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (answered >= goal) InssGreen else InssBlue,
                    )
                }
                LinearProgressIndicator(
                    progress = { progress.safeProgress() },
                    modifier = Modifier.fillMaxWidth(),
                    color = InssGreen,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
                Text(
                    if (answered >= goal) "Meta concluída! Toque para ver o planejamento."
                    else "Faltam ${goal - answered} questões · ${(progress * 100).toInt()}% concluída",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (examDate != 0L) {
                    val days = examDate - today.toEpochDay()
                    Text(
                        when {
                            days > 0 -> "Prova em $days dias"
                            days == 0L -> "A prova é hoje!"
                            else -> "Data da prova já passou"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
              }
              AprovinhoImage(
                if (answered >= goal) AprovinhoPose.TROFEU else AprovinhoPose.APONTANDO,
                size = 64.dp,
              )
            }
        }
    }
    Spacer(Modifier.height(16.dp))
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
                else "Acertos recentes: ${recommendation.third * 100 / recommendation.second}% · ${recommendation.second} questões avaliadas",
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
