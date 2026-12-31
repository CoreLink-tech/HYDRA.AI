package com.zenlink.hydra.core.model

enum class PerformanceMode(val threads: Int, val maxNewTokens: Int) {
    /** Fewer threads and shorter replies so the phone stays cool and the battery lasts. */
    COOL(threads = 2, maxNewTokens = 384),
    STANDARD(threads = 4, maxNewTokens = 768),
}

data class AppSettings(
    val downloadNetworkMode: DownloadNetworkMode = DownloadNetworkMode.WIFI_ONLY,
    /** Crash reporting is off until the user opts in. Prompts are never reported. */
    val crashReportingOptIn: Boolean = false,
    val activeModelId: String? = null,
    val performanceMode: PerformanceMode = PerformanceMode.STANDARD,
    val onboardingComplete: Boolean = false,
    /** Conversation to reopen when the chat screen opens. Null only before the first chat. */
    val lastChatId: Long? = null,
) {
    /** Derived, not stored: the old boolean switch means exactly [DownloadNetworkMode.WIFI_ONLY]. */
    val wifiOnlyDownloads: Boolean get() = downloadNetworkMode == DownloadNetworkMode.WIFI_ONLY
}
