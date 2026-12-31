package com.zenlink.hydra.feature.onboarding

import com.zenlink.hydra.core.model.DeviceProfile
import com.zenlink.hydra.core.model.DownloadNetworkMode
import com.zenlink.hydra.core.model.ModelCatalog
import com.zenlink.hydra.core.model.ThermalState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class OnboardingFlowTest {

    private val capable = DeviceProfile(
        totalRamMb = 12000, freeStorageMb = 20000, androidSdk = 34, primaryAbi = "arm64-v8a",
        supportedAbis = listOf("arm64-v8a"), thermal = ThermalState.NONE, batteryPercent = 80,
        charging = false, isLowRamDevice = false,
    )

    @Test
    fun happyPathWalksEveryStepInOrder() {
        var s = OnboardingState()
        s = OnboardingFlow.onDeviceChecked(s, capable)
        assertEquals(OnboardingStep.RECOMMENDED, s.step)
        assertNotNull(s.chosenModelId)
        s = OnboardingFlow.startDownload(s)
        assertEquals(OnboardingStep.DOWNLOADING, s.step)
        s = OnboardingFlow.confirmNetworkChoice(s)
        s = OnboardingFlow.onProgress(s, 0.5f)
        assertEquals(0.5f, s.downloadFraction, 0.0001f)
        s = OnboardingFlow.onDownloadFinished(s)
        assertEquals(OnboardingStep.FIRST_CHAT, s.step)
        s = OnboardingFlow.finish(s)
        assertEquals(OnboardingStep.DONE, s.step)
    }

    /** Nobody should be billed for a gigabyte of mobile data by a single tap. */
    @Test
    fun downloadAsksWhichNetworkBeforeAnythingIsQueued() {
        val asked = OnboardingFlow.startDownload(OnboardingFlow.onDeviceChecked(OnboardingState(), capable))
        assertEquals(OnboardingStep.DOWNLOADING, asked.step)
        assertTrue(asked.awaitingNetworkChoice)
        assertEquals(DownloadNetworkMode.WIFI_ONLY, asked.pendingMode)
        assertEquals(0f, asked.downloadFraction, 0.0001f)
    }

    @Test
    fun progressIsIgnoredWhileTheNetworkQuestionIsStillOpen() {
        val asked = OnboardingFlow.startDownload(OnboardingFlow.onDeviceChecked(OnboardingState(), capable))
        val moved = OnboardingFlow.onProgress(asked, 0.9f)
        assertEquals(0f, moved.downloadFraction, 0.0001f)
    }

    @Test
    fun pickingAModeKeepsAskingUntilItIsConfirmed() {
        val asked = OnboardingFlow.startDownload(OnboardingFlow.onDeviceChecked(OnboardingState(), capable))
        val picked = OnboardingFlow.selectNetworkMode(asked, DownloadNetworkMode.WIFI_OR_DATA)
        assertEquals(DownloadNetworkMode.WIFI_OR_DATA, picked.pendingMode)
        assertTrue(picked.awaitingNetworkChoice)
        val confirmed = OnboardingFlow.confirmNetworkChoice(picked)
        assertFalse(confirmed.awaitingNetworkChoice)
        assertEquals(OnboardingStep.DOWNLOADING, confirmed.step)
    }

    @Test
    fun backingOutOfTheQuestionLeavesNothingQueued() {
        val asked = OnboardingFlow.startDownload(OnboardingFlow.onDeviceChecked(OnboardingState(), capable))
        val dismissed = OnboardingFlow.dismissNetworkChoice(asked)
        assertEquals(OnboardingStep.RECOMMENDED, dismissed.step)
        assertFalse(dismissed.awaitingNetworkChoice)
        assertNull(dismissed.waiting)
    }

    @Test
    fun failureReturnsToTheModelListAndClearsThePendingQuestion() {
        val asked = OnboardingFlow.startDownload(OnboardingFlow.onDeviceChecked(OnboardingState(), capable))
        val failed = OnboardingFlow.onDownloadFailed(
            OnboardingFlow.confirmNetworkChoice(asked).copy(waiting = "Waiting for Wi-Fi."),
            "Checksum mismatch",
        )
        assertEquals(OnboardingStep.RECOMMENDED, failed.step)
        assertFalse(failed.awaitingNetworkChoice)
        assertNull(failed.waiting)
        assertEquals(0f, failed.downloadFraction, 0.0001f)
    }

    @Test
    fun theOfferedModesAreTheWholeEnum() {
        assertEquals(DownloadNetworkMode.entries.toList(), OnboardingFlow.networkChoices())
    }

    @Test
    fun downloadCannotStartBeforeRecommendations() {
        val s = OnboardingFlow.startDownload(OnboardingState())
        assertEquals(OnboardingStep.WELCOME, s.step)
    }

    @Test
    fun failedDownloadReturnsToRecommendedWithReason() {
        val s0 = OnboardingFlow.startDownload(OnboardingFlow.onDeviceChecked(OnboardingState(), capable))
        val s = OnboardingFlow.onDownloadFailed(s0, "No network")
        assertEquals(OnboardingStep.RECOMMENDED, s.step)
        assertEquals("No network", s.error)
    }

    @Test
    fun unknownModelIsRejected() {
        val s = OnboardingFlow.onDeviceChecked(OnboardingState(), capable)
        assertEquals("Unknown model.", OnboardingFlow.chooseModel(s, "nope").error)
    }

    @Test
    fun finishOnlyFromFirstChat() {
        val s = OnboardingFlow.finish(OnboardingState(step = OnboardingStep.RECOMMENDED))
        assertEquals(OnboardingStep.RECOMMENDED, s.step)
    }

    @Test
    fun selectedDescriptorResolvesFromCatalogue() {
        val s = OnboardingFlow.onDeviceChecked(OnboardingState(), capable)
        assertEquals(ModelCatalog.byId(s.chosenModelId!!), OnboardingFlow.selectedDescriptor(s))
        assertNull(OnboardingFlow.selectedDescriptor(OnboardingState()))
    }
}
