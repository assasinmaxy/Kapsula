package app.kapsula.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.fragment.app.FragmentActivity
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.R
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import app.kapsula.export.ImportExportManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class KapsulaUiTest {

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
        repo = VaultRepository(context, crypto, db)
        importExport = ImportExportManager(context, repo)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun defaultLocaleIsEnglishAndAppNameIsKapsula() {
        assertEquals("Kapsula", context.getString(R.string.app_name))
    }

    @Test
    @Config(sdk = [34], qualifiers = "ru")
    fun russianLocaleUsesRussianAppNameAndStrings() {
        val ruContext = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Капсула", ruContext.getString(R.string.app_name))
        assertEquals("Добро пожаловать в Капсулу", ruContext.getString(R.string.welcome_title))
    }

    @Test
    @Config(sdk = [34], qualifiers = "de")
    fun unsupportedLocaleFallsBackToEnglish() {
        val deContext = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Kapsula", deContext.getString(R.string.app_name))
        assertEquals("Welcome to Kapsula", deContext.getString(R.string.welcome_title))
    }

    @Test
    fun lockScreenShowsOnboardingAndCanRestorePasswordProtectedKey() {
        // Generate an encrypted key first, then wipe prefs to simulate a new device
        val sourceCrypto = CryptoManager(context, useKeyStore = false)
        sourceCrypto.generateAndSaveNewMasterKey()
        val encryptedKey = sourceCrypto.exportPasswordProtectedKey("SecretPass123")!!
        context.getSharedPreferences("kapsula_secure_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        val freshCrypto = CryptoManager(context, useKeyStore = false)

        val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        composeRule.setContent {
            MaterialTheme {
                LockScreen(activity = activity, crypto = freshCrypto, onUnlocked = {})
            }
        }
        composeRule.onNodeWithText("Welcome to Kapsula").assertIsDisplayed()
        composeRule.onNodeWithText("Create new vault").assertIsDisplayed()
        composeRule.onNodeWithText("Restore by key").assertIsDisplayed()

        // Paste encrypted key -> password field appears -> restore proceeds to PIN setup
        composeRule.onNodeWithText("Paste key (KAPSULA-1-... or encrypted key)")
            .performScrollTo()
            .performTextInput(encryptedKey)
        composeRule.onNodeWithText("Password for encrypted key")
            .performScrollTo()
            .assertIsDisplayed()
            .performTextInput("SecretPass123")
        composeRule.onNodeWithText("Restore by key")
            .performScrollTo()
            .performClick()
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithText("Set a PIN code (fallback for fingerprint unlock)")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Set a PIN code (fallback for fingerprint unlock)").assertIsDisplayed()
    }

    @Test
    fun mainScreenHasFabDropdownAndNoTopFolderIconOrLevelSubtitle() {
        crypto.generateAndSaveNewMasterKey()
        runBlocking {
            repo.createFolder(null, "Personal")
            repo.createNote(null, "Welcome Note", "• First item\nhttps://example.com")
        }

        composeRule.setContent {
            MaterialTheme {
                MainScreen(
                    repo = repo,
                    importExport = importExport,
                    currentFolderId = null,
                    onOpenFolder = {},
                    onOpenNote = {},
                    onOpenSettings = {}
                )
            }
        }

        composeRule.onNodeWithText("Kapsula").assertIsDisplayed()
        composeRule.onNodeWithText("Personal").assertIsDisplayed()
        composeRule.onNodeWithText("Welcome Note").assertIsDisplayed()

        // Top bar must NOT have a "New folder" icon button
        composeRule.onAllNodesWithContentDescription("New folder").assertCountEquals(0)
        // Folder card must NOT show "Folder" or "level" subtitles
        composeRule.onAllNodesWithText("level", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Папка", substring = true).assertCountEquals(0)

        // Clicking bottom + FAB opens dropdown asking for New note or New folder
        composeRule.onNodeWithContentDescription("Add").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("New note").assertIsDisplayed()
        composeRule.onNodeWithText("New folder").assertIsDisplayed()

        // Clicking Search still works
        composeRule.onNodeWithText("New folder").performClick()
        composeRule.onNodeWithText("Folder name").assertIsDisplayed()
    }

    @Test
    fun editorScreenShowsFormattingToolbarAndRendersTablesInPreview() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking {
            repo.createNote(null, "Table Test", "Initial text").id
        }

        composeRule.setContent {
            MaterialTheme {
                EditorScreen(
                    repo = repo,
                    importExport = importExport,
                    noteId = noteId,
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("Editor").assertIsDisplayed()

        // All required formatting & media buttons must be present
        composeRule.onNodeWithContentDescription("Bold").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Underline").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Bullet list").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Numbered list").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Insert table").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("Add column").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("Add row").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("Add image").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Take photo").performScrollTo().assertIsDisplayed()

        // Toggle to preview and verify the rendered table cells appear
        composeRule.onNodeWithContentDescription("Toggle edit/preview").performClick()
        composeRule.onNodeWithText("Preview").assertIsDisplayed()
        composeRule.onNodeWithText("Column 1").assertIsDisplayed()
        composeRule.onNodeWithText("Column 2").assertIsDisplayed()
        composeRule.onNodeWithText("Col 3").assertIsDisplayed()
    }

    @Test
    fun settingsScreenHasNoServerTokenFieldAndOffersEncryptedDbDownload() {
        crypto.generateAndSaveNewMasterKey()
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
        composeRule.onNodeWithText("Encrypted database sync").assertIsDisplayed()
        composeRule.onNodeWithText("Download encrypted DB from server").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Export encrypted DB (.enc)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Vault & backup password (OpenSSL)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Security & backups").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Save key to file").performScrollTo().assertIsDisplayed()

        // Must NOT ask for a server access token / key
        composeRule.onAllNodesWithText("Ключ доступа сервера", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Server token", substring = true).assertCountEquals(0)
    }
}
