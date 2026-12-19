package com.inssaprova.app

import android.graphics.BitmapFactory
import com.inssaprova.app.data.Attempt
import com.inssaprova.app.data.Question
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray

private data class MindMapPage(
    val discipline: String,
    val title: String,
    val asset: String,
    val correction: String,
    val file: String,
)
private data class StudyCard(val id: String, val topic: String, val front: String, val back: String)

internal fun latestMistakes(attempts: List<Attempt>, bank: Map<Int, Question>): List<Question> =
    attempts.sortedByDescending { it.createdAt }.distinctBy { it.questionId }
        .filter { !it.correct || it.confidence in 1..2 }.mapNotNull { bank[it.questionId] }

private fun Question.asReviewCard() = StudyCard(
    "question:$id",
    effectiveTopic(this).orEmpty(),
    prompt + options.joinToString(separator = "\n", prefix = "\n\n"),
    listOfNotNull(
        options.getOrNull(correctIndex)?.let { "Resposta: $it" },
        editorialReview(id)?.decisivePoint ?: explanation,
    ).joinToString("\n\n"),
)

private const val CARD_DAY_MILLIS = 86_400_000L
private const val CARD_RETRY_MILLIS = 600_000L
private val cardReviewIntervals = listOf(1, 3, 7, 14, 30)

@Composable
internal fun StudyMaterials(
    showMaps: Boolean,
    reviewQuestions: List<Question> = emptyList(),
    practicedQuestions: List<Question> = emptyList(),
    correctionQuestion: Question? = null,
    onBack: () -> Unit,
) {
    var subject by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedMap by rememberSaveable { mutableStateOf<String?>(null) }
    val title = if (showMaps) "Mapas mentais" else "Flashcards"
    val handleBack = {
        when {
            selectedMap != null -> selectedMap = null
            correctionQuestion == null && subject != null -> subject = null
            else -> onBack()
        }
    }
    BackHandler(onBack = handleBack)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = handleBack) { Text("Voltar") }
        Text(title, style = MaterialTheme.typography.headlineSmall)
        if (!showMaps && correctionQuestion != null) {
            CardReview(listOf(correctionQuestion.asReviewCard()))
        } else if (subject == null) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!showMaps && reviewQuestions.isNotEmpty()) {
                    item {
                        Card(onClick = { subject = "mistakes" }, modifier = Modifier.fillMaxWidth()) {
                            Text("Erros e acertos instáveis · ${reviewQuestions.size} cartões", Modifier.padding(16.dp))
                        }
                    }
                }
                if (!showMaps && practicedQuestions.isNotEmpty()) {
                    item {
                        Card(onClick = { subject = "practiced" }, modifier = Modifier.fillMaxWidth()) {
                            Text("Das minhas questões · ${practicedQuestions.size}", Modifier.padding(16.dp))
                        }
                    }
                }
                items(knownDisciplines) { discipline ->
                    Card(onClick = { subject = discipline.name }, modifier = Modifier.fillMaxWidth()) {
                        Text(discipline.label, Modifier.padding(16.dp))
                    }
                }
            }
        } else if (subject == "mistakes") {
            val deck = remember(reviewQuestions) { reviewQuestions.map { it.asReviewCard() } }
            CardReview(deck)
        } else if (subject == "practiced") {
            val deck = remember(practicedQuestions) { practicedQuestions.map { it.asReviewCard() } }
            CardReview(deck)
        } else {
            Text(Discipline.valueOf(requireNotNull(subject)).label, style = MaterialTheme.typography.titleMedium)
            if (showMaps) MindMaps(requireNotNull(subject), selectedMap) { selectedMap = it }
            else StudyCards(requireNotNull(subject))
        }
    }
}

