package com.inssaprova.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal const val QUESTION_BANK_PERMISSION_MESSAGE =
    "O servidor negou acesso ao banco. O banco local foi preservado."

internal enum class QuestionSyncPhase {
    IDLE,
    CHECKING,
    DOWNLOADING,
    APPLYING,
    SUCCESS,
    UP_TO_DATE,
    DEFERRED,
    FAILED,
    BUSY,
}

internal data class QuestionSyncStatus(
    val phase: QuestionSyncPhase = QuestionSyncPhase.IDLE,
    val totalQuestions: Int = 0,
    val lastSuccessAt: Long = 0L,
    val lastCheckAt: Long = 0L,
    val bankVersion: String? = null,
    val manifestVersion: String? = null,
    val progressDone: Int = 0,
    val progressTotal: Int = 0,
    val newQuestions: Int = 0,
    val revisedQuestions: Int = 0,
    val removedQuestions: Int = 0,
    val message: String? = null,
    val legacy: Boolean = true,
) {
    val running: Boolean
        get() = phase == QuestionSyncPhase.CHECKING ||
            phase == QuestionSyncPhase.DOWNLOADING ||
            phase == QuestionSyncPhase.APPLYING
}

internal object QuestionSyncStatusStore {
    private val mutable = MutableStateFlow(QuestionSyncStatus())
    val status: StateFlow<QuestionSyncStatus> = mutable.asStateFlow()

    fun publish(value: QuestionSyncStatus) {
        mutable.value = value
    }

    fun update(transform: (QuestionSyncStatus) -> QuestionSyncStatus) {
        mutable.update(transform)
    }

    fun reset() {
        mutable.value = QuestionSyncStatus()
    }

    fun fromState(state: QuestionSyncState?): QuestionSyncStatus {
        if (state == null) return QuestionSyncStatus()
        val phase = runCatching { QuestionSyncPhase.valueOf(state.lastStatus) }
            .getOrDefault(QuestionSyncPhase.IDLE)
        return QuestionSyncStatus(
            phase = phase,
            totalQuestions = state.totalQuestions,
            lastSuccessAt = state.lastSuccessAt,
            lastCheckAt = state.lastCheckAt,
            bankVersion = state.remoteVersion,
            manifestVersion = state.manifestVersion,
            progressDone = state.progressDone,
            progressTotal = state.progressTotal,
            newQuestions = state.newQuestions,
            revisedQuestions = state.revisedQuestions,
            removedQuestions = state.removedQuestions,
            message = when (state.lastError) {
                "Sem permissão para acessar o banco. Verifique sua licença comercial." ->
                    QUESTION_BANK_PERMISSION_MESSAGE
                else -> state.lastError
            },
            legacy = state.legacy,
        )
    }
}
