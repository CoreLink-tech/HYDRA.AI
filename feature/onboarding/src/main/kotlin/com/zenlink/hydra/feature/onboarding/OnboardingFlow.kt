package com.zenlink.hydra.feature.onboarding

import com.zenlink.hydra.core.device.TierRecommender
import com.zenlink.hydra.core.model.DeviceProfile
import com.zenlink.hydra.core.model.DownloadNetworkMode
import com.zenlink.hydra.core.model.ModelCatalog
import com.zenlink.hydra.core.model.ModelDescriptor
import com.zenlink.hydra.core.model.TierRecommendation

/** Onboarding steps in order. The app shows onboarding first until [OnboardingStep.DONE]. */
enum class OnboardingStep { WELCOME, DEVICE_CHECK, RECOMMENDED, DOWNLOADING, FIRST_CHAT, DONE }

data class OnboardingState(
    val step: OnboardingStep = OnboardingStep.WELCOME,
    val profile: DeviceProfile? = null,
    val recommendation: TierRecommendation? = null,
    /** The model the user chose (defaults to the recommended tier's free model). */
    val chosenModelId: String? = null,
    val downloadFraction: Float = 0f,
    val error: String? = null,
    /** True until the user picks a network, so nothing is downloaded before they are asked. */
    val awaitingNetworkChoice: Boolean = false,
    val pendingMode: DownloadNetworkMode = DownloadNetworkMode.WIFI_ONLY,
    /** Non-null while the queued job cannot run on the allowed network yet. */
    val waiting: String? = null,
)

/** Pure step machine. Keeps the rules testable on the JVM with no Android types. */
object OnboardingFlow {

    fun onDeviceChecked(state: OnboardingState, profile: DeviceProfile): OnboardingState {
        val rec = TierRecommender.recommend(profile, ModelCatalog.all)
        val fallback = ModelCatalog.all.firstOrNull { it.tier == rec.recommended }?.id
            ?: ModelCatalog.FREE_MODEL_ID
        return state.copy(
            step = OnboardingStep.RECOMMENDED,
            profile = profile,
            recommendation = rec,
            chosenModelId = fallback,
            error = null,
        )
    }

    fun chooseModel(state: OnboardingState, modelId: String): OnboardingState {
        val d = ModelCatalog.byId(modelId) ?: return state.copy(error = "Unknown model.")
        val fits = state.recommendation?.fitting?.contains(d.tier) ?: false
        return if (!fits) state.copy(error = "This model is too large for this phone.")
        else state.copy(chosenModelId = modelId, error = null)
    }

    /**
     * Tapping Download never queues bytes by itself: it opens the network question first.
     * The view-model calls [confirmNetworkChoice] to actually start.
     */
    fun startDownload(state: OnboardingState): OnboardingState {
        if (state.step != OnboardingStep.RECOMMENDED) return state
        if (state.chosenModelId == null) return state.copy(error = "Pick a model first.")
        return state.copy(
            step = OnboardingStep.DOWNLOADING,
            downloadFraction = 0f,
            error = null,
            awaitingNetworkChoice = true,
            waiting = null,
        )
    }

    fun selectNetworkMode(state: OnboardingState, mode: DownloadNetworkMode): OnboardingState =
        state.copy(pendingMode = mode)

    /** The user picked a network: clear the question so the view-model may start the download. */
    fun confirmNetworkChoice(state: OnboardingState): OnboardingState =
        state.copy(awaitingNetworkChoice = false)

    /** Backed out of the question: nothing was queued, so return to the model list. */
    fun dismissNetworkChoice(state: OnboardingState): OnboardingState =
        state.copy(awaitingNetworkChoice = false, step = OnboardingStep.RECOMMENDED)

    /** Wording for the network question, reused from the download layer so both screens agree. */
    fun networkChoices(): List<DownloadNetworkMode> = DownloadNetworkMode.entries

    fun onProgress(state: OnboardingState, fraction: Float): OnboardingState =
        if (state.step == OnboardingStep.DOWNLOADING && !state.awaitingNetworkChoice) {
            state.copy(downloadFraction = fraction.coerceIn(0f, 1f))
        } else {
            state
        }

    fun onDownloadFinished(state: OnboardingState): OnboardingState =
        if (state.step == OnboardingStep.DOWNLOADING) state.copy(step = OnboardingStep.FIRST_CHAT, downloadFraction = 1f) else state

    fun onDownloadFailed(state: OnboardingState, reason: String): OnboardingState =
        state.copy(
            step = OnboardingStep.RECOMMENDED,
            error = reason,
            awaitingNetworkChoice = false,
            waiting = null,
            downloadFraction = 0f,
        )

    fun finish(state: OnboardingState): OnboardingState =
        if (state.step == OnboardingStep.FIRST_CHAT) state.copy(step = OnboardingStep.DONE) else state

    fun selectedDescriptor(state: OnboardingState): ModelDescriptor? = state.chosenModelId?.let { ModelCatalog.byId(it) }
}
