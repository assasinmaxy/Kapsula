package app.kapsula.ui

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import app.kapsula.export.ImportExportManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class SettingsSectionsTest {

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
        repo = VaultRepository(context, crypto, db)
        importExport = ImportExportManager(context, repo)
    }

    @After
    fun tearDown() {
        runCatching { composeRule.waitForIdle() }
    }

    @Test
    fun settingsMenuShowsAllSections() {
        composeRule.setContent {
            MaterialTheme {
                SettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    importExport = importExport,
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        composeRule.onNodeWithText("Sync").assertIsDisplayed()
        composeRule.onNodeWithText("Security").assertIsDisplayed()
        composeRule.onNodeWithText("Backups & notes").assertIsDisplayed()
        composeRule.onAllNodesWithText("About").assertCountEquals(0)
    }

    @Test
    fun clickingSyncOpensSyncSectionAndBackReturnsToMenu() {
        var exitedSettings = false
        composeRule.setContent {
            MaterialTheme {
                SettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    importExport = importExport,
                    onBack = { exitedSettings = true }
                )
            }
        }

        composeRule.onNodeWithText("Sync").performClick()
        composeRule.onNodeWithText("Sync with my server").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Sync with Kapsula Cloud").performScrollTo().assertIsDisplayed()
        assertFalse(exitedSettings)

        composeRule.onNodeWithContentDescription("Back").performClick()
        assertFalse(exitedSettings)
        composeRule.onNodeWithText("Sync").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Back").performClick()
        assertTrue(exitedSettings)
    }

    @Test
    fun clickingSecurityAndBackupsOpensTheirSections() {
        composeRule.setContent {
            MaterialTheme {
                SettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    importExport = importExport,
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("Security").performClick()
        composeRule.onNodeWithText("Vault & backup password").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Unlock with fingerprint").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Show key").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithText("Backups & notes").performClick()
        composeRule.onNodeWithText("Max hidden backups per note (1–50)").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("Export all notes to folder").assertCountEquals(0)
    }

    @Test
    fun aboutSectionShowsDownloadHintAndOpensGithubLinks() {
        composeRule.setContent {
            MaterialTheme {
                SettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    importExport = importExport,
                    openAboutOnStart = true,
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("You can download Kapsula from GitHub").assertIsDisplayed()
        composeRule.onNodeWithText("Project on GitHub").assertIsDisplayed()
        composeRule.onNodeWithText("All releases").assertIsDisplayed()
        composeRule.onNodeWithText("Self-hosted server on GitHub").assertIsDisplayed()
        composeRule.onNodeWithText(KAPSULA_SERVER_GITHUB_URL).assertIsDisplayed()

        val shadowApp = shadowOf(context.applicationContext as Application)

        composeRule.onNodeWithText("Project on GitHub").performClick()
        val projectIntent = shadowApp.nextStartedActivity
        assertNotNull(projectIntent)
        assertEquals(Intent.ACTION_VIEW, projectIntent.action)
        assertEquals(KAPSULA_GITHUB_URL, projectIntent.dataString)

        composeRule.onNodeWithText("All releases").performClick()
        val releasesIntent = shadowApp.nextStartedActivity
        assertNotNull(releasesIntent)
        assertEquals(Intent.ACTION_VIEW, releasesIntent.action)
        assertEquals(KAPSULA_RELEASES_URL, releasesIntent.dataString)

        composeRule.onNodeWithText("Self-hosted server on GitHub").performClick()
        val serverIntent = shadowApp.nextStartedActivity
        assertNotNull(serverIntent)
        assertEquals(Intent.ACTION_VIEW, serverIntent.action)
        assertEquals(KAPSULA_SERVER_GITHUB_URL, serverIntent.dataString)
    }

    @Test
    @Config(sdk = [34], qualifiers = "ru")
    fun russianLocaleShowsTranslatedSectionTitlesAndAboutStrings() {
        composeRule.setContent {
            MaterialTheme {
                SettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    importExport = importExport,
                    openAboutOnStart = true,
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("Kapsula \u043c\u043e\u0436\u043d\u043e \u0441\u043a\u0430\u0447\u0430\u0442\u044c \u043d\u0430 GitHub").assertIsDisplayed()
        composeRule.onNodeWithText("\u041f\u0440\u043e\u0435\u043a\u0442 \u043d\u0430 GitHub").assertIsDisplayed()
        composeRule.onNodeWithText("\u0412\u0441\u0435 \u0440\u0435\u043b\u0438\u0437\u044b").assertIsDisplayed()
        composeRule.onNodeWithText("\u0421\u0432\u043e\u0439 \u0441\u0435\u0440\u0432\u0435\u0440 \u043d\u0430 GitHub").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "ru")
    fun russianLocaleShowsTranslatedSectionTitles() {
        composeRule.setContent {
            MaterialTheme {
                SettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    importExport = importExport,
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("\u0421\u0438\u043d\u0445\u0440\u043e\u043d\u0438\u0437\u0430\u0446\u0438\u044f").assertIsDisplayed()
        composeRule.onNodeWithText("\u0411\u0435\u0437\u043e\u043f\u0430\u0441\u043d\u043e\u0441\u0442\u044c").assertIsDisplayed()
        composeRule.onNodeWithText("\u0411\u044d\u043a\u0430\u043f\u044b \u0438 \u0437\u0430\u043c\u0435\u0442\u043a\u0438").assertIsDisplayed()
    }

    @Test
    fun showKeyReturnsSameStringOnReopenAndChangesWhenPasswordChanges() {
        crypto.setVaultPassword("InitialPass#1")

        composeRule.setContent {
            MaterialTheme {
                SettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    importExport = importExport,
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("Security").performClick()
        composeRule.onNodeWithText("Show key").performScrollTo().performClick()

        val firstKey = crypto.getStableExportedKey()!!
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(firstKey).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(firstKey).performScrollTo().assertIsDisplayed()

        // Hide and re-open: must show the exact same key string
        composeRule.onNodeWithText("Hide key").performScrollTo().performClick()
        composeRule.onNodeWithText("Show key").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(firstKey).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(firstKey).performScrollTo().assertIsDisplayed()

        // Change vault password: displayed key must change
        composeRule.onNodeWithText("New vault password (min. 6 characters)")
            .performScrollTo()
            .performTextInput("UpdatedPass#2")
        composeRule.onNodeWithText("Repeat new password")
            .performScrollTo()
            .performTextInput("UpdatedPass#2")
        composeRule.onNodeWithText("Save password").performScrollTo().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val updated = crypto.getStableExportedKey()
            updated != null && updated != firstKey &&
                composeRule.onAllNodesWithText(updated).fetchSemanticsNodes().isNotEmpty()
        }
        val secondKey = crypto.getStableExportedKey()!!
        assertNotEquals(firstKey, secondKey)
        composeRule.onNodeWithText(secondKey).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun copyKeyButtonCopiesDisplayedKeyToClipboard() {
        crypto.setVaultPassword("CopyPass#1")

        composeRule.setContent {
            MaterialTheme {
                SettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    importExport = importExport,
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("Security").performClick()
        composeRule.onNodeWithText("Show key").performScrollTo().performClick()

        val expectedKey = crypto.getStableExportedKey()!!
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(expectedKey).fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText("Copy").performScrollTo().performClick()

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val primaryClip = clipboard.primaryClip
        assertNotNull(primaryClip)
        assertTrue(primaryClip!!.itemCount > 0)
        assertEquals(expectedKey, primaryClip.getItemAt(0).text.toString())
    }

    @Test
    fun selfHostedTokenStartsEmptyAndGeneratePopulates43CharTokenAndCopyButton() {
        crypto.selfHostedSyncEnabled = true
        crypto.cloudSyncEnabled = false
        crypto.serverToken = ""

        composeRule.setContent {
            MaterialTheme {
                SettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    importExport = importExport,
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("Sync").performClick()
        composeRule.onNodeWithTag(SYNC_SELF_ROW_TAG).performScrollTo().performClick()

        // Token field is empty and Copy button is hidden until a token exists
        assertTrue(composeRule.onAllNodesWithTag(COPY_SERVER_TOKEN_BUTTON_TAG).fetchSemanticsNodes().isEmpty())

        composeRule.onNodeWithTag(GENERATE_SERVER_TOKEN_BUTTON_TAG).performScrollTo().performClick()

        // Copy button appears after generation
        composeRule.onNodeWithTag(COPY_SERVER_TOKEN_BUTTON_TAG).performScrollTo().assertIsDisplayed().performClick()

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val primaryClip = clipboard.primaryClip
        assertNotNull(primaryClip)
        assertTrue(primaryClip!!.itemCount > 0)
        val generatedToken = primaryClip.getItemAt(0).text.toString()
        assertEquals(43, generatedToken.length)
        assertTrue(Regex("^[A-Za-z0-9_-]{43}$").matches(generatedToken))
        composeRule.onNodeWithTag(SERVER_TOKEN_FIELD_TAG).assertTextContains(generatedToken)
    }

    @Test
    fun selfHostedSetupGuideStartsCollapsedAndExpandsOnTap() {
        crypto.selfHostedSyncEnabled = true
        crypto.cloudSyncEnabled = false

        composeRule.setContent {
            MaterialTheme {
                SettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    importExport = importExport,
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("Sync").performClick()
        composeRule.onNodeWithTag(SYNC_SELF_ROW_TAG).performScrollTo().performClick()

        // Technical details spoiler contains the setup guide; it starts collapsed
        composeRule.onNodeWithTag(SERVER_TECH_SPOILER_HEADER_TAG).performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag(SERVER_TECH_SPOILER_CONTENT_TAG).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag(SERVER_TECH_SPOILER_HEADER_TAG).performClick()
        composeRule.onNodeWithTag(SERVER_TECH_SPOILER_CONTENT_TAG).performScrollTo().assertIsDisplayed()

        // Setup guide starts collapsed
        composeRule.onNodeWithTag(SERVER_SETUP_GUIDE_HEADER_TAG).performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag(SERVER_SETUP_GUIDE_CONTENT_TAG).fetchSemanticsNodes().isEmpty())

        // Expand setup guide
        composeRule.onNodeWithTag(SERVER_SETUP_GUIDE_HEADER_TAG).performClick()
        composeRule.onNodeWithTag(SERVER_SETUP_GUIDE_CONTENT_TAG).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("allowed_vaults.txt", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("KAPSULA_AUTO_CAPTURE=1", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun selfHostedSavesSeparateHostAndEmptyPortAsHttpsDefaultPort() {
        crypto.selfHostedSyncEnabled = true
        crypto.cloudSyncEnabled = false
        crypto.serverUrl = ""

        composeRule.setContent {
            MaterialTheme {
                SettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    importExport = importExport,
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("Sync").performClick()
        composeRule.onNodeWithTag(SYNC_SELF_ROW_TAG).performScrollTo().performClick()

        composeRule.onNodeWithTag(SERVER_HOST_FIELD_TAG)
            .performScrollTo()
            .assertIsDisplayed()
            .performTextInput("192.168.1.50")
        composeRule.onNodeWithTag(SERVER_PORT_FIELD_TAG)
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithText("Save").performScrollTo().performClick()

        assertEquals("https://192.168.1.50:8443", crypto.serverUrl)
    }

    @Test
    fun selfHostedSavesCustomPortAndStripsPastedHttpScheme() {
        crypto.selfHostedSyncEnabled = true
        crypto.cloudSyncEnabled = false
        crypto.serverUrl = ""

        composeRule.setContent {
            MaterialTheme {
                SettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    importExport = importExport,
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("Sync").performClick()
        composeRule.onNodeWithTag(SYNC_SELF_ROW_TAG).performScrollTo().performClick()

        composeRule.onNodeWithTag(SERVER_HOST_FIELD_TAG)
            .performScrollTo()
            .performTextInput("http://notes.example.com")
        composeRule.onNodeWithTag(SERVER_PORT_FIELD_TAG)
            .performScrollTo()
            .performTextInput("8443")

        composeRule.onNodeWithText("Save").performScrollTo().performClick()

        assertEquals("https://notes.example.com:8443", crypto.serverUrl)
        composeRule.onNodeWithTag(SERVER_HOST_FIELD_TAG).assertTextContains("notes.example.com")
        composeRule.onNodeWithTag(SERVER_PORT_FIELD_TAG).assertTextContains("8443")
    }

    @Test
    fun decryptWithoutAppNoteExpandsAndCopiesShellCommandToClipboard() {
        composeRule.setContent {
            MaterialTheme {
                SettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    importExport = importExport,
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("Sync").performClick()

        // Starts collapsed
        composeRule.onNodeWithTag(DECRYPT_GUIDE_HEADER_TAG).performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag(DECRYPT_GUIDE_CONTENT_TAG).fetchSemanticsNodes().isEmpty())

        // Expand note
        composeRule.onNodeWithTag(DECRYPT_GUIDE_HEADER_TAG).performClick()
        composeRule.onNodeWithTag(DECRYPT_GUIDE_CONTENT_TAG).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(DECRYPT_COMMAND_BOX_TAG).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(DECRYPT_COMMAND_TEXT_TAG).assertIsDisplayed()

        // Copy command
        composeRule.onNodeWithTag(COPY_DECRYPT_COMMAND_BUTTON_TAG).performScrollTo().performClick()

        val expectedCommand = context.getString(app.kapsula.R.string.openssl_decrypt_command)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val primaryClip = clipboard.primaryClip
        assertNotNull(primaryClip)
        assertTrue(primaryClip!!.itemCount > 0)
        assertEquals(expectedCommand, primaryClip.getItemAt(0).text.toString())
    }

    @Test
    fun syncSettingsScreenPlacesSyncNowButtonAboveStatusBanner() {
        composeRule.setContent {
            MaterialTheme {
                SyncSettingsSection(
                    crypto = crypto,
                    repo = repo,
                    scope = androidx.compose.runtime.rememberCoroutineScope(),
                    cloudSyncEnabled = false,
                    onCloudSyncEnabledChange = {},
                    selfHostedSyncEnabled = false,
                    onSelfHostedSyncEnabledChange = {},
                    syncEnabled = false,
                    onSyncEnabledChange = {},
                    serverHost = "",
                    onServerHostChange = {},
                    serverPort = "",
                    onServerPortChange = {},
                    serverToken = "",
                    onServerTokenChange = {},
                    connectionStatus = "Sync completed",
                    onConnectionStatusChange = {},
                    busy = false,
                    onBusyChange = {},
                    onLaunchSaveEncryptedDb = {},
                    onLaunchImportEncryptedDb = {}
                )
            }
        }

        val buttonBounds = composeRule.onNodeWithTag(SYNC_NOW_BUTTON_TAG)
            .fetchSemanticsNode().boundsInRoot
        val statusBounds = composeRule.onNodeWithTag(SYNC_STATUS_BANNER_TAG)
            .fetchSemanticsNode().boundsInRoot

        assertTrue(
            "Expected Sync now button (${buttonBounds.bottom}) above status banner (${statusBounds.top})",
            buttonBounds.bottom <= statusBounds.top + 4f
        )
    }

    @Test
    fun selfHostedSyncScreenPlacesSyncNowButtonAboveStatusBanner() {
        composeRule.setContent {
            MaterialTheme {
                SelfHostedSyncSettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    scope = androidx.compose.runtime.rememberCoroutineScope(),
                    selfHostedSyncEnabled = true,
                    onSelfHostedSyncEnabledChange = {},
                    syncEnabled = true,
                    onSyncEnabledChange = {},
                    serverHost = "notes.example.com",
                    onServerHostChange = {},
                    serverPort = "8443",
                    onServerPortChange = {},
                    serverToken = "",
                    onServerTokenChange = {},
                    connectionStatus = "Sync completed",
                    onConnectionStatusChange = {},
                    busy = false,
                    onBusyChange = {},
                    onLaunchSaveEncryptedDb = {}
                )
            }
        }

        val buttonBounds = composeRule.onNodeWithTag(SYNC_NOW_BUTTON_TAG)
            .fetchSemanticsNode().boundsInRoot
        val statusBounds = composeRule.onNodeWithTag(SYNC_STATUS_BANNER_TAG)
            .fetchSemanticsNode().boundsInRoot

        assertTrue(
            "Expected Sync now button (${buttonBounds.bottom}) above status banner (${statusBounds.top})",
            buttonBounds.bottom <= statusBounds.top + 4f
        )
    }

    @Test
    fun backupsSettingsSeparatesBackupLimitAndChecklistCards() {
        composeRule.setContent {
            MaterialTheme {
                BackupsSettingsSection(
                    crypto = crypto,
                    backupLimit = "10",
                    onBackupLimitChange = {}
                )
            }
        }

        val limitBounds = composeRule.onNodeWithTag(BACKUPS_LIMIT_CARD_TAG)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val checklistBounds = composeRule.onNodeWithTag(BACKUPS_CHECKLIST_CARD_TAG)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot

        assertTrue(
            "Expected backup limit card (${limitBounds.bottom}) separated above checklist card (${checklistBounds.top})",
            limitBounds.bottom < checklistBounds.top
        )
    }

    @Test
    fun backFromStandaloneAboutCallsOnBackDirectly() {
        var backCalls = 0
        composeRule.setContent {
            MaterialTheme {
                SettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    importExport = importExport,
                    openAboutOnStart = true,
                    onBack = { backCalls += 1 }
                )
            }
        }

        composeRule.onNodeWithContentDescription(context.getString(app.kapsula.R.string.back)).performClick()
        assertEquals(1, backCalls)
    }

    @Test
    fun aboutSectionShowsPrivacyPolicyAndTermsLinks() {
        composeRule.setContent {
            MaterialTheme {
                AboutSettingsSection()
            }
        }

        composeRule.onNodeWithText(context.getString(app.kapsula.R.string.about_privacy_policy))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(KAPSULA_PRIVACY_POLICY_URL)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(app.kapsula.R.string.about_terms_of_use))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(KAPSULA_TERMS_URL)
            .performScrollTo()
            .assertIsDisplayed()
    }
}