@Composable
private fun MindMaps(subject: String, selected: String?, onSelect: (String) -> Unit) {
    val context = LocalContext.current
    var maps by remember(context, subject) { mutableStateOf<List<MindMapPage>?>(null) }
    LaunchedEffect(context, subject) {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val json = JSONArray(context.assets.open("maps/index.json").bufferedReader().use { it.readText() })
                List(json.length()) { index ->
                    val entry = json.getJSONObject(index)
                    val title = entry.getString("title")
                    val label = if (entry.getInt("pages") > 1) "$title · Página ${entry.getInt("page")}" else title
                    MindMapPage(
                        entry.getString("discipline"), label, entry.getString("asset"),
                        entry.optString("correction"),
                        entry.optString("file", entry.getString("asset"))
                    )
                }.filter { it.discipline == subject }
            }.getOrDefault(emptyList())
        }
        maps = result
    }
    val loaded = maps
    val map = loaded?.firstOrNull { it.asset == selected }
    when {
        loaded == null -> CircularProgressIndicator()
        loaded.isEmpty() -> Text("Nenhum mapa disponível nesta matéria.")
        map != null -> MindMapViewer(map)
        else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(loaded, key = { it.asset }) { item ->
                Card(onClick = { onSelect(item.asset) }, modifier = Modifier.fillMaxWidth()) {
                    Text(item.title, Modifier.padding(14.dp))
                }
            }
        }
    }
}

/**
 * Mapas corrigidos na auditoria de 19/12/2026 (erro grave de conteúdo).
 * Quem já tinha um deles no cache precisa baixar de novo: o cache não
 * tinha invalidação e serviria a versão errada para sempre.
 */
internal val correctedMindMaps20261219: Set<String> = setOf(
    "administrativo-11-1.webp",
    "administrativo-12-1.webp",
    "administrativo-13-1.webp",
    "administrativo-15-1.webp",
    "administrativo-16-1.webp",
    "administrativo-19-1.webp",
    "administrativo-22-1.webp",
    "administrativo-24-1.webp",
    "administrativo-25-1.webp",
    "administrativo-26-1.webp",
    "administrativo-27-1.webp",
    "administrativo-28-1.webp",
    "administrativo-29-1.webp",
    "administrativo-33-1.webp",
    "administrativo-34-1.webp",
    "administrativo-35-1.webp",
    "administrativo-36-1.webp",
    "administrativo-37-1.webp",
    "administrativo-38-1.webp",
    "administrativo-39-1.webp",
    "administrativo-41-1.webp",
    "constitucional-12-1.webp",
    "constitucional-16-1.webp",
    "constitucional-18-1.webp",
    "constitucional-3-1.webp",
    "constitucional-4-1.webp",
    "constitucional-8-1.webp",
    "etica-10-1.webp",
    "etica-4-1.webp",
    "etica-5-1.webp",
    "etica-9-1.webp",
    "informatica-12-1.webp",
    "informatica-13-1.webp",
    "informatica-14-1.webp",
    "informatica-16-1.webp",
    "informatica-18-1.webp",
    "informatica-25-1.webp",
    "informatica-27-1.webp",
    "informatica-31-1.webp",
    "informatica-35-1.webp",
    "informatica-36-1.webp",
    "portugues-11-1.webp",
    "portugues-12-1.webp",
    "portugues-13-1.webp",
    "portugues-14-1.webp",
    "portugues-15-1.webp",
    "portugues-16-1.webp",
    "portugues-17-1.webp",
    "portugues-18-1.webp",
    "portugues-19-1.webp",
    "portugues-21-1.webp",
    "portugues-23-1.webp",
    "portugues-25-1.webp",
    "previdenciario-11-1.webp",
    "previdenciario-13-1.webp",
    "previdenciario-14-1.webp",
    "previdenciario-16-1.webp",
    "previdenciario-17-1.webp",
    "previdenciario-18-1.webp",
    "previdenciario-19-1.webp",
    "previdenciario-20-1.webp",
    "previdenciario-21-1.webp",
    "previdenciario-22-1.webp",
    "previdenciario-23-1.webp",
    "previdenciario-25-1.webp",
    "previdenciario-26-1.webp",
    "previdenciario-27-1.webp",
    "previdenciario-29-1.webp",
    "previdenciario-31-1.webp",
    "previdenciario-32-1.webp",
    "previdenciario-33-1.webp",
    "previdenciario-34-1.webp",
    "previdenciario-35-1.webp",
    "previdenciario-37-1.webp",
    "previdenciario-38-1.webp",
    "previdenciario-39-1.webp",
    "previdenciario-41-1.webp",
    "previdenciario-42-1.webp",
    "previdenciario-44-1.webp",
    "previdenciario-45-1.webp",
    "previdenciario-47-1.webp",
    "previdenciario-49-1.webp",
    "previdenciario-5-1.webp",
    "previdenciario-52-1.webp",
    "previdenciario-53-1.webp",
    "previdenciario-55-1.webp",
    "previdenciario-58-1.webp",
    "previdenciario-59-1.webp",
    "previdenciario-60-1.webp",
    "previdenciario-61-1.webp",
    "previdenciario-62-1.webp",
    "previdenciario-67-1.webp",
    "raciocinio_logico-13-1.webp",
    "raciocinio_logico-15-1.webp",
    "raciocinio_logico-17-1.webp",
    "raciocinio_logico-18-1.webp",
    "raciocinio_logico-20-1.webp",
    "raciocinio_logico-23-1.webp",
)
internal const val MIND_MAPS_CACHE_VERSION = 2

