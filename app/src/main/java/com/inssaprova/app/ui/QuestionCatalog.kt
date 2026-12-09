package com.inssaprova.app.ui

import com.inssaprova.app.Discipline
import com.inssaprova.app.advancedNotebookTopic
import com.inssaprova.app.data.Attempt
import com.inssaprova.app.data.Question
import com.inssaprova.app.data.QuestionSource
import com.inssaprova.app.disciplineFor
import com.inssaprova.app.generalTopic
import com.inssaprova.app.previdenciarioTopic
import com.inssaprova.app.trainingLevel
import com.inssaprova.app.studyTopicComparator

internal class QuestionCatalog(allQuestions: List<Question>) {
    val byId = allQuestions.associateBy { it.id }
    val questions = allQuestions.filter { it.active }
    private val aliases = allQuestions.filter { it.canonicalId != null }
    val notebookQuestions = allQuestions.filter { it.canonicalId == null }
    val legacyIdsByQuestion = aliases.groupBy({ requireNotNull(it.canonicalId) }, { it.id })
    private val canonicalByLegacyId = aliases.associate { row ->
        row.id to byId.getValue(requireNotNull(row.canonicalId))
    }

    fun combineHistory(attempts: List<Attempt>): List<Attempt> = attempts.map { attempt ->
        val canonical = canonicalByLegacyId[attempt.questionId] ?: return@map attempt
        val optionText = byId.getValue(attempt.questionId).options.getOrNull(attempt.selectedIndex)
        val index = optionText?.let(canonical.options::indexOf)?.takeIf { it >= 0 } ?: attempt.selectedIndex
        attempt.copy(questionId = canonical.id, selectedIndex = index)
    }

    val byDiscipline = questions.groupBy { disciplineFor(it.subject) }
    val advancedTopics = byDiscipline.mapValues { (discipline, pool) ->
        pool.mapNotNull { question ->
            val topic = question.advancedNotebookTopic ?: question.topic?.takeIf { trainingLevel(question.source) != null }
            topic?.let { it to question }
        }
            .groupBy({ it.first }, { it.second })
            .toSortedMap(studyTopicComparator(discipline))
    }
    val previousPrevidenciarioTopics = byDiscipline[Discipline.PREVIDENCIARIO].orEmpty()
        .filter { it.advancedNotebookTopic == null && trainingLevel(it.source) == null }
        .groupBy { previdenciarioTopic(it.subject) ?: generalTopic }
    val authorQuestions = questions.filter {
        it.source.startsWith("Banco autoral INSS Aprova · ") || trainingLevel(it.source) != null
    }
    val updatedQuestions = byDiscipline[Discipline.PREVIDENCIARIO].orEmpty().filter { question ->
        trainingLevel(question.source) != null && listOf(
            "15.371/2026", "15.415/2026", "188/2025", "15.108/2025", "15.156/2025",
        ).any { it in question.explanation }
    }
    val updateGroups = questions.mapNotNull { question ->
        previdenciarioUpdates.firstOrNull { it.matches(question) }?.let { it to question }
    }.groupBy({ it.first }, { it.second })
    val recentCebraspeQuestions = questions.filter {
        it.sourceType == QuestionSource.CEBRASPE && it.source.contains("INSS · Curso de Formação,")
    }
    val commentedCebraspeQuestions = questions.filter {
        it.sourceType == QuestionSource.CEBRASPE && it.source.startsWith("CESPE/Cebraspe · INSS · Banco comentado · ")
    }
    val examQuestions = questions.filter { it.options == listOf("Certo", "Errado") && disciplineFor(it.subject) != Discipline.DESCONHECIDA }
    val basicExamCount = examQuestions.count { disciplineFor(it.subject) != Discipline.PREVIDENCIARIO }
}
