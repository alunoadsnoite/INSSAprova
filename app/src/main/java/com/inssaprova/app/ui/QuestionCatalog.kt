package com.inssaprova.app.ui

import com.inssaprova.app.Discipline
import com.inssaprova.app.advancedNotebookTopic
import com.inssaprova.app.data.Question
import com.inssaprova.app.data.QuestionSource
import com.inssaprova.app.disciplineFor
import com.inssaprova.app.generalTopic
import com.inssaprova.app.previdenciarioTopic
import com.inssaprova.app.trainingLevel
import java.text.Collator
import java.util.Locale

internal class QuestionCatalog(val questions: List<Question>) {
    val byId = questions.associateBy { it.id }
    val byDiscipline = questions.groupBy { disciplineFor(it.subject) }
    private val topicOrder = Collator.getInstance(Locale.forLanguageTag("pt-BR"))
    val advancedTopics = byDiscipline.mapValues { (_, pool) ->
        pool.mapNotNull { question ->
            val topic = question.advancedNotebookTopic ?: question.topic?.takeIf { trainingLevel(question.source) != null }
            topic?.let { it to question }
        }
            .groupBy({ it.first }, { it.second })
            .toSortedMap(topicOrder)
    }
    val previousPrevidenciarioTopics = byDiscipline[Discipline.PREVIDENCIARIO].orEmpty()
        .filter { it.advancedNotebookTopic == null && trainingLevel(it.source) == null }
        .groupBy { previdenciarioTopic(it.subject) ?: generalTopic }
    val authorQuestions = questions.filter {
        it.source.startsWith("Banco autoral INSS Aprova · Nível difícil · ") || trainingLevel(it.source) != null
    }
    val updatedQuestions = byDiscipline[Discipline.PREVIDENCIARIO].orEmpty().filter { question ->
        trainingLevel(question.source) != null && listOf(
            "15.371/2026", "15.415/2026", "188/2025", "15.108/2025", "15.156/2025",
        ).any { it in question.explanation }
    }
    val recentCebraspeQuestions = questions.filter {
        it.sourceType == QuestionSource.CEBRASPE && it.source.contains("INSS · Curso de Formação,")
    }
    val commentedCebraspeQuestions = questions.filter {
        it.sourceType == QuestionSource.CEBRASPE && it.source.startsWith("CESPE/Cebraspe · INSS · Banco comentado · ")
    }
    val examQuestions = questions.filter { it.options == listOf("Certo", "Errado") }
    val basicExamCount = examQuestions.count { disciplineFor(it.subject) != Discipline.PREVIDENCIARIO }
}
