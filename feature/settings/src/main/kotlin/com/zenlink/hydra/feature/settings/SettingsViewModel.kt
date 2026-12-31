package com.zenlink.hydra.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zenlink.hydra.core.database.repo.SettingsRepository
import com.zenlink.hydra.core.download.ModelDownloads
import com.zenlink.hydra.core.model.AppSettings
import com.zenlink.hydra.core.model.ByteFormat
import com.zenlink.hydra.core.model.DownloadNetworkMode
import com.zenlink.hydra.core.model.ModelCatalog
import com.zenlink.hydra.core.model.UpdateDecision
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val notice: String? = null,
    val deleteConfirmOpen: Boolean = false,
)

/** Holds the settings toggles and the delete-all flow. Rules come from [SettingsPlanner]. */
class SettingsViewModel(
    private val settings: SettingsRepository,
    private val downloads: ModelDownloads,
    private val wipeLocalData: suspend () -> Unit,
    observed: kotlinx.coroutines.flow.Flow<AppSettings>,
    private val updates: UpdateService? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    private val _update = MutableStateFlow(UpdateUiState())
    val update: StateFlow<UpdateUiState> = _update.asStateFlow()

    /** Debug builds only: null service means the section is not shown at all. */
    val updateAvailable: Boolean get() = updates != null

    init {
        viewModelScope.launch {
            observed.collect { s -> _state.update { it.copy(settings = s) } }
        }
    }

    /**
     * Checks GitHub Releases (pre-releases included) and, when something newer exists, downloads it
     * and verifies the published checksum before offering the installer.
     */
    fun checkForUpdate() {
        val service = updates ?: return
        viewModelScope.launch {
            _update.value = UpdateUiState(busy = true, message = "Checking GitHub Releases…")
            service.check()
                .onFailure { _update.value = UpdateUiState(message = "Update check failed: ${it.message}") }
                .onSuccess { info ->
                    if (!UpdateDecision.shouldOffer(info, service.currentVersionName, service.currentVersionCode)) {
                        _update.value = UpdateUiState(
                            message = "Already on the newest build (${service.currentVersionName}).",
                        )
                        return@onSuccess
                    }
                    _update.value = UpdateUiState(
                        busy = true,
                        progress = 0,
                        message = "New build ${info.versionName} (${ByteFormat.human(info.sizeBytes)}) — downloading…",
                    )
                    service.download(info) { percent ->
                        _update.update { it.copy(progress = percent) }
                    }.onSuccess { file ->
                        _update.value = UpdateUiState(
                            message = "Ready. Install ${info.versionName} — keep the app data when asked.",
                            readyToInstall = file,
                        )
                    }.onFailure {
                        _update.value = UpdateUiState(message = "Download failed: ${it.message}")
                    }
                }
        }
    }

    fun installUpdate() {
        val service = updates ?: return
        val file = _update.value.readyToInstall ?: return
        val opened = service.openInstaller(file)
        _update.update {
            it.copy(
                busy = false,
                message = if (opened) {
                    "Installer opened. Choose Update, not Uninstall, so the chats and model stay."
                } else {
                    "No app on this phone can install an APK."
                },
            )
        }
    }

    fun setDownloadNetworkMode(mode: DownloadNetworkMode) =
        viewModelScope.launch { settings.setDownloadNetworkMode(mode) }

    fun setCrashReporting(value: Boolean) = viewModelScope.launch { settings.setCrashReporting(value) }

    fun openDeleteConfirm() = _state.update { it.copy(deleteConfirmOpen = true) }

    fun closeDeleteConfirm() = _state.update { it.copy(deleteConfirmOpen = false) }

    /** Deletes models and local data after the user types DELETE (checked in the screen). */
    fun deleteAll(onDone: () -> Unit) {
        viewModelScope.launch {
            ModelCatalog.all.forEach { downloads.delete(it.id) }
            wipeLocalData()
            _state.update { it.copy(deleteConfirmOpen = false, notice = "All local data was deleted.") }
            onDone()
        }
    }
}
