package com.inssaprova.app.data

import android.util.JsonReader
import com.inssaprova.app.questionTopic
import com.inssaprova.app.TRAINING_PREFIX

internal fun JsonReader.readQuestion(): Question {
    var id: Int? = null
    var subject: String? = null
    var prompt: String? = null
    var options: List<String>? = null
    var correctIndex: Int? = null
    var explanation: String? = null
    var source = "Autoral"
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
        requireNotNull(explanation), source, sourceType, questionTopic(subjectName, source))
}
