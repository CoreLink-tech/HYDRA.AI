package com.zenlink.hydra.core.download

import com.zenlink.hydra.core.model.DownloadFailure
import com.zenlink.hydra.core.model.DownloadNetworkMode

/** Storage checks before a download starts. Thresholds are deliberate, see NOTES.md. */
object StoragePolicy {
    /** Keep this much free after the download, so the phone never runs out mid-use. */
    const val SAFETY_MARGIN_BYTES: Long = 1L shl 30 // 1 GiB

    /** Warn when free space after the download would fall below this. */
    const val WARN_FREE_BYTES: Long = 3L shl 30 // 3 GiB

    enum class Verdict { OK, WARN_LOW_SPACE, BLOCKED_INSUFFICIENT }

    fun check(freeBytes: Long, modelBytes: Long, alreadyHaveBytes: Long = 0L): Verdict {
        val needed = (modelBytes - alreadyHaveBytes).coerceAtLeast(0L)
        val afterDownload = freeBytes - needed
        return when {
            afterDownload < SAFETY_MARGIN_BYTES -> Verdict.BLOCKED_INSUFFICIENT
            afterDownload < WARN_FREE_BYTES -> Verdict.WARN_LOW_SPACE
            else -> Verdict.OK
        }
    }
}

/**
 * Whether a download may run right now under the network mode the user picked. Pure logic: the
 * Android side feeds it live connectivity, the UI feeds it the reason to show before enqueuing.
 */
object NetworkPolicy {
    enum class Decision { PROCEED, WAIT_FOR_WIFI, WAIT_FOR_MOBILE_DATA, NO_CONNECTION }

    fun decide(mode: DownloadNetworkMode, onWifi: Boolean, onCellular: Boolean): Decision = when (mode) {
        DownloadNetworkMode.WIFI_ONLY -> when {
            onWifi -> Decision.PROCEED
            onCellular -> Decision.WAIT_FOR_WIFI
            else -> Decision.NO_CONNECTION
        }

        DownloadNetworkMode.DATA_ONLY -> when {
            onCellular -> Decision.PROCEED
            onWifi -> Decision.WAIT_FOR_MOBILE_DATA
            else -> Decision.NO_CONNECTION
        }

        DownloadNetworkMode.WIFI_OR_DATA -> when {
            onWifi || onCellular -> Decision.PROCEED
            else -> Decision.NO_CONNECTION
        }
    }

    /** The failure the UI should name while the job sits in WorkManager waiting for a network. */
    fun blockingFailure(decision: Decision): DownloadFailure? = when (decision) {
        Decision.PROCEED -> null
        Decision.WAIT_FOR_WIFI -> DownloadFailure.WAITING_FOR_WIFI
        Decision.WAIT_FOR_MOBILE_DATA -> DownloadFailure.WAITING_FOR_MOBILE_DATA
        Decision.NO_CONNECTION -> DownloadFailure.NO_NETWORK
    }

    /** Shared wording for "queued but not moving", so no screen can show a bare, silent 0%. */
    fun waitingText(reason: DownloadFailure?): String = when (reason) {
        DownloadFailure.WAITING_FOR_WIFI ->
            "Waiting for Wi-Fi. It starts on its own when a Wi-Fi network appears."

        DownloadFailure.WAITING_FOR_MOBILE_DATA ->
            "Waiting for mobile data. It starts on its own when mobile data is available."

        DownloadFailure.NO_NETWORK ->
            "No connection yet. It starts on its own once you are back online."

        else -> "Waiting for the network you allowed for this download."
    }

    /** Warn before a multi-gigabyte file is committed to a metered connection. Null means no warning. */
    fun dataWarning(mode: DownloadNetworkMode): String? = when (mode) {
        DownloadNetworkMode.WIFI_ONLY -> null
        else -> "Model files are several GB. Downloading on mobile data can use a lot of your plan."
    }
}
