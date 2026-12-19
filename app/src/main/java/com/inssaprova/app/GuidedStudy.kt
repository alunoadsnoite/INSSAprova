package com.inssaprova.app

import com.inssaprova.app.data.Attempt
import com.inssaprova.app.data.Question

/** Nome atual, igual ao site: Circuito de Estudo (não "trilha"/"ilhas"). */
internal const val guidedStudyPrefix = "Circuito de Estudo · "

/** Prefixo gravado em sessões criadas até a 3.3.0-beta.7; só para reconhecer. */
internal const val legacyGuidedStudyPrefix = "Trilha de estudo · "

internal fun String.isGuidedStudyTitle(): Boolean =
    startsWith(guidedStudyPrefix) || startsWith(legacyGuidedStudyPrefix)

internal fun String.stripGuidedStudyPrefix(): String =
    removePrefix(guidedStudyPrefix).removePrefix(legacyGuidedStudyPrefix)

/** Título exibido sempre com o nome atual, mesmo em sessão antiga. */
internal fun String.guidedStudyDisplayTitle(): String =
    if (isGuidedStudyTitle()) guidedStudyPrefix + stripGuidedStudyPrefix() else this

internal data class GuidedLesson(
    val discipline: Discipline,
    val topic: String,
    val reason: String,
    val questions: List<Question>,
)

private fun Question.lessonTopic(discipline: Discipline): String =
    effectiveTopic(this)?.takeIf { it.isNotBlank() && it !in genericTopics }
        ?: previdenciarioTopic(subject)?.takeIf { discipline == Discipline.PREVIDENCIARIO }
        ?: effectiveTopic(this)?.takeIf { it.isNotBlank() }
        ?: generalTopic

private val latestStudyAttempts = compareByDescending<Attempt> { it.createdAt }.thenByDescending { it.id }

internal fun studiedQuestionsForCards(
    questions: List<Question>,
    attempts: List<Attempt>,
): List<Question> {
    val byId = questions.filter { it.active && it.canonicalId == null }.associateBy { it.id }
    return attempts.asSequence().sortedWith(latestStudyAttempts)
        .distinctBy { it.questionId }
        .mapNotNull { byId[it.questionId] }
        .toList()
}

internal fun nextGuidedLesson(
    questions: List<Question>,
    attempts: List<Attempt>,
    reviewSchedule: Map<Int, Long>,
    now: Long,
): GuidedLesson? {
    val active = questions.filter { it.active && it.canonicalId == null }
    val latest = attempts.sortedWith(latestStudyAttempts).distinctBy { it.questionId }.associateBy { it.questionId }
    fun priority(question: Question): Int = when {
        (reviewSchedule[question.id] ?: Long.MAX_VALUE) <= now -> 0
        latest[question.id]?.correct == false && question.id !in reviewSchedule -> 1
        question.id !in latest -> 2
        else -> 3
    }
    val ordered = active.sortedWith(
        compareBy<Question> { priority(it) }
            .thenBy { if (priority(it) == 0) reviewSchedule[it.id] else null }
            .thenByDescending { if (priority(it) == 1) latest[it.id]?.createdAt else null }
            .thenBy { disciplineFor(it.subject) != Discipline.PREVIDENCIARIO }
            .thenBy { it.id }
    )
    val anchor = ordered.firstOrNull()?.takeIf { priority(it) < 3 } ?: return null
    val discipline = disciplineFor(anchor.subject)
    val topic = anchor.lessonTopic(discipline)
    val lesson = ordered.asSequence().filter {
        priority(it) < 3 && disciplineFor(it.subject) == discipline && it.lessonTopic(discipline) == topic
    }.take(3).toList()
    val reason = when (priority(anchor)) {
        0 -> "Revisão programada"
        1 -> "Reforce um assunto em que você errou"
        else -> "Pratique um assunto com questões inéditas"
    }
    return GuidedLesson(discipline, topic, reason, lesson)
}
