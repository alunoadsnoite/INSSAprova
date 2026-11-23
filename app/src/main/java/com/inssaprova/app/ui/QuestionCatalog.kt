package com.inssaprova.app.ui

import com.inssaprova.app.Discipline
import com.inssaprova.app.advancedNotebookTopic
import com.inssaprova.app.data.Question
import com.inssaprova.app.data.QuestionSource
import com.inssaprova.app.disciplineFor
import com.inssaprova.app.generalTopic
import com.inssaprova.app.previdenciarioTopic
import java.text.Collator
import java.util.Locale

internal class QuestionCatalog(val questions: List<Question>) {
    val byId = questions.associateBy { it.id }
    val byDiscipline = questions.groupBy { disciplineFor(it.subject) }
    private val topicOrder = Collator.getInstance(Locale.forLanguageTag("pt-BR"))
    val advancedTopics = byDiscipline.mapValues { (_, pool) ->
        pool.mapNotNull { question -> question.advancedNotebookTopic?.let { it to question } }
            .groupBy({ it.first }, { it.second })
            .toSortedMap(topicOrder)
    }
    val previousPrevidenciarioTopics = byDiscipline[Discipline.PREVIDENCIARIO].orEmpty()
        .filter { it.advancedNotebookTopic == null }
        .groupBy { previdenciarioTopic(it.subject) ?: generalTopic }
    val authorQuestions = questions.filter { it.source.startsWith("Banco autoral INSS Aprova · Nível difícil · ") }
    val recentCebraspeQuestions = questions.filter {
        it.sourceType == QuestionSource.CEBRASPE && it.source.contains("INSS · Curso de Formação,")
    }
    val examQuestions = questions.filter { it.options == listOf("Certo", "Errado") }
    val basicExamCount = examQuestions.count { disciplineFor(it.subject) != Discipline.PREVIDENCIARIO }
}
