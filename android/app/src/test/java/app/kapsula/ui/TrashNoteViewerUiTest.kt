package app.kapsula.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.R
import app.kapsula.crypto.CryptoManager
import app.kapsula.crypto.OpenSslCrypto
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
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
class TrashNoteViewerUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: KapsulaDatabase
    private lateinit var crypto: CryptoManager
    private lateinit var repo: VaultRepository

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
    }

    @After
    fun tearDown() {
        OpenSslCrypto.activeIterations = OpenSslCrypto.DEFAULT_ITERATIONS
        runCatching { composeRule.waitForIdle() }
        db.close()
    }

    @Test
    fun tappingTrashedNoteAtRootOpensReadOnlyViewerAndBackReturnsToRoot() {
        val note = runBlocking {
            val created = repo.createNote(null, "Old Recipe", "Unique deleted body content")
            repo.deleteNote(created.id)
            created
        }

        val trashTitle = context.getString(R.string.trash_title)
        val viewerTitle = context.getString(R.string.trash_note_viewer_title)
        val readOnlyLabel = context.getString(R.string.read_only_label)
        val editDesc = context.getString(R.string.edit_note)
        val backDesc = context.getString(R.string.back)
        var backCalls = 0

        composeRule.setContent {
            MaterialTheme {
                TrashScreen(
                    repo = repo,
                    currentTrashFolderId = null,
                    onOpenTrashFolder = {},
                    onBack = { backCalls += 1 }
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText(note.title).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(trashTitle).assertIsDisplayed()
        composeRule.onNodeWithText(note.title).performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Unique deleted body content").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(viewerTitle).assertIsDisplayed()
        composeRule.onNodeWithText(note.title).assertIsDisplayed()
        composeRule.onNodeWithText("Unique deleted body content").assertIsDisplayed()
        composeRule.onNodeWithText(readOnlyLabel).assertIsDisplayed()

        // Strictly no editing controls or editable inputs.
        composeRule.onAllNodesWithContentDescription(editDesc).assertCountEquals(0)
        composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText))
            .assertCountEquals(0)

        composeRule.onNodeWithContentDescription(backDesc).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText(trashTitle).fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithText(note.title).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(note.title).assertIsDisplayed()
        assertEquals(0, backCalls)
    }

    @Test
    fun tappingTrashedNoteInsideFolderOpensReadOnlyViewerAndBackReturnsToSameFolder() {
        val (folder, note) = runBlocking {
            val f = repo.createFolder(null, "Archive")
            val n = repo.createNote(f.id, "Nested Note", "Inside trashed folder body")
            repo.deleteFolderRecursive(f.id)
            f to n
        }

        val viewerTitle = context.getString(R.string.trash_note_viewer_title)
        val editDesc = context.getString(R.string.edit_note)
        val backDesc = context.getString(R.string.back)
        var currentTrashFolderId by mutableStateOf<String?>(folder.id)

        composeRule.setContent {
            MaterialTheme {
                TrashScreen(
                    repo = repo,
                    currentTrashFolderId = currentTrashFolderId,
                    onOpenTrashFolder = { currentTrashFolderId = it },
                    onBack = {}
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText(note.title).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(note.title).performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Inside trashed folder body").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(viewerTitle).assertIsDisplayed()
        composeRule.onNodeWithText(note.title).assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription(editDesc).assertCountEquals(0)
        composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText))
            .assertCountEquals(0)

        composeRule.onNodeWithContentDescription(backDesc).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText(note.title).fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithText(viewerTitle).fetchSemanticsNodes().isEmpty()
        }
        assertEquals(folder.id, currentTrashFolderId)
        composeRule.onNodeWithText(note.title).assertIsDisplayed()
    }
}
