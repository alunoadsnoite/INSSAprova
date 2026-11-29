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
    val todayStart = java.util.Calendar.getInstance().apply {
        set(java.util.Calendar.HOUR_OF_DAY, 0)
        set(java.util.Calendar.MINUTE, 0)
        set(java.util.Calendar.SECOND, 0)
        set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis

    val answered = remember(attempts, todayStart) {
        attempts.filter { it.createdAt >= todayStart }.distinctBy { it.questionId }.size
    }

    val remaining = (goal - answered).coerceAtLeast(0)

    val plan = remember(
        questions, attempts, schedule, remaining
    ) {
        createAdaptiveStudyPlan(
            questions, attempts, schedule,
            remaining, System.currentTimeMillis()
        )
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

                PlanItem("Previdenciário", plan.specific.size)
                PlanItem("Conhecimentos básicos", plan.basic.size)
                PlanItem("Erros e acertos com dúvida", plan.review.size)

                Button(
                    enabled = plan.total > 0,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        onPractice(
                            SessionSource(
                                "Meu plano de estudo",
                                plan.pool,
                                ordered = true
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

