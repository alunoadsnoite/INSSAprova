package com.inssaprova.app.data

import android.util.JsonReader
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.StringReader

internal data class RemoteQuestionBank(
    val version: String,
    val total: Int,
    val packCount: Int
)

internal class QuestionSyncService {

    private val auth = FirebaseAuth.getInstance()
    private val firestore = FirebaseFirestore.getInstance()


    suspend fun remoteVersion(): RemoteQuestionBank =
        withContext(Dispatchers.IO) {

            val user = requireNotNull(auth.currentUser)
            require(user.isEmailVerified)

            val document = firestore
                .collection("config")
                .document("questionBank")
                .get(Source.SERVER)
                .await()

            require(auth.currentUser?.uid == user.uid)
            require(document.exists()) {
                "Versão remota indisponível."
            }

            val version = requireNotNull(
                document.getString("version")
            )

            val total = requireNotNull(
                document.getLong("total")
            )

            val packCount = requireNotNull(
                document.getLong("packCount")
            )

            require(version.matches(Regex("[a-f0-9]{64}")))
            require(total in 1L..100000L)
            require(packCount in 1L..total)

            RemoteQuestionBank(
                version,
                total.toInt(),
                packCount.toInt()
            )
        }

    suspend fun download(
        version: String,
        expectedTotal: Int,
        expectedPackCount: Int? = null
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

        
        if (expectedPackCount != null) {
            require(snapshot.size() == expectedPackCount) {
                "Quantidade de pacotes incompatível."
            }
        }

        val packIndices = hashSetOf<Long>()

        val questions = mutableListOf<Question>()
        val ids = hashSetOf<Int>()

        for (document in snapshot.documents) {

            require(auth.currentUser?.uid == user.uid)

            
            val index = requireNotNull(
                document.getLong("index")
            )

            require(index >= 0)
            require(packIndices.add(index)) {
                "Pacote duplicado."
            }

            if (expectedPackCount != null) {
                require(index < expectedPackCount.toLong())
            }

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
