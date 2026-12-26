package app.kapsula.ui

import android.content.Context
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-w411dp-h915dp-xxhdpi")
class MainScreenSelectionTest {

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
        // Do not close the in-memory Room DB here: Compose's collectAsState flows
        // (released asynchronously by Robolectric's main looper after the test)
        // can still query it, causing flaky "connection pool has been closed".
    }

    private fun setMainScreenContent(
        currentFolderId: String? = null,
        onOpenFolder: (String?) -> Unit = {},
        onOpenNote: (String) -> Unit = {},
        onBackDispatcher: (OnBackPressedDispatcher) -> Unit = {}
    ) {
        composeRule.setContent {
            val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            if (dispatcher != null) {
                onBackDispatcher(dispatcher)
            }
            KapsulaTheme {
                MainScreen(
                    repo = repo,
                    importExport = importExport,
                    currentFolderId = currentFolderId,
                    onOpenFolder = onOpenFolder,
                    onOpenNote = onOpenNote,
                    onOpenSettings = {}
                )
            }
        }
    }

    @Test
    fun longClickOnNoteEntersSelectionModeWithCountOne() {
        val note = runBlocking {
            repo.createNote(null, "First Note", "Body text")
        }

        setMainScreenContent()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag(MainScreenTestTags.noteRow(note.id))
                .fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag(MainScreenTestTags.noteRow(note.id))
            .performTouchInput { longClick() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(MainScreenTestTags.SELECTION_TOP_BAR).assertIsDisplayed()
        composeRule.onNodeWithTag(MainScreenTestTags.SELECTION_COUNT_TEXT)
            .assertIsDisplayed()
            .assertTextEquals("1")
        composeRule.onNodeWithTag(MainScreenTestTags.noteCheckbox(note.id))
            .assertIsDisplayed()
            .assertIsOn()
    }

    @Test
    fun selectingMultipleNotesAndFoldersUpdatesCount() {
        val folder = runBlocking { repo.createFolder(null, "Projects") }
        val note1 = runBlocking { repo.createNote(null, "Note One", "Text 1") }
        val note2 = runBlocking { repo.createNote(null, "Note Two", "Text 2") }
        var openedNoteId: String? = null
        var openedFolderId: String? = null

        setMainScreenContent(
            onOpenFolder = { openedFolderId = it },
            onOpenNote = { openedNoteId = it }
        )

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag(MainScreenTestTags.noteRow(note1.id)).fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithTag(MainScreenTestTags.folderRow(folder.id)).fetchSemanticsNodes().isNotEmpty()
        }

        // Long-click first note to enter selection mode
        composeRule.onNodeWithTag(MainScreenTestTags.noteRow(note1.id))
            .performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(MainScreenTestTags.SELECTION_COUNT_TEXT).assertTextEquals("1")
        composeRule.onNodeWithTag(MainScreenTestTags.noteCheckbox(note2.id)).assertIsOff()
        composeRule.onNodeWithTag(MainScreenTestTags.folderCheckbox(folder.id)).assertIsOff()

        // Normal tap selects folder (does not open it)
        composeRule.onNodeWithTag(MainScreenTestTags.folderRow(folder.id)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(MainScreenTestTags.SELECTION_COUNT_TEXT).assertTextEquals("2")
        composeRule.onNodeWithTag(MainScreenTestTags.folderCheckbox(folder.id)).assertIsOn()
        assertNull(openedFolderId)

        // Normal tap selects second note (does not open it)
        composeRule.onNodeWithTag(MainScreenTestTags.noteRow(note2.id)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(MainScreenTestTags.SELECTION_COUNT_TEXT).assertTextEquals("3")
        composeRule.onNodeWithTag(MainScreenTestTags.noteCheckbox(note2.id)).assertIsOn()
        assertNull(openedNoteId)

        // Tapping again deselects second note
        composeRule.onNodeWithTag(MainScreenTestTags.noteRow(note2.id)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(MainScreenTestTags.SELECTION_COUNT_TEXT).assertTextEquals("2")
        composeRule.onNodeWithTag(MainScreenTestTags.noteCheckbox(note2.id)).assertIsOff()
    }

    @Test
    fun moveButtonOpensPickerMovesItemsAndClearsSelection() {
        val targetFolder = runBlocking { repo.createFolder(null, "Archive") }
        val movingFolder = runBlocking { repo.createFolder(null, "Drafts") }
        val movingNote = runBlocking { repo.createNote(null, "Report", "Content") }

        setMainScreenContent()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag(MainScreenTestTags.noteRow(movingNote.id)).fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithTag(MainScreenTestTags.folderRow(movingFolder.id)).fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithTag(MainScreenTestTags.folderRow(targetFolder.id)).fetchSemanticsNodes().isNotEmpty()
        }

        // Select note and folder
        composeRule.onNodeWithTag(MainScreenTestTags.noteRow(movingNote.id))
            .performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(MainScreenTestTags.folderRow(movingFolder.id)).performClick()
        composeRule.waitForIdle()

        // Open move picker
        composeRule.onNodeWithTag(MainScreenTestTags.SELECTION_MOVE_BUTTON).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag(FolderPickerTestTags.DIALOG)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(FolderPickerTestTags.DIALOG).assertIsDisplayed()

        // Scroll to and select target folder
        val targetTag = FolderPickerTestTags.folderItem(targetFolder.id)
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag(FolderPickerTestTags.FOLDER_LIST)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(targetTag).performScrollTo()
        composeRule.onNodeWithTag(targetTag).performClick()

        // Wait for move to complete and selection mode to exit
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag(MainScreenTestTags.SELECTION_TOP_BAR)
                .fetchSemanticsNodes().isEmpty()
        }

        val movedNote = runBlocking { repo.getNote(movingNote.id) }
        val movedFolder = runBlocking { repo.getFolder(movingFolder.id) }
        assertNotNull(movedNote)
        assertNotNull(movedFolder)
        assertEquals(targetFolder.id, movedNote?.folderId)
        assertEquals(targetFolder.id, movedFolder?.parentId)

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Moved 2 items").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun movingSelectedItemsToRootWorks() {
        val parentFolder = runBlocking { repo.createFolder(null, "Work") }
        val childFolder = runBlocking { repo.createFolder(parentFolder.id, "Sub") }
        val childNote = runBlocking { repo.createNote(parentFolder.id, "Nested Note", "Details") }

        setMainScreenContent(currentFolderId = parentFolder.id)

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag(MainScreenTestTags.noteRow(childNote.id)).fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithTag(MainScreenTestTags.folderRow(childFolder.id)).fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag(MainScreenTestTags.noteRow(childNote.id))
            .performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(MainScreenTestTags.folderRow(childFolder.id)).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(MainScreenTestTags.SELECTION_MOVE_BUTTON).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag(FolderPickerTestTags.DIALOG)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(FolderPickerTestTags.DIALOG).assertIsDisplayed()

        // Choose Root
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag(FolderPickerTestTags.ROOT_ITEM)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(FolderPickerTestTags.ROOT_ITEM).performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag(MainScreenTestTags.SELECTION_TOP_BAR)
                .fetchSemanticsNodes().isEmpty()
        }

        val movedNote = runBlocking { repo.getNote(childNote.id) }
        val movedFolder = runBlocking { repo.getFolder(childFolder.id) }
        assertNotNull(movedNote)
        assertNotNull(movedFolder)
        assertNull(movedNote?.folderId)
        assertNull(movedFolder?.parentId)
    }

    @Test
    fun deleteButtonMovesSelectedItemsToTrashAndClearsSelection() {
        val folder = runBlocking { repo.createFolder(null, "TempFolder") }
        val note = runBlocking { repo.createNote(null, "TempNote", "Body") }
        val keepNote = runBlocking { repo.createNote(null, "KeepNote", "Stay") }

        setMainScreenContent()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag(MainScreenTestTags.noteRow(note.id)).fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithTag(MainScreenTestTags.folderRow(folder.id)).fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag(MainScreenTestTags.noteRow(note.id))
            .performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(MainScreenTestTags.folderRow(folder.id)).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(MainScreenTestTags.SELECTION_DELETE_BUTTON).performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag(MainScreenTestTags.SELECTION_TOP_BAR)
                .fetchSemanticsNodes().isEmpty()
        }

        val deletedNoteEntity = runBlocking { db.dao().getNoteById(note.id) }
        val deletedFolderEntity = runBlocking { db.dao().getFolderById(folder.id) }
        val keptNoteEntity = runBlocking { db.dao().getNoteById(keepNote.id) }

        assertTrue("Expected selected note to be deleted (in trash)", deletedNoteEntity?.deleted == true)
        assertTrue("Expected selected folder to be deleted (in trash)", deletedFolderEntity?.deleted == true)
        assertFalse("Expected unselected note to remain active", keptNoteEntity?.deleted == true)

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Deleted 2 items").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun backPressInSelectionModeExitsSelectionModeAndClearsSelection() {
        val note = runBlocking { repo.createNote(null, "Note A", "Body A") }
        var backDispatcher: OnBackPressedDispatcher? = null

        setMainScreenContent(
            onBackDispatcher = { backDispatcher = it }
        )

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag(MainScreenTestTags.noteRow(note.id))
                .fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag(MainScreenTestTags.noteRow(note.id))
            .performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(MainScreenTestTags.SELECTION_TOP_BAR).assertIsDisplayed()

        assertNotNull(backDispatcher)
        composeRule.runOnUiThread {
            backDispatcher!!.onBackPressed()
        }
        composeRule.waitForIdle()

        composeRule.onAllNodesWithTag(MainScreenTestTags.SELECTION_TOP_BAR)
            .fetchSemanticsNodes()
            .let { assertTrue("Expected selection bar to be gone after Back press", it.isEmpty()) }
        composeRule.onAllNodesWithTag(MainScreenTestTags.noteCheckbox(note.id))
            .fetchSemanticsNodes()
            .let { assertTrue("Expected selection checkboxes to be hidden after Back press", it.isEmpty()) }
    }
}
