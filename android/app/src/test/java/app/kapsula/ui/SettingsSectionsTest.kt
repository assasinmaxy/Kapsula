package app.kapsula.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import app.kapsula.export.ImportExportManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        composeRule.onNodeWithText("Export all notes to folder").performScrollTo().assertIsDisplayed()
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
}
