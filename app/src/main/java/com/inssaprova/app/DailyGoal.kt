package com.inssaprova.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
internal fun DailyGoalCard(answered: Int, goal: Int) {
    Card(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "Meta diária",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                "$answered / $goal questões",
                style = MaterialTheme.typography.headlineSmall
            )
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = {
                    (answered.toFloat() / goal).coerceIn(0f, 1f)
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (answered >= goal)
                    "Meta diária concluída!"
                else
                    "Faltam ${goal - answered} questões"
            )
        }
    }
}

@Composable
internal fun DailyGoalSettings(
    goal: Int,
    onSave: (Int) -> Unit
) {
    var value by rememberSaveable(goal) {
        mutableStateOf(goal.toString())
    }
    val number = value.toIntOrNull()

    Text(
        "Meta diária de questões",
        style = MaterialTheme.typography.titleMedium
    )

    OutlinedTextField(
        value = value,
        onValueChange = { value = it.filter(Char::isDigit) },
        label = { Text("Questões por dia") },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number
        ),
        singleLine = true,
        isError = number == null || number <= 0,
        modifier = Modifier.fillMaxWidth()
    )

    Button(
        enabled = number != null && number > 0,
        onClick = { number?.let(onSave) }
    ) {
        Text("Salvar meta")
    }

    HorizontalDivider(
        Modifier.padding(vertical = 16.dp)
    )
}

@Composable
internal fun LegislationScreen() {
    com.inssaprova.app.legislation.LegislationLibrary()
}
