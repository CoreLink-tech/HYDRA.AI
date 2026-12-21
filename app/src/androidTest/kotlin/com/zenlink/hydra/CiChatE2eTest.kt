package com.zenlink.hydra

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodes
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNode
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.waitUntil
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Full Android smoke path for CI: install -> launch -> choose/download model -> open chat ->
 * send hi -> wait for a completed local response. Screenshots and a timestamped log are copied
 * from the emulator by the workflow after this test finishes.
 */
@RunWith(AndroidJUnit4::class)
class CiChatE2eTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private lateinit var device: UiDevice
    private lateinit var artifactDir: File
    private val logLines = mutableListOf<String>()

    @Before
    fun setUp() {
        device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        artifactDir = File(
            InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
            "hydra-ci",
        ).apply { mkdirs() }
        log("TEST_START package=${InstrumentationRegistry.getInstrumentation().targetContext.packageName}")
        screenshot("00-launch")
    }

    @After
    fun tearDown() {
        screenshot("99-final")
        File(artifactDir, "app.log").writeText(logLines.joinToString("\n") + "\n")
    }

    @Test
    fun installDownloadModelAndReceiveChatResponse() {
        step("welcome screen") {
            waitForText("Check my phone")
            screenshot("01-welcome")
            composeRule.onNodeWithText("Check my phone").performClick()
        }

        step("model recommendation") {
            waitForText("Pick a model", timeoutMs = 30_000)
            screenshot("02-model-recommendation")
            waitForText("Choose Hydra Fast", timeoutMs = 30_000)
            composeRule.onNodeWithText("Choose Hydra Fast").performClick()
            screenshot("03-model-selected")
            composeRule.onNodeWithText("Download and continue").performClick()
        }

        step("model download") {
            waitForText("Downloading Hydra Fast", timeoutMs = 30_000)
            screenshot("04-download-started")
            waitForText("Your assistant is ready.", timeoutMs = 20 * 60 * 1000)
            screenshot("05-model-downloaded")
            composeRule.onNodeWithText("Start first chat").performClick()
        }

        step("chat page") {
            waitForTag("chat_input", timeoutMs = 30_000)
            screenshot("06-chat-ready")
            composeRule.onNode(hasTestTag("chat_input")).performTextInput("hi")
            screenshot("07-hi-entered")
            composeRule.onNodeWithContentDescription("Send message").assertIsDisplayed().performClick()
            log("SEND_MESSAGE text=hi")
            screenshot("08-response-started")
        }

        step("assistant response") {
            composeRule.waitUntil(timeoutMillis = 10 * 60 * 1000) {
                composeRule.onAllNodesWithText("Generated on this device").fetchSemanticsNodes().isNotEmpty()
            }
            val responseNodes = composeRule.onAllNodesWithText("Generated on this device").fetchSemanticsNodes()
            check(responseNodes.isNotEmpty()) { "Assistant completion marker was not found" }
            log("PASS assistant response received")
            screenshot("09-response-complete")
        }
    }

    private fun step(name: String, action: () -> Unit) {
        log("STEP_START $name")
        try {
            action()
            log("STEP_PASS $name")
        } catch (error: Throwable) {
            log("STEP_FAIL $name ${error.stackTraceToString()}")
            screenshot("failure-${name.replace(Regex("[^A-Za-z0-9]+"), "-")}")
            throw error
        }
    }

    private fun waitForText(text: String, timeoutMs: Long = 60_000) {
        composeRule.waitUntil(timeoutMillis = timeoutMs) {
            composeRule.onAllNodesWithText(text, substring = false).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
        log("VISIBLE text=$text")
    }

    private fun waitForTag(tag: String, timeoutMs: Long) {
        composeRule.waitUntil(timeoutMillis = timeoutMs) {
            composeRule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
        }
        log("VISIBLE tag=$tag")
    }

    private fun screenshot(name: String) {
        val path = File(artifactDir, "$name.png")
        runCatching {
            check(device.takeScreenshot(path)) { "Could not save screenshot $path" }
            log("SCREENSHOT ${path.name}")
        }.onFailure { log("SCREENSHOT_FAIL $name ${it.message}") }
    }

    private fun log(line: String) {
        val stamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US).format(Date())
        logLines += "$stamp $line"
        runCatching { File(artifactDir, "app.log").writeText(logLines.joinToString("\n") + "\n") }
        LogBridge.write(line)
    }

    private object LogBridge {
        fun write(line: String) {
            android.util.Log.i("HYDRA_CI_E2E", line)
        }
    }
}
