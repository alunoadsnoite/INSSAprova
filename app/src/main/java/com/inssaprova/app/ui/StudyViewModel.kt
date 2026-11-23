package com.inssaprova.app.ui
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.inssaprova.app.data.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
class StudyViewModel(app: Application) : AndroidViewModel(app) {
 private val repository = StudyRepository(app)
 val questions = repository.questions.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
 val attempts = repository.attempts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
 init { viewModelScope.launch { repository.initialize() } }
 fun answer(q: Question, index: Int) { viewModelScope.launch { repository.answer(q, index) } }
}