/** true se o arquivo em cache é de antes da correção e deve ser rebaixado. */
internal fun mindMapCacheStale(file: String, markerExists: Boolean): Boolean =
    file in correctedMindMaps20261219 && !markerExists

private val mindMapFilePattern = Regex("^[A-Za-z0-9][A-Za-z0-9._-]*\\.webp$")

/** Nome vindo do index.json: só aceita nome simples de arquivo, sem caminho. */
private fun validMindMapFile(file: String): Boolean =
    mindMapFilePattern.matches(file) && ".." !in file

private fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it) }

private fun decodeMindMap(open: () -> java.io.InputStream): androidx.compose.ui.graphics.ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open().use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    val limit = 4096
    while (bounds.outWidth / sample > limit || bounds.outHeight / sample > limit) {
        sample *= 2
    }
    val options = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
    }
    return open().use { BitmapFactory.decodeStream(it, null, options)?.asImageBitmap() }
}

/**
 * Baixa o mapa da coleção mindMaps do Firestore (acesso admin/pago pelas
 * regras), valida tamanho e hash e grava no cache de forma atômica.
 */
private suspend fun downloadMindMap(file: String, cacheFile: File) {
    val id = file.removeSuffix(".webp")
    val document = FirebaseFirestore.getInstance()
        .collection("mindMaps").document(id)
        .get(Source.SERVER).await()
    check(document.exists()) { "Mapa $id não encontrado no servidor." }
    check(document.getString("file") == file) { "Arquivo divergente para o mapa $id." }
    val data = document.getString("data")
        ?: error("Mapa $id sem dados no servidor.")
    val bytes = android.util.Base64.decode(data, android.util.Base64.DEFAULT)
    val expectedBytes = document.getLong("bytes")
    check(expectedBytes == null || expectedBytes == bytes.size.toLong()) {
        "Tamanho divergente para o mapa $id."
    }
    val expectedHash = document.getString("hash")
    check(expectedHash == null || expectedHash.equals(sha256Hex(bytes), ignoreCase = true)) {
        "Hash divergente para o mapa $id."
    }
    val dir = cacheFile.parentFile ?: error("Cache de mapas indisponível.")
    check(dir.exists() || dir.mkdirs()) { "Não foi possível criar o cache de mapas." }
    val temp = File(dir, "$file.tmp")
    temp.outputStream().use { it.write(bytes) }
    if (!temp.renameTo(cacheFile)) {
        cacheFile.delete()
        check(temp.renameTo(cacheFile)) { "Não foi possível gravar o mapa $id no cache." }
    }
}

/**
 * Ordem de leitura: cache local, download do Firestore e, como
 * compatibilidade, o asset embutido se ele ainda existir no APK.
 */
