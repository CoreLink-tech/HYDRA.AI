package com.zenlink.hydra.feature.models

import com.zenlink.hydra.core.download.DownloadBus
import com.zenlink.hydra.core.download.NetworkPolicy
import com.zenlink.hydra.core.download.StoragePolicy
import com.zenlink.hydra.core.model.DownloadFailure
import com.zenlink.hydra.core.model.DownloadNetworkMode
import com.zenlink.hydra.core.model.InstalledModel
import com.zenlink.hydra.core.model.ModelDescriptor
import com.zenlink.hydra.core.model.ModelState
import com.zenlink.hydra.core.model.ModelTier

/** One row in the catalogue screen. Pure data so the rules can be unit tested on the JVM. */
data class ModelRow(
    val descriptor: ModelDescriptor,
    val state: ModelState,
    val progress: Float?,
    val localPath: String?,
    val lastError: String?,
    val storage: StoragePolicy.Verdict,
    val recommended: Boolean,
    val isActive: Boolean,
    val canDownload: Boolean,
    val canDelete: Boolean,
    val canSwitch: Boolean,
    /** Set while the job is queued but its network constraint is unmet, e.g. "Waiting for Wi-Fi". */
    val waiting: String? = null,
    /** False when the phone's RAM is below this model's minimum. Tiers are not uniform any more. */
    val fitsRam: Boolean = true,
)

object ModelsPlanner {

    fun rows(
        catalogue: List<ModelDescriptor>,
        records: Map<String, InstalledModel>,
        activeModelId: String?,
        freeStorageBytes: Long,
        recommendedTier: ModelTier?,
        live: Map<String, DownloadBus.Snapshot> = emptyMap(),
        /** Device RAM. Null means unknown, in which case nothing is filtered out. */
        ramMb: Int? = null,
    ): List<ModelRow> = catalogue.map { d ->
        val rec = records[d.id]
        val snap = live[d.id]
        val state = when {
            snap?.phase == DownloadBus.Phase.VERIFYING -> ModelState.VERIFYING
            snap != null -> ModelState.DOWNLOADING
            else -> rec?.state ?: ModelState.NOT_DOWNLOADED
        }
        val progress = when {
            snap != null && snap.total > 0 -> snap.downloaded.toFloat() / snap.total
            snap != null -> null
            state == ModelState.DOWNLOADING || state == ModelState.PAUSED ->
                rec?.let { if (it.totalBytes > 0) it.bytesDownloaded.toFloat() / it.totalBytes else null }
            else -> null
        }
        val installed = state == ModelState.INSTALLED
        // Per model, not per tier: Advanced holds a 7.5 GB chat model and an 11.5 GB coder.
        val fitsRam = ramMb == null || d.minRamMb <= ramMb
        ModelRow(
            descriptor = d,
            state = state,
            progress = progress,
            localPath = rec?.localPath,
            lastError = rec?.lastError,
            storage = StoragePolicy.check(
                freeBytes = freeStorageBytes,
                modelBytes = d.installedSizeBytes,
                alreadyHaveBytes = if (installed) d.installedSizeBytes else 0L,
            ),
            recommended = recommendedTier != null && d.tier == recommendedTier && fitsRam,
            isActive = d.id == activeModelId,
            // A job that is already queued must not offer a second start: that was how a blocked
            // download looked permanently stuck. A model the phone cannot run is not offered either.
            canDownload = fitsRam && snap == null &&
                (state == ModelState.NOT_DOWNLOADED || state == ModelState.FAILED || state == ModelState.PAUSED),
            canDelete = installed && d.id != activeModelId,
            canSwitch = installed && d.id != activeModelId,
            waiting = if (snap?.phase == DownloadBus.Phase.WAITING_FOR_NETWORK) waitingLabel(snap?.reason) else null,
            fitsRam = fitsRam,
        )
    }

    /** Plain-language explanation of why a queued download has not moved off 0%. */
    fun waitingLabel(reason: DownloadFailure?): String = NetworkPolicy.waitingText(reason)

    /** Total bytes used by installed models, for the storage line. */
    fun installedBytes(records: Map<String, InstalledModel>): Long =
        records.values.filter { it.state == ModelState.INSTALLED }.sumOf { it.bytesDownloaded }

    /** Whether a download may start now given the user's Wi-Fi preference and the storage verdict. */
    fun canStart(storage: StoragePolicy.Verdict): Boolean =
        storage != StoragePolicy.Verdict.BLOCKED_INSUFFICIENT

    /** Header suffix describing the remembered mode, so the screen never claims "Wi-Fi only" wrongly. */
    fun networkSummary(mode: DownloadNetworkMode): String = when (mode) {
        DownloadNetworkMode.WIFI_ONLY -> ". Downloads wait for Wi-Fi."
        DownloadNetworkMode.DATA_ONLY -> ". Downloads use mobile data."
        DownloadNetworkMode.WIFI_OR_DATA -> ". Downloads use Wi-Fi or mobile data."
    }

    /** Warn before the user commits a multi-gigabyte file to a metered connection. */
    fun networkFootnote(mode: DownloadNetworkMode): String? = NetworkPolicy.dataWarning(mode)
}
