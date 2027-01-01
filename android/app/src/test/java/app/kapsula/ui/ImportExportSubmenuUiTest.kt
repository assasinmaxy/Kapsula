package app.kapsula.ui

import android.content.Context
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import app.kapsula.export.ImportExportManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class ImportExportSubmenuUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: KapsulaDatabase
    private lateinit var crypto: CryptoManager
    private lateinit var repo: VaultRepository
    private lateinit var importExport: ImportExportManager
    private lateinit var launchedContracts: MutableList<LaunchedCall>
    private lateinit var registryOwner: ActivityResultRegistryOwner

    private data class LaunchedCall(
        val contract: ActivityResultContract<*, *>,
        val input: Any?
    )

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

        launchedContracts = mutableListOf()
        val fakeRegistry = object : ActivityResultRegistry() {
            override fun <I : Any?, O : Any?> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?
            ) {
                launchedContracts.add(LaunchedCall(contract, input))
            }
        }
        registryOwner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = fakeRegistry
        }
    }

    @After
    fun tearDown() {
        runCatching { composeRule.waitForIdle() }
    }

    private fun setMainScreenContent(currentFolderId: String? = null) {
        composeRule.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                    MainScreen(
                        repo = repo,
                        importExport = importExport,
                        currentFolderId = currentFolderId,
                        onOpenFolder = {},
                        onOpenNote = {},
                        onOpenSettings = {}
                    )
                }
            }
        }
    }

    private fun openImportExportSubmenu() {
        composeRule.onNodeWithContentDescription("Menu").performClick()
        composeRule.onNodeWithText("Import and export").performClick()
    }

    @Test
    fun mainMenuShowsImportExportSubmenuAndHidesMovedItemsAtTopLevel() {
        runBlocking {
            repo.createNote(null, "Seed Note", "Body")
        }
        setMainScreenContent()

        composeRule.onNodeWithContentDescription("Menu").performClick()
        composeRule.onNodeWithText("Import and export").assertIsDisplayed()
        composeRule.onAllNodesWithText("Export current folder").assertCountEquals(0)
        composeRule.onAllNodesWithText("Export all notes to folder").assertCountEquals(0)
        composeRule.onAllNodesWithText("Export note (.md)").assertCountEquals(0)
        composeRule.onAllNodesWithText("Import file (.md / .txt)").assertCountEquals(0)
        composeRule.onAllNodesWithText("Import folder").assertCountEquals(0)
        composeRule.onAllNodesWithText("Import encrypted database (.enc)").assertCountEquals(0)
    }

    @Test
    fun openingImportExportSubmenuDisplaysAllSixActionsAndBackReturnsToMainMenu() {
        setMainScreenContent()

        openImportExportSubmenu()
        composeRule.onNodeWithText("Export current folder").assertIsDisplayed()
        composeRule.onNodeWithText("Export all notes to folder").assertIsDisplayed()
        composeRule.onNodeWithText("Export note (.md)").assertIsDisplayed()
        composeRule.onNodeWithText("Import file (.md / .txt)").assertIsDisplayed()
        composeRule.onNodeWithText("Import folder").assertIsDisplayed()
        composeRule.onNode(hasText("Import encrypted database (.enc)") and hasAnyAncestor(isPopup())).assertIsDisplayed()

        // Clicking the submenu header returns to the top-level menu
        composeRule.onNodeWithText("Import and export").performClick()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        composeRule.onNodeWithText("Trash").assertIsDisplayed()
        composeRule.onAllNodesWithText("Export current folder").assertCountEquals(0)
    }

    @Test
    fun exportCurrentFolderButtonLaunchesOpenDocumentTree() {
        setMainScreenContent()

        openImportExportSubmenu()
        composeRule.onNodeWithText("Export current folder").performClick()

        assertEquals(1, launchedContracts.size)
        val call = launchedContracts.single()
        assertTrue(call.contract is ActivityResultContracts.OpenDocumentTree)
        assertNull(call.input)
    }

    @Test
    fun exportAllNotesToFolderButtonLaunchesOpenDocumentTree() {
        setMainScreenContent()

        openImportExportSubmenu()
        composeRule.onNodeWithText("Export all notes to folder").performClick()

        assertEquals(1, launchedContracts.size)
        val call = launchedContracts.single()
        assertTrue(call.contract is ActivityResultContracts.OpenDocumentTree)
        assertNull(call.input)
    }

    @Test
    fun importFileButtonLaunchesOpenDocumentForTextMimeTypes() {
        setMainScreenContent()

        openImportExportSubmenu()
        composeRule.onNodeWithText("Import file (.md / .txt)").performClick()

        assertEquals(1, launchedContracts.size)
        val call = launchedContracts.single()
        assertTrue(call.contract is ActivityResultContracts.OpenDocument)
        assertArrayEquals(arrayOf("text/*"), call.input as Array<*>)
    }

    @Test
    fun importFolderButtonLaunchesOpenDocumentTree() {
        setMainScreenContent()

        openImportExportSubmenu()
        composeRule.onNodeWithText("Import folder").performClick()

        assertEquals(1, launchedContracts.size)
        val call = launchedContracts.single()
        assertTrue(call.contract is ActivityResultContracts.OpenDocumentTree)
        assertNull(call.input)
    }

    @Test
    fun importEncryptedDbButtonLaunchesOpenDocumentForAnyFile() {
        setMainScreenContent()

        openImportExportSubmenu()
        composeRule.onNode(hasText("Import encrypted database (.enc)") and hasAnyAncestor(isPopup())).performClick()

        assertEquals(1, launchedContracts.size)
        val call = launchedContracts.single()
        assertTrue(call.contract is ActivityResultContracts.OpenDocument)
        assertArrayEquals(arrayOf("*/*"), call.input as Array<*>)
    }

    @Test
    fun exportNoteButtonOpensPickerAndLaunchesCreateDocumentForSelectedNote() {
        runBlocking {
            repo.createNote(null, "Alpha: Report?", "Content A")
            repo.createNote(null, "Beta Note", "Content B")
        }
        setMainScreenContent()

        openImportExportSubmenu()
        composeRule.onNodeWithText("Export note (.md)").performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Select note to export").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Select note to export").assertIsDisplayed()
        composeRule.onNode(hasText("Alpha: Report?") and hasAnyAncestor(isDialog())).assertIsDisplayed()
        composeRule.onNode(hasText("Beta Note") and hasAnyAncestor(isDialog())).assertIsDisplayed()

        composeRule.onNode(hasText("Alpha: Report?") and hasAnyAncestor(isDialog())).performClick()

        assertEquals(1, launchedContracts.size)
        val call = launchedContracts.single()
        assertTrue(call.contract is ActivityResultContracts.CreateDocument)
        assertEquals("Alpha_ Report_.md", call.input)
    }

    @Test
    fun exportNotePickerShowsEmptyMessageWhenNoNotesExist() {
        setMainScreenContent()

        openImportExportSubmenu()
        composeRule.onNodeWithText("Export note (.md)").performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("No notes to export").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("No notes to export").assertIsDisplayed()
        assertTrue(launchedContracts.isEmpty())
    }

    @Test
    fun exportAllNotesIsNoLongerInSettingsBackupsSection() {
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

        composeRule.onNodeWithText("Backups & notes").performClick()
        composeRule.onAllNodesWithText("Export all notes to folder").assertCountEquals(0)
    }

    @Test
    fun exportNoteIsNoLongerInEditorScreenOverflowMenu() {
        val noteId = runBlocking {
            repo.createNote(null, "Editor Menu Test", "Some text").id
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

        composeRule.onNodeWithContentDescription("Menu").performClick()
        composeRule.onNodeWithText("Save as template").assertIsDisplayed()
        composeRule.onAllNodesWithText("Export note (.md)").assertCountEquals(0)
    }
}
