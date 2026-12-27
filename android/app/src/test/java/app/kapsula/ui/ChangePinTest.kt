package app.kapsula.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.R
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class ChangePinTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: KapsulaDatabase
    private lateinit var crypto: CryptoManager
    private lateinit var repo: VaultRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("kapsula_secure_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, KapsulaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        crypto = CryptoManager(context, useKeyStore = false)
        crypto.generateAndSaveNewMasterKey()
        crypto.setPin("1234")
        repo = VaultRepository(context, crypto, db)
    }

    @After
    fun tearDown() {
        runCatching { composeRule.waitForIdle() }
        db.close()
    }

    private fun setSecuritySettingsContent() {
        composeRule.setContent {
            MaterialTheme {
                val scope = rememberCoroutineScope()
                var busy by remember { mutableStateOf(false) }
                var newPassword by remember { mutableStateOf("") }
                var repeatPassword by remember { mutableStateOf("") }
                var passwordError by remember { mutableStateOf<String?>(null) }
                var biometricEnabled by remember { mutableStateOf(false) }
                var showExportedKey by remember { mutableStateOf(false) }

                SecuritySettingsSection(
                    crypto = crypto,
                    repo = repo,
                    scope = scope,
                    busy = busy,
                    onBusyChange = { busy = it },
                    hasVaultPassword = crypto.hasVaultPassword(),
                    newVaultPassword = newPassword,
                    onNewVaultPasswordChange = { newPassword = it },
                    repeatVaultPassword = repeatPassword,
                    onRepeatVaultPasswordChange = { repeatPassword = it },
                    passwordError = passwordError,
                    onPasswordErrorChange = { passwordError = it },
                    onVaultPasswordSaved = {},
                    biometricEnabled = biometricEnabled,
                    onBiometricEnabledChange = { biometricEnabled = it },
                    showExportedKey = showExportedKey,
                    onToggleShowExportedKey = { showExportedKey = !showExportedKey },
                    displayedKey = "",
                    onLaunchSaveKey = { _, _ -> }
                )
            }
        }
    }

    @Test
    fun setPinReplacesOldPinAndResetsLockout() {
        val now = 10_000L
        // Trigger lockout after repeated wrong attempts
        repeat(5) {
            assertFalse(crypto.verifyPin("0000", nowMs = now))
        }
        assertTrue(crypto.getPinLockoutRemainingSeconds(nowMs = now) > 0L)

        // Setting a new PIN must replace the old PIN and clear lockout/failed attempts
        crypto.setPin("5678")

        assertEquals(0L, crypto.getPinLockoutRemainingSeconds(nowMs = now))
        assertFalse(crypto.verifyPin("1234", nowMs = now))
        assertTrue(crypto.verifyPin("5678", nowMs = now))
    }

    @Test
    fun validateChangePinInputChecksAllConditions() {
        assertEquals(
            ChangePinValidation.LOCKED_OUT,
            validateChangePinInput("1234", "5678", "5678", lockoutRemainingSeconds = 15L)
        )
        assertEquals(
            ChangePinValidation.CURRENT_REQUIRED,
            validateChangePinInput("", "5678", "5678")
        )
        assertEquals(
            ChangePinValidation.NEW_REQUIRED,
            validateChangePinInput("1234", "", "")
        )
        assertEquals(
            ChangePinValidation.NEW_TOO_SHORT,
            validateChangePinInput("1234", "12", "12")
        )
        assertEquals(
            ChangePinValidation.MISMATCH,
            validateChangePinInput("1234", "5678", "9999")
        )
        assertEquals(
            ChangePinValidation.VALID,
            validateChangePinInput("1234", "5678", "5678")
        )
    }

    @Test
    fun wrongCurrentPinShowsErrorAndKeepsOldPinWorking() {
        setSecuritySettingsContent()

        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_CURRENT_FIELD)
            .performScrollTo()
            .performTextInput("9999")
        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_NEW_FIELD)
            .performScrollTo()
            .performTextInput("5678")
        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_REPEAT_FIELD)
            .performScrollTo()
            .performTextInput("5678")
        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_BUTTON)
            .performScrollTo()
            .performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag(SecuritySettingsTestTags.CHANGE_PIN_ERROR)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(context.getString(R.string.change_pin_wrong_current))
            .performScrollTo()
            .assertIsDisplayed()

        assertTrue(crypto.verifyPin("1234"))
        assertFalse(crypto.verifyPin("5678"))
    }

    @Test
    fun mismatchedNewPinShowsErrorAndDoesNotChangePin() {
        setSecuritySettingsContent()

        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_CURRENT_FIELD)
            .performScrollTo()
            .performTextInput("1234")
        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_NEW_FIELD)
            .performScrollTo()
            .performTextInput("5678")
        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_REPEAT_FIELD)
            .performScrollTo()
            .performTextInput("4321")
        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_BUTTON)
            .performScrollTo()
            .performClick()

        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_ERROR)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.change_pin_mismatch))
            .assertIsDisplayed()

        assertTrue(crypto.verifyPin("1234"))
        assertFalse(crypto.verifyPin("5678"))
    }

    @Test
    fun validChangePinUpdatesPinClearsFieldsAndShowsSuccess() {
        setSecuritySettingsContent()

        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_CURRENT_FIELD)
            .performScrollTo()
            .performTextInput("1234")
        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_NEW_FIELD)
            .performScrollTo()
            .performTextInput("5678")
        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_REPEAT_FIELD)
            .performScrollTo()
            .performTextInput("5678")
        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_BUTTON)
            .performScrollTo()
            .performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag(SecuritySettingsTestTags.CHANGE_PIN_SUCCESS)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(context.getString(R.string.change_pin_success))
            .performScrollTo()
            .assertIsDisplayed()

        // Verify PIN was updated
        assertFalse(crypto.verifyPin("1234"))
        assertTrue(crypto.verifyPin("5678"))

        // Submitting again immediately fails with CURRENT_REQUIRED because fields were cleared
        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_BUTTON)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.pin_required))
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun shortPinShowsNonBlockingWarningInChangePinAndStillAllowsFiveDigitPin() {
        setSecuritySettingsContent()

        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_CURRENT_FIELD)
            .performScrollTo()
            .performTextInput("1234")
        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_NEW_FIELD)
            .performScrollTo()
            .performTextInput("5678")

        // 4 digits -> soft warning visible
        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_LENGTH_WARNING)
            .performScrollTo()
            .assertIsDisplayed()

        // 5 digits -> soft warning still visible
        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_NEW_FIELD)
            .performTextInput("9")
        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_LENGTH_WARNING)
            .performScrollTo()
            .assertIsDisplayed()

        // 6 digits -> warning hides
        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_NEW_FIELD)
            .performTextInput("0")
        assertTrue(
            composeRule.onAllNodesWithTag(SecuritySettingsTestTags.CHANGE_PIN_LENGTH_WARNING)
                .fetchSemanticsNodes().isEmpty()
        )

        // Back to 5 digits -> warning returns, and saving 5-digit PIN succeeds (non-blocking)
        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_NEW_FIELD)
            .performTextClearance()
        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_NEW_FIELD)
            .performTextInput("56789")
        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_LENGTH_WARNING)
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_REPEAT_FIELD)
            .performScrollTo()
            .performTextInput("56789")
        composeRule.onNodeWithTag(SecuritySettingsTestTags.CHANGE_PIN_BUTTON)
            .performScrollTo()
            .performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag(SecuritySettingsTestTags.CHANGE_PIN_SUCCESS)
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(crypto.verifyPin("56789"))
    }
}
