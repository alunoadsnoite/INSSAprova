package com.inssaprova.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.inssaprova.app.data.Attempt
import com.inssaprova.app.data.Question

@Composable
internal fun ConfidenceAnalyticsPanel(
    questions: List<Question>,
    attempts: List<Attempt>
) {
    val statistics = remember(questions, attempts) {
        val ids = questions.map { it.id }.toHashSet()
        confidenceStatistics(
            attempts.filter { it.questionId in ids }
        )
    }

    val disciplines = remember(questions, attempts) {
        confidenceByDiscipline(questions, attempts)
    }

    var expanded by remember { mutableStateOf(false) }

    Card(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "Diagnóstico de aprendizagem",
                style = MaterialTheme.typography.titleLarge
            )

            if (statistics.total == 0) {
                Text("Responda questões para gerar seu diagnóstico.")
            } else {
                Text(
                    "${statistics.total} questões distintas avaliadas",
                    style = MaterialTheme.typography.bodySmall
                )

                Text(
                    "Confiança informada: ${statistics.informed} de ${statistics.total}"
                )

                ConfidenceMetric(
                    "Acertos com certeza",
                    statistics.certainCorrect,
                    statistics
                )

                ConfidenceMetric(
                    "Falsa certeza",
                    statistics.falseCertainty,
                    statistics
                )

                ConfidenceMetric(
                    "Acertos com dúvida",
                    statistics.doubtfulCorrect,
                    statistics
                )

                ConfidenceMetric(
                    "Acertos por chute",
                    statistics.guessedCorrect,
                    statistics
                )

                ConfidenceMetric(
                    "Outros erros com confiança informada",
                    statistics.otherErrors,
                    statistics
                )

                ConfidenceMetric(
                    "Confiança não informada",
                    statistics.unknownConfidence,
                    statistics
                )

                HorizontalDivider()

                Text(
                    "Domínio estimado: ${statistics.mastery ?: 0}%",
                    style = MaterialTheme.typography.titleMedium
                )

                LinearProgressIndicator(
                    progress = {
                        safeProgressFraction((statistics.mastery ?: 0).toFloat(), 100f)
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    if (statistics.reliable)
                        "Estimativa baseada no desempenho e na confiança."
                    else
                        "Estimativa preliminar. Informe a confiança em mais respostas.",
                    style = MaterialTheme.typography.bodySmall
                )

                OutlinedButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (expanded) "Ocultar disciplinas"
                        else "Ver domínio por disciplina"
                    )
                }

                if (expanded) {
                    disciplines.forEach { item ->
                        val stats = item.statistics

                        HorizontalDivider()

                        Text(
                            item.discipline.label,
                            style = MaterialTheme.typography.titleMedium
                        )

                        if (stats.total == 0) {
                            Text("Ainda não estudado")
                        } else {
                            Text(
                                "Domínio estimado: ${stats.mastery}%"
                            )

                            LinearProgressIndicator(
                                progress = {
                                    safeProgressFraction((stats.mastery ?: 0).toFloat(), 100f)
                                },
                                modifier = Modifier.fillMaxWidth()
                            )

                            Text(
                                "${stats.total} questões avaliadas",
                                style = MaterialTheme.typography.bodySmall
                            )

                            Text(
                                "Falsa certeza: ${stats.falseCertainty} · " +
                                "Chutes corretos: ${stats.guessedCorrect}",
                                style = MaterialTheme.typography.bodySmall
                            )

                            if (!stats.reliable) {
                                Text(
                                    "Amostra insuficiente de respostas com confiança.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()

                Text(
                    "Orientação de estudo",
                    style = MaterialTheme.typography.titleMedium
                )

                Text(
                    when {
                        statistics.falseCertainty > 0 ->
                            "Priorize os erros cometidos com certeza. Revise os conceitos antes de refazer as questões."

                        statistics.guessedCorrect > 0 ->
                            "Revise os acertos por chute para consolidar o conhecimento."

                        statistics.doubtfulCorrect > 0 ->
                            "Reforce os conteúdos respondidos com dúvida."

                        statistics.informed < 5 ->
                            "Informe sua confiança nas próximas respostas para melhorar o diagnóstico."

                        statistics.otherErrors > 0 ->
                            "Revise os conteúdos das questões incorretas."

                        else ->
                            "Continue estudando e realizando revisões periódicas."
                    }
                )
            }
        }
    }
}

@Composable
private fun ConfidenceMetric(
    label: String,
    count: Int,
    statistics: ConfidenceStatistics
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f)
        )

        Text(
            "$count (${statistics.percentage(count)}%)",
            style = MaterialTheme.typography.labelLarge
        )
    }
}
