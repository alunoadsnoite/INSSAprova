package com.inssaprova.app.data

import org.json.JSONArray

internal data class QuestionAlias(
    val id: Int,
    val targetId: Int,
    val originalPrompt: String,
    val optionOrder: List<Int>,
) {
    fun restore(question: Question): Question = question.copy(
        id = id,
        prompt = originalPrompt,
        options = optionOrder.map(question.options::get),
        correctIndex = optionOrder.indexOf(question.correctIndex),
        active = false,
        canonicalId = question.id,
    )
}

internal fun readQuestionAliases(raw: String): List<QuestionAlias> {
    val entries = JSONArray(raw)
    return List(entries.length()) { index ->
        val entry = entries.getJSONArray(index)
        val order = entry.getJSONArray(3)
        QuestionAlias(entry.getInt(0), entry.getInt(1), entry.getString(2), List(order.length(), order::getInt))
    }
}

internal fun Question.hasSameContent(other: Question): Boolean =
    prompt == other.prompt && options == other.options

// Leave IDs from older or personal installations attached to the questions they originally identified.
internal fun Question.withCompatibleId(existing: Map<Int, Question>): Question {
    val original = existing[id]
    if (original == null || hasSameContent(original)) return this
    val replacement = existing[alternateBankId]
    require(replacement == null || hasSameContent(replacement))
    return copy(id = alternateBankId)
}

internal val Question.alternateBankId: Int get() = 1_000_000_000 + id
