package app.kapsula.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.crypto.OpenSslCrypto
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
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class FolderRenameUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: KapsulaDatabase
    private lateinit var crypto: CryptoManager
    private lateinit var repo: VaultRepository
    private lateinit var importExport: ImportExportManager

    @Before
    fun setUp() {
        OpenSslCrypto.activeIterations = 10_000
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
        OpenSslCrypto.activeIterations = OpenSslCrypto.DEFAULT_ITERATIONS
        runCatching { composeRule.waitForIdle() }
    }

    @Test
    fun tappingFolderTitleEntersEditModeAndDoneUpdatesTitleAndPersists() {
        val folderId = runBlocking { repo.createFolder(null, "Work").id }

        composeRule.setContent {
            MaterialTheme {
                MainScreen(
                    repo = repo,
                    importExport = importExport,
                    currentFolderId = folderId,
                    onOpenFolder = {},
                    onOpenNote = {},
                    onOpenSettings = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Work").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(MainScreenTestTags.FOLDER_TITLE_TEXT).assertIsDisplayed()
        composeRule.onNodeWithText("Work").assertIsDisplayed()

        composeRule.onNodeWithTag(MainScreenTestTags.FOLDER_TITLE_TEXT).performClick()
        composeRule.onNodeWithTag(MainScreenTestTags.FOLDER_TITLE_INPUT).assertIsDisplayed()

        composeRule.onNodeWithTag(MainScreenTestTags.FOLDER_TITLE_INPUT)
            .performTextReplacement("Projects")
        composeRule.onNodeWithTag(MainScreenTestTags.FOLDER_TITLE_INPUT)
            .performImeAction()

        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag(MainScreenTestTags.FOLDER_TITLE_INPUT).assertCountEquals(0)
        composeRule.onNodeWithTag(MainScreenTestTags.FOLDER_TITLE_TEXT).assertIsDisplayed()
        composeRule.onNodeWithText("Projects").assertIsDisplayed()

        val stored = runBlocking { repo.getFolder(folderId) }
        assertEquals("Projects", stored?.name)
    }

    @Test
    fun cancelEditDoesNotSaveEmptyOrModifiedName() {
        val folderId = runBlocking { repo.createFolder(null, "Work").id }

        composeRule.setContent {
            MaterialTheme {
                MainScreen(
                    repo = repo,
                    importExport = importExport,
                    currentFolderId = folderId,
                    onOpenFolder = {},
                    onOpenNote = {},
                    onOpenSettings = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Work").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(MainScreenTestTags.FOLDER_TITLE_TEXT).performClick()
        composeRule.onNodeWithTag(MainScreenTestTags.FOLDER_TITLE_INPUT)
            .performTextReplacement("")
        composeRule.onNodeWithContentDescription("Cancel").performClick()

        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag(MainScreenTestTags.FOLDER_TITLE_INPUT).assertCountEquals(0)
        composeRule.onNodeWithText("Work").assertIsDisplayed()

        val stored = runBlocking { repo.getFolder(folderId) }
        assertEquals("Work", stored?.name)
    }

    @Test
    fun confirmingBlankNameDoesNotOverwriteOriginalName() {
        val folderId = runBlocking { repo.createFolder(null, "Work").id }

        composeRule.setContent {
            MaterialTheme {
                MainScreen(
                    repo = repo,
                    importExport = importExport,
                    currentFolderId = folderId,
                    onOpenFolder = {},
                    onOpenNote = {},
                    onOpenSettings = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Work").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(MainScreenTestTags.FOLDER_TITLE_TEXT).performClick()
        composeRule.onNodeWithTag(MainScreenTestTags.FOLDER_TITLE_INPUT)
            .performTextReplacement("   ")
        composeRule.onNodeWithTag(MainScreenTestTags.FOLDER_TITLE_INPUT)
            .performImeAction()

        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag(MainScreenTestTags.FOLDER_TITLE_INPUT).assertCountEquals(0)
        composeRule.onNodeWithText("Work").assertIsDisplayed()

        val stored = runBlocking { repo.getFolder(folderId) }
        assertEquals("Work", stored?.name)
    }

    @Test
    fun tappingRootTitleDoesNotEnterEditMode() {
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

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Kapsula").assertIsDisplayed().performClick()
        composeRule.onAllNodesWithTag(MainScreenTestTags.FOLDER_TITLE_INPUT).assertCountEquals(0)
    }
}
