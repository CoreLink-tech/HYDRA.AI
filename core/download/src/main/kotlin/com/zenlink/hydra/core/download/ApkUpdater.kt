package com.zenlink.hydra.core.download

import android.content.Context
import com.zenlink.hydra.core.model.UpdateInfo
import com.zenlink.hydra.core.model.UpdateInfoParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File

/**
 * Finds and fetches a newer APK from this repository's GitHub Releases, pre-releases included.
 *
 * Handing the file to Android's installer is deliberately *not* done here: that needs
 * REQUEST_INSTALL_PACKAGES and a FileProvider, which only debug builds declare (see
 * app/src/debug/AndroidManifest.xml), and this module is compiled into release builds too.
 */
class ApkUpdater(
    private val context: Context,
    private val repoSlug: String = DEFAULT_REPO,
) {

    private val client = HttpClients.default()

    suspend fun check(): Result<UpdateInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("https://api.github.com/repos/$repoSlug/releases?per_page=100")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", USER_AGENT)
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("GitHub replied ${response.code}")
                UpdateInfoParser.newestApk(response.body?.string().orEmpty())
                    ?: error("no installable APK in any release")
            }
        }
    }

    /** Streams into the cache dir and verifies the published sha256 before handing the file back. */
    suspend fun download(info: UpdateInfo, onProgress: (Int) -> Unit): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(context.cacheDir, UPDATE_DIR).apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() }
                val target = File(dir, info.assetName.ifBlank { "update.apk" })
                val request = Request.Builder()
                    .url(info.downloadUrl)
                    .header("User-Agent", USER_AGENT)
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) error("GitHub replied ${response.code}")
                    val body = response.body ?: error("empty response")
                    val expected = response.header("Content-Length")?.toLongOrNull() ?: info.sizeBytes
                    body.byteStream().use { input ->
                        target.outputStream().use { output ->
                            val buffer = ByteArray(1 shl 16)
                            var written = 0L
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                written += read
                                if (expected > 0L) {
                                    onProgress(((written * 100L) / expected).toInt().coerceIn(0, 100))
                                }
                            }
                        }
                    }
                    verify(info, target)
                    target
                }
            }
        }

    private fun verify(info: UpdateInfo, file: File) {
        if (!file.exists() || file.length() == 0L) error("the downloaded file is empty")
        val expected = info.sha256 ?: return // GitHub published no digest for this asset
        if (!Integrity.matches(Integrity.sha256(file), expected)) {
            file.delete()
            error("the update did not match its published checksum")
        }
    }

    companion object {
        const val DEFAULT_REPO = "CoreLink-tech/HYDRA.AI"
        const val UPDATE_DIR = "apk-updates"
        private const val USER_AGENT = "Hydra.AI-Updater"
    }
}
