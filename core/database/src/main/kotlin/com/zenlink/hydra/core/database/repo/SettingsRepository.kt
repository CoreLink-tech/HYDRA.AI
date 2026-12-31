package com.zenlink.hydra.core.database.repo

import com.zenlink.hydra.core.database.dao.SettingDao
import com.zenlink.hydra.core.database.entities.SettingEntity
import com.zenlink.hydra.core.model.AppSettings
import com.zenlink.hydra.core.model.DownloadNetworkMode
import com.zenlink.hydra.core.model.DownloadNetworkModes
import com.zenlink.hydra.core.model.PerformanceMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class SettingsRepository(private val dao: SettingDao) {

    fun observe(): Flow<AppSettings> = dao.observeAll().map { rows ->
        val map = rows.associate { it.key to it.value }
        AppSettings(
            downloadNetworkMode = DownloadNetworkModes.fromStorage(
                raw = map[KEY_NETWORK_MODE],
                legacyWifiOnly = map[DownloadNetworkModes.LEGACY_WIFI_ONLY_KEY],
            ),
            crashReportingOptIn = map[KEY_CRASH_OPT_IN]?.toBoolean() ?: false,
            activeModelId = map[KEY_ACTIVE_MODEL]?.takeIf { it.isNotBlank() },
            performanceMode = map[KEY_PERF]?.let { runCatching { PerformanceMode.valueOf(it) }.getOrNull() }
                ?: PerformanceMode.STANDARD,
            onboardingComplete = map[KEY_ONBOARDED]?.toBoolean() ?: false,
            lastChatId = map[KEY_LAST_CHAT]?.toLongOrNull()?.takeIf { it > 0 },
        )
    }

    /** Stores the mode for this and future downloads. The download screen still asks every time. */
    suspend fun setDownloadNetworkMode(mode: DownloadNetworkMode) = put(KEY_NETWORK_MODE, mode.name)
    suspend fun setCrashReporting(value: Boolean) = put(KEY_CRASH_OPT_IN, value.toString())
    suspend fun setActiveModel(modelId: String?) = put(KEY_ACTIVE_MODEL, modelId.orEmpty())
    suspend fun setPerformanceMode(mode: PerformanceMode) = put(KEY_PERF, mode.name)
    suspend fun setOnboardingComplete(value: Boolean) = put(KEY_ONBOARDED, value.toString())

    /** Which conversation to reopen next time. 0 clears it (stored, since values are strings). */
    suspend fun setLastChatId(chatId: Long?) = put(KEY_LAST_CHAT, (chatId ?: 0L).toString())

    private suspend fun put(key: String, value: String) = dao.put(SettingEntity(key, value))

    private companion object {
        const val KEY_NETWORK_MODE = "download_network_mode"
        const val KEY_CRASH_OPT_IN = "crash_reporting_opt_in"
        const val KEY_ACTIVE_MODEL = "active_model_id"
        const val KEY_PERF = "performance_mode"
        const val KEY_ONBOARDED = "onboarding_complete"
        const val KEY_LAST_CHAT = "last_chat_id"
    }
}
