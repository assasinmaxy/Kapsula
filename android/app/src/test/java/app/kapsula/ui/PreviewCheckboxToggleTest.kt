package app.kapsula.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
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
import app.kapsula.export.ImportExportManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class PreviewCheckboxToggleTest {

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
        db.close()
    }

    @Test
    fun toggleChecklistItemPreservesMarkersIndentationAndSkipsCodeBlocks() {
        val markdown = listOf(
            "Intro paragraph",
            "```markdown",
            "- [ ] inside code fence",
            "```",
            "- [ ] dash task",
            "    * [ ] indented star task",
            "  + [X] nested plus done",
            "Tail line"
        ).joinToString("\n")

        val afterFirst = MarkdownDocument.toggleChecklistItem(markdown, 0, true)
        assertEquals(
            listOf(
                "Intro paragraph",
                "```markdown",
                "- [ ] inside code fence",
                "```",
                "- [x] dash task",
                "    * [ ] indented star task",
                "  + [X] nested plus done",
                "Tail line"
            ).joinToString("\n"),
            afterFirst
        )

        val afterSecond = MarkdownDocument.toggleChecklistItem(afterFirst!!, 1, true)
        assertEquals(
            listOf(
                "Intro paragraph",
                "```markdown",
                "- [ ] inside code fence",
                "```",
                "- [x] dash task",
                "    * [x] indented star task",
                "  + [X] nested plus done",
                "Tail line"
            ).joinToString("\n"),
            afterSecond
        )

        val afterThirdUnchecked = MarkdownDocument.toggleChecklistItem(afterSecond!!, 2, false)
        assertEquals(
            listOf(
                "Intro paragraph",
                "```markdown",
                "- [ ] inside code fence",
                "```",
                "- [x] dash task",
                "    * [x] indented star task",
                "  + [ ] nested plus done",
                "Tail line"
            ).joinToString("\n"),
            afterThirdUnchecked
        )

        assertNull(MarkdownDocument.toggleChecklistItem(markdown, -1, true))
        assertNull(MarkdownDocument.toggleChecklistItem(markdown, 3, true))
    }

    @Test
    fun togglingCheckboxInPreviewUpdatesUiStaysInViewModePersistsAndReflectsInEditMode() {
        val initialMarkdown = listOf(
            "Header note",
            "",
            "- [ ] Buy milk",
            "  * [ ] Oat milk",
            "+ [x] Done item"
        ).joinToString("\n")
        val noteId = runBlocking {
            repo.createNote(null, "Shopping", initialMarkdown).id
        }
        val editDesc = context.getString(R.string.edit_note)

        composeRule.setContent {
            MaterialTheme {
                EditorScreen(
                    repo = repo,
                    importExport = importExport,
                    noteId = noteId,
                    onBack = {},
                    startInEdit = false
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Buy milk").fetchSemanticsNodes().isNotEmpty()
        }

        // Starts in preview mode with 3 interactive checkboxes.
        composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText))
            .assertCountEquals(0)
        val checkboxes = composeRule.onAllNodes(isToggleable())
        checkboxes.assertCountEquals(3)
        checkboxes[0].assertIsEnabled().assertIsOff()
        checkboxes[1].assertIsEnabled().assertIsOff()
        checkboxes[2].assertIsEnabled().assertIsOn()

        // Toggle the nested "* [ ] Oat milk" checkbox ON and the "+ [x] Done item" OFF.
        checkboxes[1].performClick()
        composeRule.waitForIdle()
        checkboxes[2].performClick()
        composeRule.waitForIdle()

        // Remains in view mode (no editable text fields, Edit button still visible).
        composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText))
            .assertCountEquals(0)
        composeRule.onNodeWithContentDescription(editDesc).assertIsDisplayed()

        // UI state reflects toggles immediately.
        val updatedCheckboxes = composeRule.onAllNodes(isToggleable())
        updatedCheckboxes[0].assertIsOff()
        updatedCheckboxes[1].assertIsOn()
        updatedCheckboxes[2].assertIsOff()

        // Persisted markdown preserves indentation, bullet markers, and other lines.
        val expectedMarkdown = listOf(
            "Header note",
            "",
            "- [ ] Buy milk",
            "  * [x] Oat milk",
            "+ [ ] Done item"
        ).joinToString("\n")
        composeRule.waitUntil(timeoutMillis = 10_000) {
            runBlocking { repo.getNote(noteId)?.content } == expectedMarkdown
        }
        assertEquals(expectedMarkdown, runBlocking { repo.getNote(noteId)?.content })

        // Switching to edit mode displays the updated checkbox states.
        composeRule.onNodeWithContentDescription(editDesc).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithContentDescription("Unchecked").assertCountEquals(2)
        composeRule.onAllNodesWithContentDescription("Checked").assertCountEquals(1)
    }

    @Test
    fun trashReadOnlyViewerDisablesCheckboxesAndDoesNotMutateNote() {
        val originalMarkdown = listOf(
            "- [ ] Trashed task",
            "  * [x] Already done"
        ).joinToString("\n")
        val note = runBlocking {
            val created = repo.createNote(null, "Deleted Checklist", originalMarkdown)
            repo.deleteNote(created.id)
            created
        }

        composeRule.setContent {
            MaterialTheme {
                TrashScreen(
                    repo = repo,
                    currentTrashFolderId = null,
                    onOpenTrashFolder = {},
                    onBack = {}
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText(note.title).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(note.title).performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Trashed task").fetchSemanticsNodes().isNotEmpty()
        }

        val checkboxes = composeRule.onAllNodes(isToggleable())
        checkboxes.assertCountEquals(2)
        checkboxes[0].assertIsNotEnabled().assertIsOff()
        checkboxes[1].assertIsNotEnabled().assertIsOn()

        // Attempt to click the disabled checkboxes; trashed note must remain untouched.
        checkboxes[0].performClick()
        checkboxes[1].performClick()
        composeRule.waitForIdle()

        checkboxes[0].assertIsOff()
        checkboxes[1].assertIsOn()
        val persisted = runBlocking { repo.getNoteIncludingDeleted(note.id) }
        assertEquals(originalMarkdown, persisted?.content)
    }
}