private suspend fun loadMindMapBitmap(
    context: android.content.Context,
    map: MindMapPage,
    onDownloading: () -> Unit,
): androidx.compose.ui.graphics.ImageBitmap? {
    require(validMindMapFile(map.file)) { "Nome de mapa inválido: ${map.file}" }
    val mapsDir = File(context.filesDir, "maps")
    val cacheFile = File(mapsDir, map.file)
    // Marcador da versão do cache: mapa corrigido sem marcador é rebaixado
    // uma vez; depois do download o marcador evita rebaixar de novo.
    val marker = File(File(mapsDir, ".v$MIND_MAPS_CACHE_VERSION"), map.file)
    val stale = mindMapCacheStale(map.file, marker.isFile)
    val cached = if (cacheFile.isFile && cacheFile.length() > 0) {
        decodeMindMap { cacheFile.inputStream() }
    } else null
    if (cached != null && !stale) return cached
    if (cacheFile.isFile && cached == null) cacheFile.delete() // cache corrompido
    try {
        onDownloading()
        downloadMindMap(map.file, cacheFile)
        decodeMindMap { cacheFile.inputStream() }?.let { bitmap ->
            marker.parentFile?.mkdirs()
            runCatching { marker.writeText(MIND_MAPS_CACHE_VERSION.toString()) }
            return bitmap
        }
        cacheFile.delete()
        error("Mapa baixado não pôde ser decodificado.")
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        // Sem rede, a versão antiga em cache ainda é melhor que nada;
        // ela será rebaixada na próxima abertura com conexão.
        if (cached != null) return cached
        // Fallback de compatibilidade: builds antigos traziam o asset no APK.
        runCatching { decodeMindMap { context.assets.open("maps/${map.file}") } }
            .getOrNull()?.let { return it }
        throw e
    }
}

@Composable
private fun MindMapViewer(map: MindMapPage) {
    val context = LocalContext.current
    var bitmap by remember(map.asset) {
        mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    }
    var failed by remember(map.asset) { mutableStateOf(false) }
    var downloading by remember(map.asset) { mutableStateOf(false) }
    var failureMessage by remember(map.asset) {
        mutableStateOf("Não foi possível carregar o mapa.")
    }
    var retry by remember(map.asset) { mutableIntStateOf(0) }
    var fullscreen by rememberSaveable(map.asset) { mutableStateOf(false) }
    var zoom by remember(map.asset) { mutableFloatStateOf(1f) }
    var offset by remember(map.asset) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(map.asset, retry) {
        failed = false
        downloading = false
        bitmap = null

        bitmap = withContext(Dispatchers.IO) {
            try {
                loadMindMapBitmap(context, map) { downloading = true }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("MindMapViewer", "Falha ao carregar mapa", e)
                failureMessage =
                    "Não foi possível baixar o mapa. Verifique sua conexão e tente novamente."
                null
            } catch (e: OutOfMemoryError) {
                android.util.Log.e("MindMapViewer", "Memoria insuficiente", e)
                failureMessage = "Não foi possível carregar o mapa."
                null
            }
        }

        downloading = false
        failed = bitmap == null
    }

    val viewer: @Composable () -> Unit = {
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                map.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )

            if (map.correction.isNotBlank()) {
                Text(
                    map.correction,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    enabled = zoom > 1f,
                    onClick = {
                        zoom = (zoom / 1.5f).coerceAtLeast(1f)
                        offset = Offset.Zero
                    }
                ) {
                    Text(
                        "−",
                        modifier = Modifier.semantics {
                            contentDescription = "Reduzir"
                        },
                        style = MaterialTheme.typography.headlineSmall
                    )
                }

                IconButton(
                    enabled = zoom < 6f,
                    onClick = {
                        zoom = (zoom * 1.5f).coerceAtMost(6f)
                    }
                ) {
                    Text(
                        "+",
                        modifier = Modifier.semantics {
                            contentDescription = "Ampliar"
                        },
                        style = MaterialTheme.typography.headlineSmall
                    )
                }

                IconButton(
                    enabled = zoom > 1f,
                    onClick = {
                        zoom = 1f
                        offset = Offset.Zero
                    }
                ) {
                    Text(
                        "↺",
                        modifier = Modifier.semantics {
                            contentDescription = "Restaurar"
                        },
                        style = MaterialTheme.typography.headlineSmall
                    )
                }

                IconButton(
                    onClick = { fullscreen = !fullscreen }
                ) {
                    Text(
                        if (fullscreen) "×" else "⛶",
                        modifier = Modifier.semantics {
                            contentDescription = if (fullscreen)
                                "Sair da tela cheia" else "Tela cheia"
                        },
                        style = MaterialTheme.typography.headlineSmall
                    )
                }
            }

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
                    .pointerInput(map.asset) {
                        detectTransformGestures { _, pan, factor, _ ->
                            zoom = (zoom * factor).coerceIn(1f, 6f)
                            val maxX = size.width * (zoom - 1f) / 2f
                            val maxY = size.height * (zoom - 1f) / 2f

                            offset = Offset(
                                (offset.x + pan.x).coerceIn(-maxX, maxX),
                                (offset.y + pan.y).coerceIn(-maxY, maxY)
                            )
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                val graphic = bitmap

                when {
                    failed -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(failureMessage)
                        TextButton(onClick = { retry++ }) {
                            Text("Tentar novamente")
                        }
                    }

                    graphic == null -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(if (downloading) "Baixando mapa…" else "Carregando mapa…")
                    }

                    else -> Image(
                        graphic,
                        map.title,
                        Modifier.fillMaxSize().graphicsLayer {
                            scaleX = zoom
                            scaleY = zoom
                            translationX = offset.x
                            translationY = offset.y
                        },
                        contentScale = ContentScale.Fit
                    )
                }
            }
        }
    }

    if (fullscreen) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { fullscreen = false },
            properties = androidx.compose.ui.window.DialogProperties(
                usePlatformDefaultWidth = false
            )
        ) {
            Surface(
                modifier = Modifier.fillMaxSize()
            ) {
                Box(Modifier.padding(8.dp)) {
                    viewer()
                }
            }
        }
    } else {
        viewer()
    }
}

