package app.kapsula.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import app.kapsula.R
import app.kapsula.crypto.CryptoManager
import app.kapsula.crypto.OpenSslCrypto
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class LockScreenPinUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        OpenSslCrypto.activeIterations = 10_000
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("kapsula_secure_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @After
    fun tearDown() {
        OpenSslCrypto.activeIterations = OpenSslCrypto.DEFAULT_ITERATIONS
        runCatching { composeRule.waitForIdle() }
    }

    @Test
    fun onboardingPinShowsShortWarningFor4Or5DigitsHidesFor6AndAllows4DigitFinish() {
        val freshCrypto = CryptoManager(context, useKeyStore = false)
        var completed = false
        val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()

        composeRule.setContent {
            MaterialTheme {
                LockScreen(activity = activity, crypto = freshCrypto, onUnlocked = { completed = true })
            }
        }

        // Reach Step 3 (PIN setup)
        composeRule.onNodeWithText(context.getString(R.string.create_new_vault)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.vault_password_required_label))
            .performTextInput("VaultPass#2026")
        composeRule.onNodeWithText(context.getString(R.string.vault_password_repeat_label))
            .performTextInput("VaultPass#2026")
        composeRule.onNodeWithText(context.getString(R.string.create_key_continue))
            .performScrollTo()
            .performClick()

        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithText(context.getString(R.string.key_saved_continue))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(context.getString(R.string.key_saved_continue))
            .performScrollTo()
            .performClick()

        val pinLabel = context.getString(R.string.pin_label)
        val repeatPinLabel = context.getString(R.string.pin_repeat_label)

        // 3 digits -> no short warning (below hard minimum 4)
        composeRule.onNodeWithText(pinLabel).performScrollTo().performTextInput("123")
        assertTrue(
            composeRule.onAllNodesWithTag(ONBOARDING_PIN_LENGTH_WARNING_TAG)
                .fetchSemanticsNodes().isEmpty()
        )

        // 4 digits -> warning shown
        composeRule.onNodeWithText(pinLabel).performTextInput("4")
        composeRule.onNodeWithTag(ONBOARDING_PIN_LENGTH_WARNING_TAG)
            .performScrollTo()
            .assertIsDisplayed()

        // 5 digits -> warning still shown
        composeRule.onNodeWithText(pinLabel).performTextInput("5")
        composeRule.onNodeWithTag(ONBOARDING_PIN_LENGTH_WARNING_TAG)
            .performScrollTo()
            .assertIsDisplayed()

        // 6 digits -> warning hidden
        composeRule.onNodeWithText(pinLabel).performTextInput("6")
        assertTrue(
            composeRule.onAllNodesWithTag(ONBOARDING_PIN_LENGTH_WARNING_TAG)
                .fetchSemanticsNodes().isEmpty()
        )

        // Back to 4 digits -> warning shown, and Finish still succeeds (4-digit PIN is allowed)
        composeRule.onNodeWithText(pinLabel).performTextClearance()
        composeRule.onNodeWithText(pinLabel).performTextInput("1234")
        composeRule.onNodeWithTag(ONBOARDING_PIN_LENGTH_WARNING_TAG)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(repeatPinLabel).performScrollTo().performTextInput("1234")
        composeRule.onNodeWithText(context.getString(R.string.finish)).performScrollTo().performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) { completed }
        assertTrue(completed)
        assertTrue(freshCrypto.verifyPin("1234"))
    }

    @Test
    fun lockScreenVerificationWaitsForDelayBeforeUnlockingAndDisablesDoubleSubmit() {
        val crypto = CryptoManager(context, useKeyStore = false)
        crypto.generateAndSaveNewMasterKey()
        crypto.setPin("1234")
        crypto.biometricEnabled = false
        var unlocked = false

        val activity = Robolectric.buildActivity(FragmentActivity::class.java).create().get()
        composeRule.setContent {
            MaterialTheme {
                LockScreen(
                    activity = activity,
                    crypto = crypto,
                    onUnlocked = { unlocked = true },
                    pinVerifyDelayMs = 1_000L
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.pin_field_label)).performTextInput("1234")
        composeRule.onNodeWithText(context.getString(R.string.unlock_button)).performClick()

        // Immediately after clicking Unlock, delay has not elapsed: not unlocked yet and button is disabled.
        assertFalse(unlocked)
        composeRule.onNodeWithText(context.getString(R.string.unlock_button)).assertIsNotEnabled()

        // After the >=1000ms delay completes, verifyPin succeeds and unlocks.
        composeRule.waitUntil(timeoutMillis = 10_000) { unlocked }
        assertTrue(unlocked)
    }

    @Test
    fun lockScreenLockedOutGivesImmediateErrorWithoutWaiting1000ms() {
        val crypto = CryptoManager(context, useKeyStore = false)
        crypto.generateAndSaveNewMasterKey()
        crypto.setPin("1234")
        crypto.biometricEnabled = false
        repeat(5) { crypto.verifyPin("0000") }
        assertTrue(crypto.getPinLockoutRemainingSeconds() > 0L)

        var unlocked = false
        val activity = Robolectric.buildActivity(FragmentActivity::class.java).create().get()
        composeRule.setContent {
            MaterialTheme {
                LockScreen(
                    activity = activity,
                    crypto = crypto,
                    onUnlocked = { unlocked = true },
                    pinVerifyDelayMs = 1_000L
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.pin_field_label)).performTextInput("1234")
        composeRule.onNodeWithText(context.getString(R.string.unlock_button)).performClick()
        composeRule.waitForIdle()

        assertFalse(unlocked)
        composeRule.onNodeWithText("Too many attempts", substring = true).assertIsDisplayed()
    }
}
