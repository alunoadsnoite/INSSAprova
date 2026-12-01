package com.inssaprova.app

import android.graphics.BitmapFactory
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

private data class MindMapPage(
    val discipline: String,
    val title: String,
    val asset: String,
    val correction: String
)
private data class StudyCard(val topic: String, val front: String, val back: String)

@Composable
internal fun StudyMaterials(showMaps: Boolean, onBack: () -> Unit) {
    var subject by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedMap by rememberSaveable { mutableStateOf<String?>(null) }
    val title = if (showMaps) "Mapas mentais" else "Flashcards"
    val handleBack = {
        when {
            selectedMap != null -> selectedMap = null
            subject != null -> subject = null
            else -> onBack()
        }
    }
    BackHandler(onBack = handleBack)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = handleBack) { Text("Voltar") }
        Text(title, style = MaterialTheme.typography.headlineSmall)
        if (subject == null) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(Discipline.entries) { discipline ->
                    Card(onClick = { subject = discipline.name }, modifier = Modifier.fillMaxWidth()) {
                        Text(discipline.label, Modifier.padding(16.dp))
                    }
                }
            }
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
                        entry.optString("correction")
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

@Composable
private fun MindMapViewer(map: MindMapPage) {
    val context = LocalContext.current
    var bitmap by remember(map.asset) {
        mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    }
    var failed by remember(map.asset) { mutableStateOf(false) }
    var retry by remember(map.asset) { mutableIntStateOf(0) }
    var fullscreen by rememberSaveable(map.asset) { mutableStateOf(false) }
    var zoom by remember(map.asset) { mutableFloatStateOf(1f) }
    var offset by remember(map.asset) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(map.asset, retry) {
        failed = false
        bitmap = null

        bitmap = withContext(Dispatchers.IO) {
            try {
                val path = "maps/${map.asset}"
                val bounds = BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                }

                context.assets.open(path).use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }

                var sample = 1
                val limit = 4096

                while (
                    bounds.outWidth / sample > limit ||
                    bounds.outHeight / sample > limit
                ) {
                    sample *= 2
                }

                val options = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
                }

                context.assets.open(path).use {
                    BitmapFactory.decodeStream(it, null, options)?.asImageBitmap()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("MindMapViewer", "Falha ao carregar mapa", e)
                null
            } catch (e: OutOfMemoryError) {
                android.util.Log.e("MindMapViewer", "Memoria insuficiente", e)
                null
            }
        }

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
                        Text("Não foi possível carregar o mapa.")
                        TextButton(onClick = { retry++ }) {
                            Text("Tentar novamente")
                        }
                    }

                    graphic == null -> CircularProgressIndicator()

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
                        if (parts.size == 4 && parts[0] == subject) StudyCard(parts[1], parts[2], parts[3])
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
    var index by rememberSaveable(subject) { mutableIntStateOf(0) }
    var revealed by rememberSaveable(subject) { mutableStateOf(false) }
    val position = index.coerceIn(deck.indices)
    val card = deck[position]
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Cartão ${position + 1} de ${deck.size}") }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(card.topic, style = MaterialTheme.typography.labelLarge)
                    Text(card.front, style = MaterialTheme.typography.titleLarge)
                    if (revealed) {
                        HorizontalDivider()
                        Text(card.back)
                    }
                }
            }
        }
        item { Button(onClick = { revealed = !revealed }) { Text(if (revealed) "Ocultar resposta" else "Revelar resposta") } }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = position > 0, onClick = { index = position - 1; revealed = false }) { Text("Anterior") }
                OutlinedButton(enabled = position < deck.lastIndex, onClick = { index = position + 1; revealed = false }) { Text("Próximo") }
            }
        }
    }
}
