package com.zenlink.hydra.core.download

import com.zenlink.hydra.core.model.InstalledModel

/**
 * Optional persistence hook for download progress. The download layer must not depend on
 * `:core:database`, so the app installs an adapter that writes into its model repository.
 * Without it the UI can only show progress while a screen happens to be listening.
 */
interface DownloadRecordStore {
    suspend fun save(record: InstalledModel)

    /** Drops the row when the file is deleted, so the screen cannot claim a missing file is installed. */
    suspend fun forget(modelId: String)
}
