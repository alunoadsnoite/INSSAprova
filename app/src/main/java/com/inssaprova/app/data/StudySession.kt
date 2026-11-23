package com.inssaprova.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import org.json.JSONArray

internal const val RANDOM_QUESTION_TITLE = "Questão aleatória"

@Entity(tableName = "study_session")
data class StudySession(
    @PrimaryKey val slot: Int = 1,
    val runId: String,
    val title: String,
    val questionOrder: String,
    val choices: String,
    val position: Int = 0,
    val deadlineMillis: Long? = null,
    val correctPoints: Int = 1,
    val wrongPoints: Int = -1,
    val finished: Boolean = false,
) {
    internal val isRandomQuestion get() = title == RANDOM_QUESTION_TITLE
    val isExam get() = deadlineMillis != null

    fun questionIds() = JSONArray(questionOrder).let { json ->
        List(json.length()) { json.getInt(it) }
    }

    fun answers() = JSONArray(choices).let { json ->
        List(json.length()) { if (json.isNull(it)) null else json.getInt(it) }
    }
}
