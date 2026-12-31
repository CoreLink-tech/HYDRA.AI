package com.zenlink.hydra.core.download

import android.content.Context
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.zenlink.hydra.core.model.DownloadEvent
import com.zenlink.hydra.core.model.DownloadNetworkMode
import com.zenlink.hydra.core.model.ModelDescriptor
import kotlinx.coroutines.flow.Flow
import java.io.File

/** Production [ModelDownloads]: one unique WorkManager job per model, network-constrained. */
class WorkModelDownloads(private val context: Context) : ModelDownloads {

    private val connectivity = DeviceConnectivity(context)

    override val events: Flow<DownloadEvent> get() = DownloadBus.events

    override fun start(descriptor: ModelDescriptor, mode: DownloadNetworkMode) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(networkType(mode))
            .build()
        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setConstraints(constraints)
            .setInputData(
                Data.Builder()
                    .putString(ModelDownloadWorker.KEY_MODEL_ID, descriptor.id)
                    .build(),
            )
            .build()
        // REPLACE, not KEEP: the first request pinned its constraint forever, so a model queued while
        // "Wi-Fi only" was on could never start again even after the user allowed mobile data.
        WorkManager.getInstance(context)
            .enqueueUniqueWork(workName(descriptor.id), ExistingWorkPolicy.REPLACE, request)
        // Say immediately whether it runs or waits. A silently queued job looked like a stalled 0%.
        val decision = NetworkPolicy.decide(mode, connectivity.wifiAvailable(), connectivity.cellularAvailable())
        val blockedBy = NetworkPolicy.blockingFailure(decision)
        if (blockedBy == null) {
            DownloadBus.queued(descriptor.id)
        } else {
            DownloadBus.waitingForNetwork(descriptor.id, blockedBy, descriptor.sizeBytes)
        }
    }

    override fun cancel(modelId: String) {
        WorkManager.getInstance(context).cancelUniqueWork(workName(modelId))
        DownloadBus.clear(modelId)
    }

    override suspend fun delete(modelId: String) {
        cancel(modelId)
        val descriptor = com.zenlink.hydra.core.model.ModelCatalog.byId(modelId) ?: return
        val dir = File(context.filesDir, "models")
        File(dir, descriptor.fileName).delete()
        File(dir, descriptor.fileName + ".part").delete()
        DownloadBus.forget(modelId)
    }

    /** The WorkManager constraint that matches the user's choice for this download. */
    internal fun networkType(mode: DownloadNetworkMode): NetworkType = when (mode) {
        DownloadNetworkMode.WIFI_ONLY -> NetworkType.UNMETERED
        DownloadNetworkMode.DATA_ONLY -> NetworkType.METERED
        DownloadNetworkMode.WIFI_OR_DATA -> NetworkType.CONNECTED
    }

    private fun workName(modelId: String) = "model-download-$modelId"
}
