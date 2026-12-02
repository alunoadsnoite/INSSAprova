package com.inssaprova.app.data

import android.util.JsonReader
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.StringReader

internal class QuestionSyncService {

    private val auth = FirebaseAuth.getInstance()
    private val firestore = FirebaseFirestore.getInstance()

    suspend fun download(
        version: String,
        expectedTotal: Int
    ): List<Question> = withContext(Dispatchers.IO) {

        require(version.matches(Regex("[a-f0-9]{64}")))
        require(expectedTotal > 0)

        val user = requireNotNull(auth.currentUser)
        require(user.isEmailVerified)

        val snapshot = firestore
            .collection("questionPacks")
            .whereEqualTo("version", version)
            .get(Source.SERVER)
            .await()

        require(!snapshot.isEmpty) {
            "Banco de questões indisponível."
        }

        val questions = mutableListOf<Question>()
        val ids = hashSetOf<Int>()

        for (document in snapshot.documents) {

            require(auth.currentUser?.uid == user.uid)

            val json = requireNotNull(
                document.getString("questionsJSON")
            )

            val expectedCount = requireNotNull(
                document.getLong("count")
            )

            require(expectedCount in 1L..150L)

            var count = 0L

            JsonReader(StringReader(json)).use { reader ->
                reader.beginArray()

                while (reader.hasNext()) {
                    val question = reader.readQuestion()

                    require(question.id > 0)
                    require(ids.add(question.id)) {
                        "Questão duplicada: ${question.id}"
                    }

                    questions.add(question)
                    count++
                }

                reader.endArray()

                require(
                    reader.peek() ==
                        android.util.JsonToken.END_DOCUMENT
                )
            }

            require(count == expectedCount) {
                "Pacote incompleto."
            }
        }

        require(questions.size == expectedTotal) {
            "Banco incompleto."
        }

        require(auth.currentUser?.uid == user.uid)

        questions.sortedBy { it.id }
    }
}
