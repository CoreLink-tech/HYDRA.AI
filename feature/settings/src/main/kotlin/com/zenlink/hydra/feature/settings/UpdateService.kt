package com.zenlink.hydra.feature.settings

import com.zenlink.hydra.core.model.UpdateInfo
import java.io.File

/**
 * Debug-build update plumbing, implemented in `:app` so this module stays free of Android intents.
 * Release builds pass null, which hides the whole "Check for update" section.
 */
interface UpdateService {
    val currentVersionName: String
    val currentVersionCode: Int
    suspend fun check(): Result<UpdateInfo>
    suspend fun download(info: UpdateInfo, onProgress: (Int) -> Unit): Result<File>
    fun openInstaller(file: File): Boolean
}

data class UpdateUiState(
    val busy: Boolean = false,
    val progress: Int? = null,
    val message: String? = null,
    val readyToInstall: File? = null,
)
