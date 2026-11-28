package com.inssaprova.app

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import java.io.File

@Composable
internal fun TheoryPdfViewer(
    file: File,
    fullScreen: Boolean = false,
    onFullScreenChange: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences("theory_progress", 0)
    }

    val key = file.absolutePath

    var page by remember(key) {
        mutableIntStateOf(prefs.getInt(key, 0))
    }
    var total by remember(key) {
        mutableIntStateOf(0)
    }
    var bitmap by remember(key, page) {
        mutableStateOf<Bitmap?>(null)
    }
    var error by remember(key, page) {
        mutableStateOf<String?>(null)
    }
    var zoom by remember(key, page) {
        mutableFloatStateOf(1f)
    }
    var offset by remember(key, page) {
        mutableStateOf(Offset.Zero)
    }
    var jump by remember {
        mutableStateOf(false)
    }
    var destination by remember {
        mutableStateOf("")
    }

    LaunchedEffect(key, page) {
        try {
            val result = withContext(Dispatchers.IO) {
                val descriptor = ParcelFileDescriptor.open(
                    file,
                    ParcelFileDescriptor.MODE_READ_ONLY
                )

                val renderer = try {
                    PdfRenderer(descriptor)
                } catch (e: Exception) {
                    descriptor.close()
                    throw e
                }

                renderer.use {
                    val count = it.pageCount
                    require(count > 0)

                    val index = page.coerceIn(0, count - 1)

                    it.openPage(index).use { pdfPage ->
                        val factor = 1800f /
                            maxOf(pdfPage.width, pdfPage.height)

                        val image = Bitmap.createBitmap(
                            (pdfPage.width * factor)
                                .toInt().coerceAtLeast(1),
                            (pdfPage.height * factor)
                                .toInt().coerceAtLeast(1),
                            Bitmap.Config.ARGB_8888
                        )

                        image.eraseColor(android.graphics.Color.WHITE)

                        pdfPage.render(
                            image, null, null,
                            PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                        )

                        Triple(count, index, image)
                    }
                }
            }

            total = result.first
            bitmap = result.third
            if (page != result.second) {
                page = result.second
            }
            prefs.edit().putInt(key, result.second).apply()

        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = "Não foi possível abrir a página: ${e.localizedMessage}"
        }
    }

    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!fullScreen) {
                Text(
                    file.nameWithoutExtension,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium
                )
            } else {
                Spacer(Modifier.weight(1f))
            }

            TextButton(
                onClick = {
                    onFullScreenChange(!fullScreen)
                }
            ) {
                Text(
                    if (fullScreen) "Sair da tela cheia"
                    else "Tela cheia"
                )
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                enabled = page > 0,
                onClick = { page-- }
            ) {
                Text("Anterior")
            }

            TextButton(
                enabled = total > 0,
                onClick = {
                    destination = (page + 1).toString()
                    jump = true
                }
            ) {
                Text("${page + 1} / $total")
            }

            TextButton(
                enabled = page + 1 < total,
                onClick = { page++ }
            ) {
                Text("Próxima")
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            TextButton(onClick = {
                zoom = (zoom - 0.25f).coerceAtLeast(1f)
                if (zoom == 1f) offset = Offset.Zero
            }) {
                Text("Zoom −")
            }

            TextButton(onClick = {
                zoom = 1f
                offset = Offset.Zero
            }) {
                Text("${(zoom * 100).toInt()}%")
            }

            TextButton(onClick = {
                zoom = (zoom + 0.25f).coerceAtMost(5f)
            }) {
                Text("Zoom +")
            }
        }

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds(),
            contentAlignment = Alignment.Center
        ) {
            val image = bitmap
            val failure = error

            when {
                failure != null -> Text(failure)
                image == null -> CircularProgressIndicator()
                else -> Image(
                    bitmap = image.asImageBitmap(),
                    contentDescription = "Página ${page + 1}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(key, page) {
                            detectTransformGestures { _, pan, scale, _ ->
                                zoom = (zoom * scale).coerceIn(1f, 5f)
                                offset = if (zoom > 1f) {
                                    val limitX = size.width * (zoom - 1f) / 2
                                    val limitY = size.height * (zoom - 1f) / 2
                                    Offset(
                                        (offset.x + pan.x).coerceIn(-limitX, limitX),
                                        (offset.y + pan.y).coerceIn(-limitY, limitY)
                                    )
                                } else Offset.Zero
                            }
                        }
                        .graphicsLayer {
                            scaleX = zoom
                            scaleY = zoom
                            translationX = offset.x
                            translationY = offset.y
                        }
                )
            }
        }
    }

    if (jump) {
        AlertDialog(
            onDismissRequest = { jump = false },
            title = { Text("Ir para página") },
            text = {
                OutlinedTextField(
                    value = destination,
                    onValueChange = {
                        destination = it.filter(Char::isDigit)
                    },
                    label = { Text("Página de 1 a $total") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    enabled = destination.toIntOrNull()
                        ?.let { it in 1..total } == true,
                    onClick = {
                        page = destination.toInt() - 1
                        jump = false
                    }
                ) {
                    Text("Ir")
                }
            },
            dismissButton = {
                TextButton(onClick = { jump = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}
