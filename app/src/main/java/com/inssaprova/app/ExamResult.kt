package com.inssaprova.app

import com.inssaprova.app.data.Question
import com.inssaprova.app.data.StudySession

internal data class ExamScore(
    val correct: Int,
    val wrong: Int,
    val blank: Int,
    val net: Int,
)

internal data class ExamTopicResult(
    val discipline: Discipline,
    val topic: String,
    val score: ExamScore,
)

internal data class ExamResult(
    val overall: ExamScore,
    val basic: ExamScore?,
    val specific: ExamScore?,
    val topics: List<ExamTopicResult>,
)

internal fun examResult(
    session: StudySession,
    questions: List<Question>,
    answers: List<Int?>,
): ExamResult {
    val items = questions.zip(answers)

    fun score(block: List<Pair<Question, Int?>>): ExamScore {
        val blank = block.count { (_, answer) -> answer == null }
        val correct = block.count { (question, answer) -> answer == question.correctIndex }
        val wrong = block.size - correct - blank
        return ExamScore(correct, wrong, blank, correct * session.correctPoints + wrong * session.wrongPoints)
    }

    val hasBlocks = session.basicItems > 0
    val topics = if (hasBlocks) {
        items.groupBy { (question, _) ->
            val discipline = disciplineFor(question.subject)
            val topic = question.topic?.takeIf { it.isNotBlank() }
                ?: previdenciarioTopic(question.subject).takeIf { discipline == Discipline.PREVIDENCIARIO }
                ?: generalTopic
            discipline to topic
        }.map { (key, block) ->
            ExamTopicResult(key.first, key.second, score(block))
        }.sortedWith(compareBy({ it.discipline.label }, { it.topic }))
    } else {
        emptyList()
    }
    return ExamResult(
        overall = score(items),
        basic = if (hasBlocks) score(items.take(session.basicItems)) else null,
        specific = if (hasBlocks) score(items.drop(session.basicItems)) else null,
        topics = topics,
    )
}
