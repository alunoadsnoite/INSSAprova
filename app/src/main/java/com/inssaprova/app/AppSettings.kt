package com.inssaprova.app

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

internal enum class ThemeMode(val label: String) {
    LIGHT("Claro"),
    DARK("Escuro"),
    SYSTEM("Automático");

    companion object {
        fun fromStored(value: String?): ThemeMode = entries.firstOrNull { it.name == value } ?: SYSTEM
    }
}

internal fun Context.appSettingsPreferences() = getSharedPreferences("app_settings", Context.MODE_PRIVATE)

@Composable
internal fun AppSettings(themeMode: ThemeMode, onThemeChange: (ThemeMode) -> Unit) {
    val context = LocalContext.current
    val preferences = remember(context) {
        context.appSettingsPreferences()
    }
    var developerName by remember { mutableStateOf(preferences.getString("developer_name", "").orEmpty()) }
    val developerEmail = stringResource(R.string.developer_email)
    val defaultPix = stringResource(R.string.donation_pix)
    var pixKey by remember { mutableStateOf(preferences.getString("pix_key", "").orEmpty().ifBlank { defaultPix }) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var draftName by rememberSaveable { mutableStateOf("") }
    var draftKey by rememberSaveable { mutableStateOf("") }

    Text("Configurações", style = MaterialTheme.typography.headlineSmall)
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

    Spacer(Modifier.height(16.dp))
    if (editing) {
        OutlinedTextField(
            value = draftName,
            onValueChange = { draftName = it },
            label = { Text("Nome do desenvolvedor") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = draftKey,
            onValueChange = { draftKey = it },
            label = { Text("Chave Pix para doações") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Button(onClick = {
            developerName = draftName.trim()
            pixKey = draftKey.trim().ifBlank { defaultPix }
            preferences.edit()
                .putString("developer_name", developerName)
                .putString("pix_key", pixKey)
                .apply()
            editing = false
        }) { Text("Salvar dados") }
        TextButton(onClick = { editing = false }) { Text("Cancelar") }
    } else {
        TextButton(onClick = {
            draftName = developerName
            draftKey = pixKey
            editing = true
        }) { Text("Editar nome e chave Pix") }
    }
}
