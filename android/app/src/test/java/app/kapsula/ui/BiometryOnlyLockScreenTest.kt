package app.kapsula.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.fragment.app.FragmentActivity
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.R
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import app.kapsula.export.ImportExportManager
import org.junit.After
import org.junit.Assert.assertEquals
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
class BiometryOnlyLockScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: KapsulaDatabase
    private lateinit var crypto: CryptoManager
    private lateinit var repo: VaultRepository
    private lateinit var importExport: ImportExportManager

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
        importExport = ImportExportManager(context, repo)
    }

    @After
    fun tearDown() {
        runCatching { composeRule.waitForIdle() }
        // Do not close the in-memory DB: Compose collectAsState Room flows are
        // disposed asynchronously after the test and would hit a closed pool.
    }

    private fun showLockScreen(
        biometricStatus: BiometricStatus,
        onUnlocked: () -> Unit = {}
    ) {
        // Leave the activity in CREATED (not RESUMED) so the automatic biometric
        // prompt does not fire while asserting the static lock-screen layout.
        val activity = Robolectric.buildActivity(FragmentActivity::class.java).create().get()
        composeRule.setContent {
            MaterialTheme {
                LockScreen(
                    activity = activity,
                    crypto = crypto,
                    onUnlocked = onUnlocked,
                    biometricStatusOverride = biometricStatus
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun biometryOnlyWithAvailableSensorHidesPinKeypadAndOffersBiometricButton() {
        crypto.biometryOnly = true
        showLockScreen(BiometricStatus.AVAILABLE)

        composeRule.onNodeWithText("Biometry-only unlock is enabled").assertIsDisplayed()
        composeRule.onNodeWithText("Unlock with biometrics").assertIsDisplayed()
        // PIN keypad / unlock button must not be offered.
        composeRule.onAllNodesWithText("PIN code").assertCountEquals(0)
        composeRule.onAllNodesWithText("Unlock").assertCountEquals(0)
    }

    @Test
    fun biometryOffKeepsPinKeypadAndOptionalFingerprintButton() {
        crypto.biometryOnly = false
        crypto.biometricEnabled = true
        showLockScreen(BiometricStatus.AVAILABLE)

        composeRule.onNodeWithText("Enter your PIN code or use fingerprint").assertIsDisplayed()
        composeRule.onNodeWithText("PIN code").assertIsDisplayed()
        composeRule.onNodeWithText("Unlock").assertIsDisplayed()
        composeRule.onNodeWithText("Unlock with fingerprint").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun biometryOnlyWithNoEnrolledBiometricsFallsBackToPinWithExplanation() {
        crypto.biometryOnly = true
        showLockScreen(BiometricStatus.NONE_ENROLLED)

        composeRule.onNodeWithText("No biometrics are enrolled on this device. Enter your PIN code to unlock.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("PIN code").assertIsDisplayed()
        composeRule.onNodeWithText("Unlock").assertIsDisplayed()
        // Biometric prompt cannot work in this state, so no biometric button.
        composeRule.onAllNodesWithText("Unlock with biometrics").assertCountEquals(0)
    }

    @Test
    fun biometryOnlyWithoutHardwareFallsBackToPinWithExplanation() {
        crypto.biometryOnly = true
        showLockScreen(BiometricStatus.NO_HARDWARE)

        composeRule.onNodeWithText("Biometric hardware is unavailable on this device. Enter your PIN code to unlock.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("PIN code").assertIsDisplayed()
        composeRule.onNodeWithText("Unlock").assertIsDisplayed()
    }

    @Test
    fun biometryOnlyTemporarilyUnavailableNeverOffersPinFallback() {
        crypto.biometryOnly = true
        showLockScreen(BiometricStatus.TEMPORARILY_UNAVAILABLE)

        composeRule.onNodeWithText("Biometric sensor is temporarily unavailable. Try again.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Unlock with biometrics").assertIsDisplayed()
        // This is a recoverable state: do not silently expose PIN unlock.
        composeRule.onAllNodesWithText("PIN code").assertCountEquals(0)
        composeRule.onAllNodesWithText("Unlock").assertCountEquals(0)
    }

    @Test
    fun onboardingDialogShowsExplanationAndInvokesCallbacks() {
        var enabled = false
        var keptPin = false
        composeRule.setContent {
            MaterialTheme {
                BiometryOnlyOnboardingDialog(
                    onEnable = { enabled = true },
                    onKeepPin = { keptPin = true }
                )
            }
        }

        composeRule.onNodeWithText("Enable biometry-only unlock?").assertIsDisplayed()
        composeRule.onNodeWithText("cannot be peeked over your shoulder or guessed", substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("PIN will not be available as a fallback", substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("Enable").performClick()
        assertTrue(enabled)
        assertFalse(keptPin)

        composeRule.onNodeWithText("Keep PIN").performClick()
        assertTrue(keptPin)
    }

    @Test
    fun settingsBiometryOnlyToggleOnlyPersistsAfterBiometricConfirmation() {
        var requestedConfirmation: (() -> Unit)? = null
        crypto.biometryOnly = false
        crypto.biometricEnabled = false

        composeRule.setContent {
            MaterialTheme {
                SettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    importExport = importExport,
                    onBack = {},
                    biometricHardwareAvailable = true,
                    onRequestBiometricConfirmation = { onSuccess ->
                        requestedConfirmation = onSuccess
                    }
                )
            }
        }

        composeRule.onNodeWithText("Security").performClick()
        composeRule.onNodeWithTag(BIOMETRY_ONLY_SWITCH_TAG).performScrollTo().performClick()
        composeRule.waitForIdle()

        // Toggle requested a biometric confirmation and did not persist yet.
        assertTrue("Expected a biometric confirmation request", requestedConfirmation != null)
        assertFalse(crypto.biometryOnly)

        // Only after a successful biometric confirmation is the setting persisted.
        composeRule.runOnUiThread { requestedConfirmation!!.invoke() }
        composeRule.waitForIdle()
        assertTrue(crypto.biometryOnly)
        assertTrue(crypto.biometricEnabled)

        // Turning it off does not require biometric confirmation.
        composeRule.onNodeWithTag(BIOMETRY_ONLY_SWITCH_TAG).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertFalse(crypto.biometryOnly)
    }

    @Test
    fun settingsHidesBiometryOnlyToggleWhenHardwareIsUnavailable() {
        crypto.biometryOnly = false
        composeRule.setContent {
            MaterialTheme {
                SettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    importExport = importExport,
                    onBack = {},
                    biometricHardwareAvailable = false
                )
            }
        }

        composeRule.onNodeWithText("Security").performClick()
        composeRule.onNodeWithText("Unlock with fingerprint").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("Biometry-only unlock").assertCountEquals(0)
        composeRule.onNodeWithTag(BIOMETRY_ONLY_SWITCH_TAG).assertDoesNotExist()
    }

    @Test
    fun settingsShowsBiometryOnlyToggleWhenHardwareIsAvailable() {
        crypto.biometryOnly = true
        composeRule.setContent {
            MaterialTheme {
                SettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    importExport = importExport,
                    onBack = {},
                    biometricHardwareAvailable = true
                )
            }
        }

        composeRule.onNodeWithText("Security").performClick()
        composeRule.onNodeWithText("Biometry-only unlock").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Disable PIN entry when biometrics are available")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(BIOMETRY_ONLY_SWITCH_TAG).assertExists()
    }

    @Test
    @Config(sdk = [34], qualifiers = "ru")
    fun russianStringsForBiometryOnlyLockAndSettings() {
        val ruContext = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("\u0412\u043e\u0439\u0442\u0438 \u043f\u043e \u0431\u0438\u043e\u043c\u0435\u0442\u0440\u0438\u0438", ruContext.getString(R.string.unlock_biometrics))
        assertEquals(
            "\u041d\u0430 \u0443\u0441\u0442\u0440\u043e\u0439\u0441\u0442\u0432\u0435 \u043d\u0435 \u043d\u0430\u0441\u0442\u0440\u043e\u0435\u043d\u0430 \u0431\u0438\u043e\u043c\u0435\u0442\u0440\u0438\u044f. \u0412\u0432\u0435\u0434\u0438\u0442\u0435 PIN-\u043a\u043e\u0434 \u0434\u043b\u044f \u0432\u0445\u043e\u0434\u0430.",
            ruContext.getString(R.string.biometry_only_none_enrolled_fallback)
        )
        assertEquals(
            "\u0412\u0445\u043e\u0434 \u0442\u043e\u043b\u044c\u043a\u043e \u043f\u043e \u0431\u0438\u043e\u043c\u0435\u0442\u0440\u0438\u0438",
            ruContext.getString(R.string.biometry_only_setting)
        )
    }
}
