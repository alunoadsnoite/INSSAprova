package com.inssaprova.app.data
import android.content.Context
import org.json.JSONArray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
class StudyRepository(private val context: Context) {
 private val dao = StudyDatabase.get(context).dao()
 val questions = dao.questions()
 val attempts = dao.attempts()
 suspend fun initialize() = withContext(Dispatchers.IO) {
  val raw = context.assets.open("questions.json").bufferedReader().use { it.readText() }
  val array = JSONArray(raw)
  val list = (0 until array.length()).map { i ->
   val item = array.getJSONObject(i)
   Question(item.getInt("id"), item.getString("subject"), item.getString("prompt"), item.getJSONArray("options").toString(), item.getInt("correctIndex"), item.getString("explanation"))
  }
  dao.seed(list)
 }
 suspend fun answer(q: Question, selected: Int) = dao.addAttempt(Attempt(questionId = q.id, selectedIndex = selected, correct = selected == q.correctIndex))
}