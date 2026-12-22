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
        db.close()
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
        composeRule.onNodeWithText("About").assertIsDisplayed()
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
        composeRule.onNodeWithText("Do not sync").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Kapsula Cloud").performScrollTo().assertIsDisplayed()
        assertFalse(exitedSettings)

        composeRule.onNodeWithContentDescription("Back").performClick()
        assertFalse(exitedSettings)
        composeRule.onNodeWithText("About").assertIsDisplayed()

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
        composeRule.onNodeWithText("Vault & backup password (OpenSSL)").performScrollTo().assertIsDisplayed()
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
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("About").performClick()
        composeRule.onNodeWithText("You can download Kapsula from GitHub").assertIsDisplayed()
        composeRule.onNodeWithText("Project on GitHub").assertIsDisplayed()
        composeRule.onNodeWithText("All releases").assertIsDisplayed()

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
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("Синхронизация").assertIsDisplayed()
        composeRule.onNodeWithText("Безопасность").assertIsDisplayed()
        composeRule.onNodeWithText("Бэкапы и заметки").assertIsDisplayed()
        composeRule.onNodeWithText("О приложении").assertIsDisplayed().performClick()

        composeRule.onNodeWithText("Kapsula можно скачать на GitHub").assertIsDisplayed()
        composeRule.onNodeWithText("Проект на GitHub").assertIsDisplayed()
        composeRule.onNodeWithText("Все релизы").assertIsDisplayed()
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
        crypto.syncMode = CryptoManager.SYNC_MODE_SELF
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
        crypto.syncMode = CryptoManager.SYNC_MODE_SELF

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
        crypto.syncMode = CryptoManager.SYNC_MODE_SELF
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

        composeRule.onNodeWithTag(SERVER_HOST_FIELD_TAG)
            .performScrollTo()
            .assertIsDisplayed()
            .performTextInput("192.168.1.50")
        composeRule.onNodeWithTag(SERVER_PORT_FIELD_TAG)
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithText("Save").performScrollTo().performClick()

        assertEquals("https://192.168.1.50:443", crypto.serverUrl)
    }

    @Test
    fun selfHostedSavesCustomPortAndStripsPastedHttpScheme() {
        crypto.syncMode = CryptoManager.SYNC_MODE_SELF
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
}
