package com.inssaprova.app.data

import android.util.JsonReader
import android.util.JsonToken
import android.util.Log
import com.inssaprova.app.canonicalQuestionTopic
import com.inssaprova.app.unknownSubjectCounts
import com.inssaprova.app.questionTopic
import com.inssaprova.app.TRAINING_PREFIX
import java.io.StringReader

internal fun JsonReader.readQuestion(): Question {
    var id: Int? = null
    var subject: String? = null
    var prompt: String? = null
    var options: List<String>? = null
    var correctIndex: Int? = null
    var explanation: String? = null
    var source = "Autoral"
    var discipline: String? = null
    var topic: String? = null
    var subtopic: String? = null
    var difficulty: String? = null
    var legalReference: String? = null
    beginObject()
    while (hasNext()) {
        when (nextName()) {
            "id" -> id = nextInt()
            "subject" -> subject = nextString()
            "prompt" -> prompt = nextString()
            "options" -> {
                beginArray()
                options = buildList { while (hasNext()) add(nextString()) }
                endArray()
            }
            "correctIndex" -> correctIndex = nextInt()
            "explanation" -> explanation = nextString()
            "source" -> source = nextString()
            "discipline" -> discipline = readOptionalString()
            "topic" -> topic = readOptionalString()
            "subtopic" -> subtopic = readOptionalString()
            "difficulty" -> difficulty = readOptionalString()
            "legalReference" -> legalReference = readOptionalString()
            else -> skipValue()
        }
    }
    endObject()
    val subjectName = requireNotNull(subject)
    val choices = requireNotNull(options)
    val correct = requireNotNull(correctIndex)
    require(correct in choices.indices)
    val sourceType = when {
        source.startsWith("Caderno avançado INSS Aprova · ") -> QuestionSource.AVANCADO
        source.startsWith("Complemento autoral INSS Aprova · ") -> QuestionSource.COMPLEMENTO
        source.startsWith("CESPE/Cebraspe · ") -> QuestionSource.CEBRASPE
        source == "Autoral" || source.startsWith("Banco autoral INSS Aprova · ") || source.startsWith(TRAINING_PREFIX) -> QuestionSource.AUTORAL
        else -> QuestionSource.IMPORTADO
    }
    return Question(requireNotNull(id), subjectName, requireNotNull(prompt), choices, correct,
        requireNotNull(explanation), source, sourceType,
        topic = canonicalQuestionTopic(subjectName, topic ?: questionTopic(subjectName, source)),
        discipline = discipline,
        subtopic = canonicalQuestionTopic(subjectName, subtopic),
        difficulty = difficulty,
        legalReference = legalReference)
}


private fun JsonReader.readOptionalString(): String? {
    if (peek() == android.util.JsonToken.NULL) {
        nextNull()
        return null
    }
    return nextString().trim().takeIf { it.isNotEmpty() }
}

/**
 * Parses and structurally validates a pack before it can reach the active bank.
 * The expected count is intentionally checked by the caller together with the
 * SHA-256 hash from the manifest.
 */
internal fun parseQuestionPack(
    json: String,
    packId: String? = null,
    expectedCount: Int? = null,
): List<Question> {
    val questions = mutableListOf<Question>()
    val ids = hashSetOf<Int>()
    JsonReader(StringReader(json)).use { reader ->
        reader.beginArray()
        while (reader.hasNext()) {
            val question = reader.readQuestion()
            require(question.id > 0) { "Questão com ID inválido." }
            require(ids.add(question.id)) { "Questão duplicada no pacote: ${question.id}" }
            require(question.subject.isNotBlank() && question.prompt.isNotBlank()) {
                "Questão sem enunciado ou matéria: ${question.id}"
            }
            require(question.options.size in 2..10) {
                "Questão com quantidade de alternativas inválida: ${question.id}"
            }
            require(question.options.toSet().size == question.options.size) {
                "Questão com alternativas repetidas: ${question.id}"
            }
            require(question.source.isNotBlank()) {
                "Questão sem fonte: ${question.id}"
            }
            questions += if (packId == null) question else question.copy(packId = packId)
        }
        reader.endArray()
        require(reader.peek() == JsonToken.END_DOCUMENT) {
            "Conteúdo extra após o pacote."
        }
    }
    val unknown = unknownSubjectCounts(questions.map { it.subject })
    if (unknown.isNotEmpty()) {
        // Quarentena explícita: mantém no banco (total do manifesto intacto),
        // mas fora de matérias/simulados até o subject ser corrigido na origem.
        Log.w("INSSAprova", "Matérias desconhecidas em quarentena: $unknown")
    }
    if (expectedCount != null) {
        require(questions.size == expectedCount) {
            "Pacote incompleto: esperado $expectedCount, recebido ${questions.size}."
        }
    }
    return questions
}

internal fun Question.hasSameContentAs(other: Question): Boolean =
    id == other.id &&
        subject == other.subject &&
        prompt == other.prompt &&
        options == other.options &&
        correctIndex == other.correctIndex &&
        explanation == other.explanation &&
        source == other.source &&
        sourceType == other.sourceType &&
        topic == other.topic &&
        discipline == other.discipline &&
        subtopic == other.subtopic &&
        difficulty == other.difficulty &&
        legalReference == other.legalReference
