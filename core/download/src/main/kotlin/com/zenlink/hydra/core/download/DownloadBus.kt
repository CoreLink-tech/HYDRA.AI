package com.zenlink.hydra.core.download

import com.zenlink.hydra.core.model.DownloadEvent
import com.zenlink.hydra.core.model.DownloadFailure
import com.zenlink.hydra.core.model.InstalledModel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Process-wide download state. Workers publish, the UI and view-models collect.
 *
 * Two surfaces on purpose:
 *  - [events] is a hot stream for one-off reactions (snackbars, step changes).
 *  - [snapshots] holds the *current* state per model so a screen that attaches late, or after the
 *    user navigated away, still shows real progress instead of a silent 0%.
 */
object DownloadBus {

    /** Non-terminal phases. Terminal ones leave [snapshots] and live in the model record instead. */
    enum class Phase { QUEUED, WAITING_FOR_NETWORK, RUNNING, VERIFYING }

    data class Snapshot(
        val phase: Phase,
        val downloaded: Long = 0L,
        val total: Long = 0L,
        val reason: DownloadFailure? = null,
    )

    private val flow = MutableSharedFlow<DownloadEvent>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val events: SharedFlow<DownloadEvent> = flow.asSharedFlow()

    private val states = MutableStateFlow<Map<String, Snapshot>>(emptyMap())
    val snapshots: StateFlow<Map<String, Snapshot>> = states.asStateFlow()

    /** Installed by the app so progress outlives the screen and the process. */
    @Volatile
    var recordStore: DownloadRecordStore? = null

    fun queued(modelId: String) {
        set(modelId, Snapshot(Phase.QUEUED))
    }

    /** The job is enqueued but its network constraint cannot be met yet: say so instead of sitting at 0%. */
    fun waitingForNetwork(modelId: String, reason: DownloadFailure, total: Long) {
        set(modelId, Snapshot(Phase.WAITING_FOR_NETWORK, 0L, total, reason))
    }

    fun verifying(modelId: String, total: Long) {
        set(modelId, Snapshot(Phase.VERIFYING, total, total))
        flow.tryEmit(DownloadEvent.Verifying(modelId))
    }

    fun progress(modelId: String, downloaded: Long, total: Long) {
        set(modelId, Snapshot(Phase.RUNNING, downloaded, total))
        flow.tryEmit(DownloadEvent.Progress(modelId, downloaded, total))
    }

    fun installed(modelId: String) {
        states.update { it - modelId }
        flow.tryEmit(DownloadEvent.Installed(modelId))
    }

    fun failed(modelId: String, reason: DownloadFailure) {
        states.update { it - modelId }
        flow.tryEmit(DownloadEvent.Failed(modelId, reason))
    }

    /** Drops the live state without emitting, e.g. after a user cancel. */
    fun clear(modelId: String) {
        states.update { it - modelId }
    }

    /** Persists the model record when the app installed a [recordStore]; never throws. */
    suspend fun persist(record: InstalledModel) {
        runCatching { recordStore?.save(record) }
    }

    /** Removes the record after the file itself is deleted; never throws. */
    suspend fun forget(modelId: String) {
        runCatching { recordStore?.forget(modelId) }
    }

    private fun set(modelId: String, snapshot: Snapshot) {
        states.update { it + (modelId to snapshot) }
    }
}
