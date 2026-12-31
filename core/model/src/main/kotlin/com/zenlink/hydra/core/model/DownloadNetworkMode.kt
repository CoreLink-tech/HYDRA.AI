package com.zenlink.hydra.core.model

/**
 * Which connection a model download is allowed to use. Chosen by the user for every download,
 * because model files are hundreds of MB to several GB.
 */
enum class DownloadNetworkMode(val label: String, val detail: String) {
    WIFI_ONLY("Wi-Fi only", "Waits for Wi-Fi. Never uses mobile data."),
    DATA_ONLY("Mobile data only", "Uses mobile data. Does not wait for Wi-Fi."),
    WIFI_OR_DATA("Wi-Fi or mobile data", "Starts on whichever connection is available."),
}

object DownloadNetworkModes {
    const val LEGACY_WIFI_ONLY_KEY = "wifi_only_downloads"

    /**
     * Reads the stored mode. Older builds only persisted a Wi-Fi-only boolean, so when the new key
     * is absent the legacy value decides: "false" meant the user already allowed mobile data.
     */
    fun fromStorage(raw: String?, legacyWifiOnly: String?): DownloadNetworkMode {
        raw?.let { stored ->
            DownloadNetworkMode.entries.firstOrNull { it.name == stored }?.let { return it }
        }
        return when (legacyWifiOnly) {
            "false" -> DownloadNetworkMode.WIFI_OR_DATA
            else -> DownloadNetworkMode.WIFI_ONLY
        }
    }
}
