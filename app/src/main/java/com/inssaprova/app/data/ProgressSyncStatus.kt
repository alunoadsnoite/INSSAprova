package com.inssaprova.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal const val PROGRESS_PERMISSION_MESSAGE =
    "O servidor negou a sincronização do histórico. O histórico local foi preservado."

internal data class ProgressSyncStatus(
    val lastSyncAt: Long = 0L,
    val lastSyncedAt: Long = 0L,
    val pendingCount: Int = 0,
    val lastStatus: String = "IDLE",
    val lastError: String? = null,
) {
    val running: Boolean
        get() = lastStatus == "PENDING" || lastStatus == "SYNCING"
}

internal object ProgressSyncStatusStore {
    private val mutable = MutableStateFlow(ProgressSyncStatus())
    val status: StateFlow<ProgressSyncStatus> = mutable.asStateFlow()

    fun publish(value: ProgressSyncStatus) {
        mutable.value = value
    }

    fun update(transform: (ProgressSyncStatus) -> ProgressSyncStatus) {
        mutable.value = transform(mutable.value)
    }

    fun fromState(state: ProgressSyncState?): ProgressSyncStatus {
        if (state == null) return ProgressSyncStatus()
        return ProgressSyncStatus(
            lastSyncAt = state.lastSyncAt,
            lastSyncedAt = state.lastSyncedAt,
            pendingCount = state.pendingCount,
            lastStatus = state.lastStatus,
            lastError = when (state.lastError) {
                "Sem permissão para acessar o histórico. Verifique sua licença comercial." ->
                    PROGRESS_PERMISSION_MESSAGE
                else -> state.lastError
            },
        )
    }
}
