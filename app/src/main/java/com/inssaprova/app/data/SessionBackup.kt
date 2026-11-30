package com.inssaprova.app.data

import org.json.JSONArray
import org.json.JSONObject

internal fun StudySession.toBackupJson(): JSONObject = JSONObject()
    .put("runId", runId)
    .put("title", title)
    .put("questionOrder", JSONArray(questionOrder))
    .put("choices", JSONArray(choices))
    .put("position", position)
    .put("deadlineMillis", deadlineMillis ?: JSONObject.NULL)
    .put("correctPoints", correctPoints)
    .put("wrongPoints", wrongPoints)
    .put("finished", finished)
    .put("basicItems", basicItems)
    .put("flags", JSONArray(flaggedPositions))
    .put("examElapsedMillis", examElapsedMillis ?: JSONObject.NULL)

internal fun sessionFromBackup(json: JSONObject): StudySession {
    val ids = json.getJSONArray("questionOrder")
    val answers = json.getJSONArray("choices")
    val flags = json.getJSONArray("flags")
    require(ids.length() in 1..FULL_EXAM_ITEMS && answers.length() == ids.length())
    require(flags.length() <= ids.length())
    val session = StudySession(
        runId = json.getString("runId"),
        title = json.getString("title"),
        questionOrder = ids.toString(),
        choices = answers.toString(),
        position = json.getInt("position"),
        deadlineMillis = json.optionalLong("deadlineMillis"),
        correctPoints = json.getInt("correctPoints"),
        wrongPoints = json.getInt("wrongPoints"),
        finished = json.getBoolean("finished"),
        basicItems = json.getInt("basicItems"),
        flaggedPositions = flags.toString(),
        examElapsedMillis = json.optionalLong("examElapsedMillis"),
    )
    require(session.runId.length in 1..128 && session.title.length in 1..500)
    require(session.position in 0 until ids.length())
    require(session.questionIds().let { values -> values.all { it > 0 } && values.distinct().size == values.size })
    require(session.flags().all { it in 0 until ids.length() })
    require(session.correctPoints in 1..2 && session.wrongPoints in -2..0)
    require(session.deadlineMillis == null || session.deadlineMillis > 0L)
    require(session.isExam || flags.length() == 0)
    require(session.basicItems == 0 || (
        session.basicItems == BASIC_ITEMS && ids.length() == FULL_EXAM_ITEMS &&
            session.isExam && session.correctPoints == 1 && session.wrongPoints == -1
        ))
    require(session.examElapsedMillis == null || (
        session.finished && session.basicItems > 0 &&
            session.examElapsedMillis in 0L..(FULL_EXAM_MINUTES * 60_000L)
        ))
    return session
}

private fun JSONObject.optionalLong(key: String): Long? =
    if (isNull(key)) null else getLong(key)
