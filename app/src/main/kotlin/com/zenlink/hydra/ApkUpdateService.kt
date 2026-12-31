package com.zenlink.hydra

import android.content.Context
import com.zenlink.hydra.core.download.ApkUpdater
import com.zenlink.hydra.core.model.UpdateInfo
import com.zenlink.hydra.feature.settings.UpdateService
import java.io.File

/** Debug-only bridge between the settings screen and the APK updater. */
class ApkUpdateService(context: Context) : UpdateService {

    private val appContext = context.applicationContext
    private val updater = ApkUpdater(appContext)

    override val currentVersionName: String get() = BuildConfig.VERSION_NAME
    override val currentVersionCode: Int get() = BuildConfig.VERSION_CODE

    override suspend fun check(): Result<UpdateInfo> = updater.check()

    override suspend fun download(info: UpdateInfo, onProgress: (Int) -> Unit): Result<File> =
        updater.download(info, onProgress)

    override fun openInstaller(file: File): Boolean = UpdateInstaller.open(appContext, file)
}
