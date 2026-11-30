package com.inssaprova.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.inssaprova.app.data.Question
import com.inssaprova.app.data.Attempt

@Composable
internal fun AdaptiveStudyPlanCard(
    questions: List<Question>,
    attempts: List<Attempt>,
    schedule: Map<Int, Long>,
    goal: Int,
    onPractice: (SessionSource) -> Unit
) {
    var refreshTime by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(30_000)
            refreshTime = System.currentTimeMillis()
        }
    }
    val now = maxOf(refreshTime, remember(attempts) { System.currentTimeMillis() })
    val zone = java.time.ZoneId.systemDefault()
    val todayStart = java.time.Instant.ofEpochMilli(now).atZone(zone)
        .toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
    val answered = remember(attempts, todayStart, now) {
        attempts.asSequence().filter { it.createdAt in todayStart..now }
            .map { it.questionId }.distinct().count()
    }
    val remaining = (goal - answered).coerceAtLeast(0)
    val plan = remember(questions, attempts, schedule, remaining.coerceAtMost(40), now, todayStart) {
        createAdaptiveStudyPlan(questions, attempts, schedule, remaining.coerceAtMost(40), now, todayStart)
    }

    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "Meu plano de estudo",
                style = MaterialTheme.typography.titleLarge
            )

            Text("$answered / $goal questões hoje")

            LinearProgressIndicator(
                progress = {
                    (answered.toFloat() / goal.coerceAtLeast(1))
                        .coerceIn(0f, 1f)
                },
                modifier = Modifier.fillMaxWidth()
            )

            if (remaining == 0) {
                Text("Plano diário concluído!")
            } else {
                Text("Faltam $remaining questões")
                if (remaining > 40) Text("Cada sessão inclui até 40 questões.")

                PlanItem("Previdenciário", plan.specific.size)
                PlanItem("Conhecimentos básicos", plan.basic.size)
                PlanItem("Revisões prioritárias", plan.review.size)
                if (plan.dueCount > 0) Text("${plan.dueCount} revisões vencidas na fila")
                if (plan.confidentErrorCount > 0) Text("${plan.confidentErrorCount} erros com alta confiança na fila")
                if (plan.specific.isNotEmpty() || plan.basic.isNotEmpty()) {
                    Text(
                        "Assuntos recorrentes nas provas de 2012, 2016 e 2022 recebem prioridade junto com seu desempenho.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (plan.total == 0) Text("Sem outras questões disponíveis para hoje.")

                Button(
                    enabled = plan.total > 0,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        onPractice(
                            SessionSource(
                                "Meu plano de estudo",
                                plan.pool,
                                ordered = true,
                                fixedSize = plan.total,
                            )
                        )
                    }
                ) {
                    Text("Iniciar plano de hoje")
                }
            }
        }
    }
}

@Composable
private fun PlanItem(label: String, count: Int) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label)
        Text(
            "$count",
            style = MaterialTheme.typography.titleMedium
        )
    }
}
