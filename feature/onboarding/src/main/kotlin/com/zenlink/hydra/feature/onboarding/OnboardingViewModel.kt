package com.zenlink.hydra.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zenlink.hydra.core.database.repo.SettingsRepository
import com.zenlink.hydra.core.download.DownloadBus
import com.zenlink.hydra.core.download.ModelDownloads
import com.zenlink.hydra.core.download.NetworkPolicy
import com.zenlink.hydra.core.model.DeviceProfile
import com.zenlink.hydra.core.model.DownloadEvent
import com.zenlink.hydra.core.model.DownloadFailure
import com.zenlink.hydra.core.model.DownloadNetworkMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Drives the onboarding steps. Completion is stored in the encrypted settings table. */
class OnboardingViewModel(
    private val settings: SettingsRepository,
    private val downloads: ModelDownloads,
    private val deviceProfile: () -> DeviceProfile,
    private val rememberedMode: suspend () -> DownloadNetworkMode,
    private val onFinished: () -> Unit,
) : ViewModel() {

    private val _state = MutableStateFlow(OnboardingState())
    val state: StateFlow<OnboardingState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            downloads.events.collect { event ->
                val chosen = _state.value.chosenModelId ?: return@collect
                if (_state.value.step != OnboardingStep.DOWNLOADING) return@collect
                when (event) {
                    is DownloadEvent.Progress -> if (event.modelId == chosen && event.total > 0) {
                        _state.update {
                            OnboardingFlow.onProgress(it, event.downloaded.toFloat() / event.total)
                        }
                    }

                    is DownloadEvent.Installed -> if (event.modelId == chosen) {
                        _state.update { OnboardingFlow.onDownloadFinished(it) }
                    }

                    is DownloadEvent.Failed -> if (event.modelId == chosen) {
                        _state.update { OnboardingFlow.onDownloadFailed(it, failureText(it, event)) }
                    }

                    is DownloadEvent.Verifying -> Unit
                }
            }
        }
        // Snapshots, not events, answer "why is this still 0%": a hot stream nobody was listening to
        // when the job was queued would leave this screen silent forever.
        viewModelScope.launch {
            downloads.snapshots.collect { live ->
                _state.update { state ->
                    if (state.step != OnboardingStep.DOWNLOADING) return@update state
                    val snap = state.chosenModelId?.let { live[it] }
                    val text = if (snap?.phase == DownloadBus.Phase.WAITING_FOR_NETWORK) {
                        NetworkPolicy.waitingText(snap?.reason)
                    } else {
                        null
                    }
                    if (state.waiting == text) state else state.copy(waiting = text)
                }
            }
        }
    }

    /** Step 1: runs the device check and moves to the recommendation screen. */
    fun runDeviceCheck() {
        _state.update { OnboardingFlow.onDeviceChecked(it.copy(step = OnboardingStep.DEVICE_CHECK), deviceProfile()) }
    }

    fun begin() = _state.update { it.copy(step = OnboardingStep.DEVICE_CHECK) }

    fun choose(modelId: String) = _state.update { OnboardingFlow.chooseModel(it, modelId) }

    /** Step 3: asks which network this download may use. Nothing is queued yet. */
    fun download() {
        val next = OnboardingFlow.startDownload(_state.value)
        _state.value = next
        if (!next.awaitingNetworkChoice) return
        viewModelScope.launch {
            // Preselect what the user chose last time, but still require an explicit answer.
            _state.update { OnboardingFlow.selectNetworkMode(it, rememberedMode()) }
        }
    }

    fun selectNetworkMode(mode: DownloadNetworkMode) {
        _state.update { OnboardingFlow.selectNetworkMode(it, mode) }
    }

    fun dismissNetworkChoice() {
        _state.update { OnboardingFlow.dismissNetworkChoice(it) }
    }

    /** Step 3 continued: starts the download on the chosen network and remembers it as the default. */
    fun confirmNetworkChoice() {
        val current = _state.value
        if (!current.awaitingNetworkChoice) return
        val d = OnboardingFlow.selectedDescriptor(current) ?: return
        _state.update { OnboardingFlow.confirmNetworkChoice(it) }
        downloads.start(d, current.pendingMode)
        viewModelScope.launch { settings.setDownloadNetworkMode(current.pendingMode) }
    }

    /** Step 4: marks onboarding done and hands over to the chat. */
    fun finish() {
        val chosen = _state.value.chosenModelId
        _state.update { OnboardingFlow.finish(it.copy(step = OnboardingStep.FIRST_CHAT)) }
        viewModelScope.launch {
            chosen?.let { settings.setActiveModel(it) }
            settings.setOnboardingComplete(true)
            onFinished()
        }
    }

    private fun failureText(state: OnboardingState, event: DownloadEvent.Failed): String {
        val mode = state.pendingMode
        return when (event.reason) {
            DownloadFailure.NO_NETWORK ->
                if (mode == DownloadNetworkMode.WIFI_ONLY) {
                    "No Wi-Fi connection. Allow mobile data and try again."
                } else {
                    "No connection. Try again when you are online."
                }

            DownloadFailure.WAITING_FOR_WIFI -> "Waiting for Wi-Fi. You can allow mobile data instead."
            DownloadFailure.WAITING_FOR_MOBILE_DATA -> "Waiting for mobile data. You can allow Wi-Fi instead."
            DownloadFailure.NOT_ENOUGH_STORAGE -> "Not enough free storage for this model."
            DownloadFailure.CHECKSUM_MISMATCH -> "The file did not match its checksum. Try again."
            else -> "The download did not finish. Try again."
        }
    }
}
