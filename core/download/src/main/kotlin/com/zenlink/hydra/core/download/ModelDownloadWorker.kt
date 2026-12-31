package com.zenlink.hydra.core.download

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import com.zenlink.hydra.core.model.DownloadFailure
import com.zenlink.hydra.core.model.InstalledModel
import com.zenlink.hydra.core.model.ModelCatalog
import com.zenlink.hydra.core.model.ModelDescriptor
import com.zenlink.hydra.core.model.ModelState
import java.io.File

/**
 * WorkManager entry point. Runs [HttpModelFetcher] for one catalogue model, so downloads survive
 * the app being backgrounded. Progress and terminal events are reported through [DownloadBus], and
 * the model record is written so any screen — or a later app start — can see where it stands.
 */
class ModelDownloadWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val modelId = inputData.getString(KEY_MODEL_ID) ?: return Result.failure()
        val descriptor = ModelCatalog.byId(modelId) ?: return Result.failure()
        val dir = File(applicationContext.filesDir, "models").apply { mkdirs() }
        val partFile = File(dir, descriptor.fileName + ".part")
        val finalFile = File(dir, descriptor.fileName)

        persist(descriptor, ModelState.DOWNLOADING, partFile.length(), null, null)
        var lastPersisted = 0L
        val outcome = HttpModelFetcher(HttpClients.default()).fetch(
            descriptor = descriptor,
            partFile = partFile,
            finalFile = finalFile,
            onProgress = { done, total ->
                DownloadBus.progress(modelId, done, total)
                if (done - lastPersisted >= persistStep(total) || done >= total) {
                    lastPersisted = done
                    persist(descriptor, ModelState.DOWNLOADING, done, null, null)
                }
            },
            isCancelled = { isStopped },
            onVerifying = {
                DownloadBus.verifying(modelId, descriptor.sizeBytes)
                persist(descriptor, ModelState.VERIFYING, descriptor.sizeBytes, null, null)
            },
        )
        return when (outcome) {
            is HttpModelFetcher.Result.Installed -> {
                persist(descriptor, ModelState.INSTALLED, outcome.bytes, finalFile.absolutePath, null)
                DownloadBus.installed(modelId)
                Result.success(Data.Builder().putString(KEY_MODEL_ID, modelId).build())
            }

            is HttpModelFetcher.Result.Failed -> {
                // Partial files are kept for resume; only retry transient failures.
                if (isStopped) {
                    // The user cancelled (or the system stopped us): a paused row, not a failure.
                    DownloadBus.clear(modelId)
                    persist(descriptor, ModelState.PAUSED, partFile.length(), null, outcome.message)
                    Result.failure()
                } else {
                    persist(descriptor, ModelState.FAILED, partFile.length(), null, outcome.message)
                    DownloadBus.failed(modelId, outcome.reason)
                    if (outcome.reason == DownloadFailure.NO_NETWORK) Result.retry() else Result.failure()
                }
            }
        }
    }

    /** Writing on every 64 KiB chunk would hammer the database; ~2% is enough for a progress row. */
    private fun persistStep(total: Long): Long = if (total > 0) (total / 50).coerceAtLeast(1L) else Long.MAX_VALUE

    private suspend fun persist(
        descriptor: ModelDescriptor,
        state: ModelState,
        bytes: Long,
        localPath: String?,
        error: String?,
    ) {
        DownloadBus.persist(
            InstalledModel(
                modelId = descriptor.id,
                version = descriptor.version,
                state = state,
                bytesDownloaded = bytes,
                totalBytes = descriptor.sizeBytes,
                localPath = localPath,
                lastError = error,
            ),
        )
    }

    companion object {
        const val KEY_MODEL_ID = "model_id"
    }
}
