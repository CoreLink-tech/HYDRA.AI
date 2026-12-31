package com.zenlink.hydra.core.download

import com.zenlink.hydra.core.model.DownloadEvent
import com.zenlink.hydra.core.model.DownloadNetworkMode
import com.zenlink.hydra.core.model.ModelDescriptor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * What the UI and the app need from the download layer. The HTTP implementation lives behind
 * this interface so screens and view models never touch OkHttp or WorkManager directly.
 */
interface ModelDownloads {
    /** Progress and terminal events for every model. */
    val events: Flow<DownloadEvent>

    /** Current non-terminal state per model, readable by a screen that subscribed late. */
    val snapshots: StateFlow<Map<String, DownloadBus.Snapshot>> get() = DownloadBus.snapshots

    /**
     * Queues a download and returns immediately. Progress arrives on [events].
     *
     * [mode] is the connection the user allowed for this download. If it cannot be met right now
     * the job stays queued and reports [DownloadBus.Phase.WAITING_FOR_NETWORK] rather than failing,
     * so the download starts on its own once the network appears.
     */
    fun start(descriptor: ModelDescriptor, mode: DownloadNetworkMode)

    /** Stops an in-flight download. The partial file is kept so it can resume later. */
    fun cancel(modelId: String)

    /** Deletes the model file and its record. The caller decides what happens to the active model. */
    suspend fun delete(modelId: String)
}
