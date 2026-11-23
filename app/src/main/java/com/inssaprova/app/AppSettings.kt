package com.inssaprova.app

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

internal enum class ThemeMode(val label: String) {
    LIGHT("Claro"),
    DARK("Escuro"),
    SYSTEM("Automático");

    companion object {
        fun fromStored(value: String?): ThemeMode = entries.firstOrNull { it.name == value } ?: SYSTEM
    }
}

internal enum class TextSize(val label: String, val scale: Float) {
    STANDARD("Padrão (100%)", 1f),
    LARGE("Grande (125%)", 1.25f),
    EXTRA_LARGE("Muito grande (150%)", 1.5f),
    MAXIMUM("Máximo (200%)", 2f);

    companion object {
        fun fromStored(value: String?): TextSize = entries.firstOrNull { it.name == value } ?: STANDARD
    }
}

internal val textSizeKey = stringPreferencesKey("text_size")
internal val themeModeKey = stringPreferencesKey("theme_mode")
internal val Context.themePreferences by preferencesDataStore(
    name = "theme_settings",
    produceMigrations = { listOf(SharedPreferencesMigration(it, "app_settings", setOf(themeModeKey.name))) },
)

internal fun Context.appSettingsPreferences() = getSharedPreferences("app_settings", Context.MODE_PRIVATE)

@Composable
internal fun AppSettings(
    themeMode: ThemeMode,
    onThemeChange: (ThemeMode) -> Unit,
    textSize: TextSize,
    onTextSizeChange: (TextSize) -> Unit,
) {
    val context = LocalContext.current
    val preferences = remember(context) {
        context.appSettingsPreferences()
    }
    val developerName = remember(preferences) { preferences.getString("developer_name", "").orEmpty() }
    val developerEmail = stringResource(R.string.developer_email)
    val defaultPix = stringResource(R.string.donation_pix)
    val pixKey = remember(preferences, defaultPix) {
        preferences.getString("pix_key", "").orEmpty().ifBlank { defaultPix }
    }

    var showHelp by rememberSaveable { mutableStateOf(false) }
    Text("Configurações", style = MaterialTheme.typography.headlineSmall)
    TextButton(onClick = { showHelp = true }) { Text("Como estudar com o app") }
    if (showHelp) {
        AlertDialog(
            onDismissRequest = { showHelp = false },
            title = { Text("Como estudar com o app") },
            text = {
                Column {
                    Text("Revisar hoje reúne as questões cujo intervalo de estudo já terminou. O intervalo aumenta quando você acerta e volta para um dia quando erra.")
                    Spacer(Modifier.height(8.dp))
                    Text("O Caderno de erros reúne questões que você errou e permite filtrar por matéria, erros pendentes ou pelos últimos sete dias.")
                }
            },
            confirmButton = { TextButton(onClick = { showHelp = false }) { Text("Fechar") } },
        )
    }
    Spacer(Modifier.height(20.dp))
    Text("Aparência", style = MaterialTheme.typography.titleMedium)
    Column(Modifier.selectableGroup()) {
        ThemeMode.entries.forEach { mode ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .selectable(
                        selected = themeMode == mode,
                        onClick = { onThemeChange(mode) },
                        role = Role.RadioButton,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = themeMode == mode, onClick = null)
                Text(mode.label)
            }
        }
    }
    Text("Automático acompanha o tema do Android.", style = MaterialTheme.typography.bodySmall)
    Spacer(Modifier.height(16.dp))
    HorizontalDivider()
    Spacer(Modifier.height(16.dp))
    Text("Tamanho do texto", style = MaterialTheme.typography.titleMedium)
    Text("Aplicado em todo o app, além do tamanho de fonte definido no Android.",
        style = MaterialTheme.typography.bodySmall)
    Column(Modifier.selectableGroup()) {
        TextSize.entries.forEach { size ->
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                    selected = textSize == size,
                    onClick = { onTextSizeChange(size) },
                    role = Role.RadioButton,
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = textSize == size, onClick = null)
                Text(size.label)
            }
        }
    }
    Text("Prévia: estudar um pouco todos os dias ajuda na sua preparação.")
    Spacer(Modifier.height(16.dp))
    HorizontalDivider()
    Spacer(Modifier.height(16.dp))
    Text("Desenvolvedor", style = MaterialTheme.typography.titleMedium)
    if (developerName.isNotBlank()) Text(developerName)
    TextButton(onClick = {
        try {
            context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", developerEmail, null)))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "Abra seu e-mail e escreva para $developerEmail", Toast.LENGTH_LONG).show()
        }
    }) { Text(developerEmail) }

    Spacer(Modifier.height(16.dp))
    HorizontalDivider()
    Spacer(Modifier.height(16.dp))
    Text("Apoie o INSS Aprova", style = MaterialTheme.typography.titleMedium)
    if (pixKey.isBlank()) {
        Text("Chave Pix a definir")
    } else {
        Text("Doação voluntária por Pix")
        SelectionContainer { Text(pixKey) }
        OutlinedButton(onClick = {
            context.getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("Chave Pix", pixKey))
            if (android.os.Build.VERSION.SDK_INT < 33) {
                Toast.makeText(context, "Chave Pix copiada", Toast.LENGTH_SHORT).show()
            }
        }) { Text("Copiar chave Pix") }
    }
}
