package com.inssaprova.app

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Registro local de crash (alternativa segura ao Crashlytics: o plugin do
 * Crashlytics exigiria novo segredo/artefato no CI e pode quebrar o build
 * release; aqui nada sai do aparelho sem o usuário compartilhar).
 */
internal object CrashLog {
    private fun file(context: Context) = File(File(context.filesDir, "crash"), "last-crash.txt")

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                val version = runCatching {
                    app.packageManager.getPackageInfo(app.packageName, 0).versionName
                }.getOrNull() ?: "?"
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date())
                file(app).apply { parentFile?.mkdirs() }
                    .writeText("INSSAprova $version · $stamp · thread ${thread.name}\n$trace")
            }
            previous?.uncaughtException(thread, error)
        }
    }

    fun read(context: Context): String? =
        file(context).takeIf { it.isFile }?.runCatching { readText() }?.getOrNull()

    fun clear(context: Context) { runCatching { file(context).delete() } }
}

@Composable
internal fun CrashLogSettings() {
    val context = LocalContext.current
    var report by remember(context) { mutableStateOf(CrashLog.read(context)) }
    if (report == null) {
        Text("Nenhum erro registrado neste aparelho.", style = MaterialTheme.typography.bodySmall)
        return
    }
    Text("Há um relatório de erro salvo neste aparelho. Você pode compartilhá-lo com o desenvolvedor.",
        style = MaterialTheme.typography.bodySmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "INSSAprova · relatório de erro")
                putExtra(Intent.EXTRA_TEXT, report)
            }
            runCatching { context.startActivity(Intent.createChooser(send, "Compartilhar relatório")) }
        }) { Text("Compartilhar relatório") }
        TextButton(onClick = { CrashLog.clear(context); report = null }) { Text("Apagar") }
    }
}
