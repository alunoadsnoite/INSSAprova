package com.inssaprova.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.inssaprova.app.data.Question
import com.inssaprova.app.data.RANDOM_QUESTION_TITLE
import com.inssaprova.app.data.StudyRepository
import com.inssaprova.app.data.StudySession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class StudyViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = StudyRepository(app)
    val questions = repository.questions.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val attempts = repository.attempts.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val session = repository.session.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val _status = MutableStateFlow<String?>(null)
    val status = _status.asStateFlow()

    init { runOperation { repository.initialize() } }

    fun start(title: String, pool: List<Question>, size: Int, minutes: Int?, correct: Int, wrong: Int, replace: Boolean) =
        runOperation {
            repository.start(title, pool.shuffled().take(size).map { it.id }, minutes, correct, wrong, replace)
        }

    fun startRandomQuestion(pool: List<Question>, previous: StudySession?, replace: Boolean = false) =
        runOperation {
            val previousId = previous?.takeIf { it.isRandomQuestion }?.questionIds()?.singleOrNull()
            val candidates = if (pool.size > 1) pool.filter { it.id != previousId } else pool
            val question = candidates.randomOrNull() ?: return@runOperation
            repository.start(
                RANDOM_QUESTION_TITLE, listOf(question.id), null, 1, -1, replace,
                expectedRunId = previous?.runId,
            )
        }

    fun choose(s: StudySession, question: Question, index: Int?) =
        runOperation { repository.choose(s.runId, s.position, question, index) }

    fun move(s: StudySession, to: Int) = runOperation { repository.move(s.runId, s.position, to) }
    fun complete(s: StudySession) = runOperation { repository.complete(s.runId) }
    fun expire(s: StudySession) = runOperation { repository.expire(s.runId) }

    private fun runOperation(action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
                _status.value = null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _status.value = "Não foi possível salvar ou carregar o estudo. Tente novamente."
            }
        }
    }
}
