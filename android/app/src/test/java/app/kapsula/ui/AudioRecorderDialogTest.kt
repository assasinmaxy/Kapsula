package app.kapsula.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class AudioRecorderDialogTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun opensWithoutAutoStartAndTransitionsStartPauseResumeStop() {
        var recording by mutableStateOf(false)
        var paused by mutableStateOf(false)
        var startCalls = 0
        var pauseCalls = 0
        var resumeCalls = 0
        var stopCalls = 0
        var cancelCalls = 0

        composeRule.setContent {
            MaterialTheme {
                AudioRecorderDialog(
                    recording = recording,
                    paused = paused,
                    onStart = {
                        startCalls++
                        recording = true
                        paused = false
                    },
                    onPause = {
                        pauseCalls++
                        paused = true
                    },
                    onResume = {
                        resumeCalls++
                        paused = false
                    },
                    onStop = { stopCalls++ },
                    onCancel = { cancelCalls++ }
                )
            }
        }

        // Dialog opens without starting recording automatically.
        composeRule.waitForIdle()
        assertEquals(0, startCalls)
        composeRule.onNodeWithText("Start").assertIsDisplayed().assertIsEnabled()
        composeRule.onNodeWithText("Stop").assertIsDisplayed().assertIsNotEnabled()

        // Start -> recording begins, button switches to Pause, Stop becomes enabled.
        composeRule.onNodeWithText("Start").performClick()
        composeRule.waitForIdle()
        assertEquals(1, startCalls)
        composeRule.onNodeWithText("Pause").assertIsDisplayed().assertIsEnabled()
        composeRule.onNodeWithText("Stop").assertIsEnabled()

        // Pause -> recording paused, button switches to Resume.
        composeRule.onNodeWithText("Pause").performClick()
        composeRule.waitForIdle()
        assertEquals(1, pauseCalls)
        composeRule.onNodeWithText("Resume").assertIsDisplayed().assertIsEnabled()

        // Resume -> recording continues, button switches back to Pause.
        composeRule.onNodeWithText("Resume").performClick()
        composeRule.waitForIdle()
        assertEquals(1, resumeCalls)
        composeRule.onNodeWithText("Pause").assertIsDisplayed().assertIsEnabled()

        // Stop -> triggers onStop.
        composeRule.onNodeWithText("Stop").performClick()
        composeRule.waitForIdle()
        assertEquals(1, stopCalls)
        assertEquals(0, cancelCalls)
    }

    @Test
    fun cancelInvokesOnCancel() {
        var cancelCalls = 0
        composeRule.setContent {
            MaterialTheme {
                AudioRecorderDialog(
                    recording = false,
                    paused = false,
                    onStart = {},
                    onPause = {},
                    onResume = {},
                    onStop = {},
                    onCancel = { cancelCalls++ }
                )
            }
        }

        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()
        assertEquals(1, cancelCalls)
    }
}