@Composable
private fun StudyCards(subject: String) {
    val context = LocalContext.current
    var cards by remember(context, subject) { mutableStateOf<List<StudyCard>?>(null) }
    LaunchedEffect(context, subject) {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open("flashcards.tsv").bufferedReader().useLines { lines ->
                    lines.mapNotNull { line ->
                        val parts = line.split('|', limit = 4)
                        if (parts.size == 4 && parts[0] == subject) StudyCard("asset:${parts[0]}:${parts[1]}:${parts[2]}", parts[1], parts[2], parts[3])
                        else null
                    }.toList()
                }
            }.getOrDefault(emptyList())
        }
        cards = result
    }
    val deck = cards
    if (deck == null) { CircularProgressIndicator(); return }
    if (deck.isEmpty()) { Text("Nenhum flashcard disponível nesta matéria."); return }
    CardReview(deck)
}

@Composable
private fun CardReview(deck: List<StudyCard>) {
    val context = LocalContext.current
    val preferences = remember(context) {
        context.getSharedPreferences("flashcard_review", android.content.Context.MODE_PRIVATE)
    }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(10_000)
            now = System.currentTimeMillis()
        }
    }
    val due = deck.filter { preferences.getLong("${it.id}:due", 0) <= now }
    val card = due.firstOrNull()
    if (card == null) {
        Text("Revisões em dia")
        Text("Os cartões reaparecem quando chega a próxima revisão.")
        return
    }
    var revealed by rememberSaveable(card.id) { mutableStateOf(false) }

    fun review(remembered: Boolean) {
        val stage = if (remembered) {
            (preferences.getInt("${card.id}:stage", -1) + 1).coerceIn(0, cardReviewIntervals.lastIndex)
        } else -1
        val delay = if (remembered) cardReviewIntervals[stage] * CARD_DAY_MILLIS else CARD_RETRY_MILLIS
        val reviewedAt = System.currentTimeMillis()
        preferences.edit().putInt("${card.id}:stage", stage)
            .putLong("${card.id}:due", reviewedAt + delay).apply()
        revealed = false
        now = reviewedAt
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("${due.size} cartões para revisar agora") }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (card.topic.isNotBlank()) Text(card.topic, style = MaterialTheme.typography.labelLarge)
                    Text(card.front, style = MaterialTheme.typography.titleLarge)
                    if (revealed) {
                        HorizontalDivider()
                        Text(card.back)
                    }
                }
            }
        }
        item {
            if (revealed) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Button(onClick = { review(true) }) { Text("Lembrei") }
                    OutlinedButton(onClick = { review(false) }) { Text("Rever em 10 minutos") }
                }
            } else {
                Button(onClick = { revealed = true }) { Text("Revelar resposta") }
            }
        }
    }
}
