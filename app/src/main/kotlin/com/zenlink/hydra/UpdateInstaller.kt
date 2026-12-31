package com.zenlink.hydra

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/**
 * Hands a downloaded APK to Android's package installer.
 *
 * Only debug builds can reach this: REQUEST_INSTALL_PACKAGES and the FileProvider are declared in
 * app/src/debug/AndroidManifest.xml, so the release APK contains neither. See SECURITY.md.
 */
object UpdateInstaller {

    fun intentFor(context: Context, apk: File): Intent {
        // A file:// URI throws FileUriExposedException on API 24+, so share through the provider.
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, CONTENT_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /** False when no installer can take the APK, so the UI can say so instead of appearing stuck. */
    fun open(context: Context, apk: File): Boolean =
        runCatching {
            context.startActivity(intentFor(context, apk))
            true
        }.getOrDefault(false)

    private const val CONTENT_TYPE = "application/vnd.android.package-archive"
}
