package com.inssaprova.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

internal data class AppRelease(val version: String, val downloadUrl: String)

/** Compara versões semânticas simples ("3.3.0-beta.1" > "3.2.0-beta.2"). */
internal fun compareVersions(a: String, b: String): Int {
    fun parts(v: String): Pair<List<Int>, List<String>> {
        val clean = v.trim().removePrefix("v")
        val core = clean.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val pre = clean.substringAfter('-', "").split('.').filter { it.isNotEmpty() }
        return core to pre
    }
    val (coreA, preA) = parts(a); val (coreB, preB) = parts(b)
    for (i in 0 until maxOf(coreA.size, coreB.size)) {
        val d = (coreA.getOrElse(i) { 0 }).compareTo(coreB.getOrElse(i) { 0 })
        if (d != 0) return d
    }
    if (preA.isEmpty() && preB.isEmpty()) return 0
    if (preA.isEmpty()) return 1
    if (preB.isEmpty()) return -1
    for (i in 0 until maxOf(preA.size, preB.size)) {
        val x = preA.getOrNull(i) ?: return -1
        val y = preB.getOrNull(i) ?: return 1
        val xi = x.toIntOrNull(); val yi = y.toIntOrNull()
        val d = if (xi != null && yi != null) xi.compareTo(yi) else x.compareTo(y)
        if (d != 0) return d
    }
    return 0
}

/** Aceita objeto único ou lista de releases (betas são pré-releases, fora de /latest). */
internal fun parseLatestRelease(json: String): AppRelease? = runCatching {
    val trimmed = json.trim()
    if (trimmed.startsWith("[")) {
        val array = JSONArray(trimmed)
        return@runCatching (0 until array.length())
            .map { array.getJSONObject(it) }
            .filterNot { it.optBoolean("draft") }
            .mapNotNull { parseReleaseObject(it) }
            .maxWithOrNull { a, b -> compareVersions(a.version, b.version) }
    }
    parseReleaseObject(JSONObject(trimmed))
}.getOrNull()

private fun parseReleaseObject(root: JSONObject): AppRelease? = runCatching {
    val tag = root.optString("tag_name").takeIf { it.isNotBlank() } ?: return null
    val assets = root.optJSONArray("assets")
    var apk: String? = null
    if (assets != null) for (i in 0 until assets.length()) {
        val asset = assets.getJSONObject(i)
        if (asset.optString("name").endsWith(".apk", ignoreCase = true)) {
            apk = asset.optString("browser_download_url").takeIf { it.isNotBlank() }
            if (apk != null) break
        }
    }
    AppRelease(tag.removePrefix("v"), apk ?: root.optString("html_url").takeIf { it.isNotBlank() } ?: return null)
}.getOrNull()

private const val UPDATE_PREFS = "app_update"
private const val UPDATE_THROTTLE_MILLIS = 24 * 60 * 60 * 1000L

internal fun shouldCheckUpdate(lastCheck: Long, now: Long): Boolean =
    now - lastCheck >= UPDATE_THROTTLE_MILLIS

private suspend fun fetchLatestRelease(): AppRelease? = withContext(Dispatchers.IO) {
    runCatching {
        val conn = URL("https://api.github.com/repos/alunoadsnoite/INSSAprova/releases?per_page=10")
            .openConnection() as HttpURLConnection
        conn.connectTimeout = 8_000; conn.readTimeout = 8_000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "INSSAprova-Android")
        try {
            if (conn.responseCode != 200) null
            else parseLatestRelease(conn.inputStream.bufferedReader().readText())
        } finally { conn.disconnect() }
    }.getOrNull()
}

/** Aviso de nova versão do APK (distribuição fora da Play Store), no máximo 1x/dia. */
@Composable
internal fun AppUpdateBanner() {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences(UPDATE_PREFS, Context.MODE_PRIVATE) }
    var release by remember { mutableStateOf<AppRelease?>(null) }
    LaunchedEffect(Unit) {
        val now = System.currentTimeMillis()
        val cachedVersion = prefs.getString("version", null)
        val cachedUrl = prefs.getString("url", null)
        if (cachedVersion != null && cachedUrl != null) release = AppRelease(cachedVersion, cachedUrl)
        if (shouldCheckUpdate(prefs.getLong("last_check", 0L), now)) {
            prefs.edit().putLong("last_check", now).apply()
            fetchLatestRelease()?.let {
                prefs.edit().putString("version", it.version).putString("url", it.downloadUrl).apply()
                release = it
            }
        }
    }
    val current = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: return
    }
    var dismissed by remember(release?.version) { mutableStateOf(false) }
    val found = release ?: return
    if (compareVersions(found.version, current) <= 0) return
    if (prefs.getString("dismissed", null) == found.version) return
    if (dismissed) return
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Nova versão disponível: ${found.version}", style = MaterialTheme.typography.titleMedium)
            Text("Você está na $current. Baixe o APK novo e instale por cima, sem desinstalar.",
                style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(found.downloadUrl)))
                    }
                }) { Text("Baixar APK") }
                TextButton(onClick = {
                    prefs.edit().putString("dismissed", found.version).apply(); dismissed = true
                }) { Text("Depois") }
            }
        }
    }
}
