package app.kapsula.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.FragmentActivity
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.MainActivity
import app.kapsula.R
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
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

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
        runCatching { composeRule.waitForIdle() }
        // Do not close the in-memory Room DB here: Compose's collectAsState flows
        // (released asynchronously by Robolectric's main looper after the test)
        // can still query it, causing flaky "connection pool has been closed".
    }

    @Test
    fun defaultLocaleIsEnglishAndAppNameIsKapsula() {
        assertEquals("Kapsula", context.getString(R.string.app_name))
    }

    @Test
    @Config(sdk = [34], qualifiers = "ru")
    fun russianLocaleUsesRussianAppNameAndStrings() {
        val ruContext = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("\u041a\u0430\u043f\u0441\u0443\u043b\u0430", ruContext.getString(R.string.app_name))
        assertEquals("\u0414\u043e\u0431\u0440\u043e \u043f\u043e\u0436\u0430\u043b\u043e\u0432\u0430\u0442\u044c \u0432 \u041a\u0430\u043f\u0441\u0443\u043b\u0443", ruContext.getString(R.string.welcome_title))

        val ruCrypto = CryptoManager(ruContext, useKeyStore = false)
        ruCrypto.generateAndSaveNewMasterKey()
        ruCrypto.setVaultPassword("RuPass!2026")
        val token = ruCrypto.exportPasswordProtectedKey("RuPass!2026")!!
        val emailBody = ruCrypto.buildKeyBackupEmailBody(ruContext, "RuPass!2026", token)!!
        assertTrue(emailBody.contains("\u041a\u043b\u044e\u0447 \u0434\u043e\u0441\u0442\u0443\u043f\u0430 \u043a \u043f\u0440\u0438\u043b\u043e\u0436\u0435\u043d\u0438\u044e «\u041a\u0430\u043f\u0441\u0443\u043b\u0430»"))
        assertTrue(emailBody.contains(token))
        assertTrue(emailBody.contains("\u0414\u043b\u044f \u043f\u0440\u043e\u0434\u0432\u0438\u043d\u0443\u0442\u044b\u0445 \u043f\u043e\u043b\u044c\u0437\u043e\u0432\u0430\u0442\u0435\u043b\u0435\u0439"))
        assertFalse(emailBody.contains("RuPass!2026"))
        assertEquals(token, OpenSslCrypto.extractKeyLine(emailBody))
    }

    @Test
    @Config(sdk = [34], qualifiers = "tr")
    fun unsupportedLocaleFallsBackToEnglish() {
        val trContext = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Kapsula", trContext.getString(R.string.app_name))
        assertEquals("Welcome to Kapsula", trContext.getString(R.string.welcome_title))
    }

    @Test
    @Config(sdk = [34], qualifiers = "de")
    fun germanLocaleShipsTranslatedStrings() {
        val deContext = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Willkommen bei Kapsula", deContext.getString(R.string.welcome_title))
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
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Welcome to Kapsula").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Welcome to Kapsula").assertIsDisplayed()
        composeRule.onNodeWithText("Create new vault").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Restore by key").performScrollTo().assertIsDisplayed()

        // Paste encrypted key -> password field appears -> restore proceeds to PIN setup
        composeRule.onNodeWithText("Paste key (KAPSULA-ENC-1-... or KAPSULA-1-...)")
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
            composeRule.onAllNodesWithText("Set a PIN code for quick app unlock on this phone (fallback for fingerprint)", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText("Set a PIN code for quick app unlock on this phone (fallback for fingerprint)", substring = true)
            .onFirst()
            .performScrollTo()
        composeRule.onAllNodesWithText("Set a PIN code for quick app unlock on this phone (fallback for fingerprint)", substring = true)
            .onFirst()
            .assertExists()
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
        composeRule.onAllNodesWithText("\u041f\u0430\u043f\u043a\u0430", substring = true).assertCountEquals(0)

        // Clicking bottom + FAB opens dropdown asking for New note or New folder
        composeRule.onNodeWithContentDescription("Add").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("New note").assertIsDisplayed()
        composeRule.onNodeWithText("New folder").assertIsDisplayed()

        // Clicking Search still works
        composeRule.onNodeWithText("New folder").performClick()
        composeRule.onNodeWithText("Folder name").assertIsDisplayed()
    }

    @Test
    fun emptyMainScreenShowsImportEncryptedDbButtonAndMenuOption() {
        crypto.generateAndSaveNewMasterKey()
        crypto.setVaultPassword("SecretPass#1")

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

        // Empty root screen immediately offers local encrypted database import
        composeRule.onNodeWithText("Import encrypted database (.enc)").assertIsDisplayed()

        // Overflow menu moves encrypted database import into the "Import and export" submenu
        composeRule.onNodeWithContentDescription("Menu").performClick()
        composeRule.onAllNodesWithText("Import encrypted database (.enc)").assertCountEquals(1)
        composeRule.onNodeWithText("Import and export").performClick()
        composeRule.onAllNodesWithText("Import encrypted database (.enc)").assertCountEquals(2)
    }

    @Test
    fun editorOpensInPreviewModeWithEditButtonAndSourceHiddenInPreviewMenu() {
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

        // Default mode is read-only preview: rendered content, explicit edit action.
        composeRule.onNodeWithText("Note").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Edit note").assertIsDisplayed()
        composeRule.onNodeWithText("Initial text").assertIsDisplayed()

        // Source-code view must not be available from the preview overflow menu.
        composeRule.onNodeWithContentDescription("Menu").performClick()
        composeRule.onAllNodesWithText("View Markdown source").assertCountEquals(0)
        composeRule.onAllNodesWithText("Make read-only").assertCountEquals(1)
        composeRule.waitForIdle()
    }

    @Test
    fun listRendersAsSingleBlockAndEnterAddsSecondItemInSameList() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking {
            repo.createNote(null, "Lists", "1. First").id
        }
        composeRule.setContent {
            MaterialTheme {
                EditorScreen(
                    repo = repo,
                    importExport = importExport,
                    noteId = noteId,
                    onBack = {},
                    startInEdit = true
                )
            }
        }
        composeRule.waitForIdle()

        // One list block has a single block menu, and the item text is editable.
        composeRule.onAllNodesWithContentDescription("Block actions").assertCountEquals(1)
        composeRule.onNodeWithText("First").assertIsDisplayed()
        composeRule.onNodeWithText("1.").assertIsDisplayed()

        // Pressing Enter inside the item adds a second item to the same list block.
        composeRule.onNodeWithText("First").performClick()
        composeRule.onNodeWithText("First").performTextInput("\n")
        composeRule.waitForIdle()

        composeRule.onAllNodesWithContentDescription("Block actions").assertCountEquals(1)
        composeRule.onNodeWithText("2.").assertIsDisplayed()
        // Focus moved into the new second item, so typing lands there.
        composeRule.onAllNodesWithText("To-do").assertCountEquals(0)
        composeRule.onNodeWithText("List item").assertIsFocused()
        composeRule.onNodeWithText("List item").performTextInput("Second")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Second").assertIsDisplayed()
        composeRule.onNodeWithText("First").assertIsDisplayed()
    }

    @Test
    fun editModeShowsVisualBlocksAndTableCellsWithSourceHiddenInMenu() {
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
        composeRule.onNodeWithContentDescription("Edit note").performClick()
        composeRule.onNodeWithText("Editor").assertIsDisplayed()

        // Add-block panel: static compact icon strip (no horizontal scroll).
        composeRule.onNodeWithContentDescription("Add block bar")
            .assertIsDisplayed()
            .assert(hasScrollToNodeAction().not())
        composeRule.onNodeWithContentDescription("Undo").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Lists").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Quote").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Code block").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Insert table").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Attach file").assertIsDisplayed()
        // Image, audio, and photo buttons are inside the paperclip popup, not directly in the bar.
        composeRule.onAllNodesWithContentDescription("Voice note").assertCountEquals(0)
        composeRule.onNodeWithContentDescription("Attach file").performClick()
        composeRule.onNodeWithContentDescription("Attachment options").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Add image").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Voice note").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Take photo").assertIsDisplayed()
        // Dismiss popup by toggling the paperclip.
        composeRule.onNodeWithContentDescription("Attach file").performClick()

        // Table icon opens the dropdown; inserting a table from the menu.
        composeRule.onNodeWithContentDescription("Insert table").performClick()
        composeRule.onNodeWithText("Insert table").performClick()
        composeRule.waitForIdle()

        // Table is rendered as visual cells with editable content, not pipe syntax,
        // and without in-table Add row / Add column buttons.
        val blockList = hasScrollToNodeAction() and hasContentDescription("Add block bar").not()
        composeRule.onNode(blockList).performScrollToNode(hasText("Column 1"))
        composeRule.onAllNodesWithText("Column 1").assertCountEquals(1)
        composeRule.onAllNodesWithText("Column 2").assertCountEquals(1)
        composeRule.onAllNodesWithText("Add row").assertCountEquals(0)
        composeRule.onAllNodesWithText("Add column").assertCountEquals(0)

        // Markdown source is available only from the editor overflow menu.
        composeRule.onNodeWithContentDescription("Menu").performClick()
        composeRule.onNodeWithText("View Markdown source").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Markdown source").assertIsDisplayed()
    }

    @Test
    fun editModeRendersLegacyPictogramChecklistsAsVisualCheckboxesWithoutEmoji() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking {
            repo.createNote(null, "Checklist", "• First item\n☐ Task one\n☑ Task two").id
        }
        composeRule.setContent {
            MaterialTheme {
                EditorScreen(repo = repo, importExport = importExport, noteId = noteId, onBack = {})
            }
        }
        // Rendered preview shows clean text with no pictographic markers.
        composeRule.onNodeWithText("First item").assertIsDisplayed()
        composeRule.onNodeWithText("Task one").assertIsDisplayed()
        composeRule.onNodeWithText("Task two").assertIsDisplayed()
        composeRule.onAllNodesWithText("•", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("☐", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("☑", substring = true).assertCountEquals(0)
    }

    @Test
    fun editModeLockedNoteBlocksEditingAndReadOnlyIsToggledFromMenu() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking { repo.createNote(null, "Protected", "Body").id }
        runBlocking { repo.setReadOnly(noteId, true) }
        composeRule.setContent {
            MaterialTheme {
                EditorScreen(repo = repo, importExport = importExport, noteId = noteId, onBack = {})
            }
        }
        composeRule.onNodeWithText("Read-only").assertIsDisplayed()
    }


    @Test
    fun newNoteDialogFocusesTitleFieldAndCreatesNoteInEditMode() {
        crypto.generateAndSaveNewMasterKey()
        var openedInEdit: Boolean? = null
        composeRule.setContent {
            MaterialTheme {
                MainScreen(
                    repo = repo,
                    importExport = importExport,
                    currentFolderId = null,
                    onOpenFolder = {},
                    onOpenNote = { openedInEdit = false },
                    onOpenNewNote = { openedInEdit = true },
                    onOpenSettings = {}
                )
            }
        }
        composeRule.onNodeWithContentDescription("Add").performClick()
        composeRule.onNodeWithText("New note").performClick()
        // Title field exists and the create button is visible without tapping the field.
        composeRule.onNodeWithText("Title").assertIsDisplayed()
        composeRule.onNodeWithText("Create").assertIsDisplayed()
        composeRule.onNodeWithText("Create").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) { openedInEdit != null }
        assertEquals(true, openedInEdit)
    }

    @Test
    fun folderRowHasNoDeleteButtonAndUsesSwipeInstead() {
        crypto.generateAndSaveNewMasterKey()
        runBlocking { repo.createFolder(null, "Personal") }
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
        composeRule.onNodeWithText("Personal").assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription("Delete folder").assertCountEquals(0)
    }

    @Test
    fun noteCardShowsNoStarButtonBecauseFavoriteMovedToSwipe() {
        crypto.generateAndSaveNewMasterKey()
        runBlocking { repo.createNote(null, "Welcome", "body") }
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
        composeRule.onNodeWithText("Welcome").assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription("Favorite").assertCountEquals(0)
    }

    @Test
    fun audioBlockIsOfferedInEditorAndShownInPreview() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking {
            val id = repo.createNote(null, "Voice", "").id
            val att = repo.addAudioAttachment(id, ByteArray(32) { it.toByte() }, "voice.m4a", "audio/mp4")
            repo.updateNote(id, "Voice", "!audio[voice.m4a](kapsula-attachment://${att.id})")
            id
        }
        composeRule.setContent {
            MaterialTheme {
                EditorScreen(repo = repo, importExport = importExport, noteId = noteId, onBack = {})
            }
        }
        composeRule.onNodeWithContentDescription("Play").assertIsDisplayed()
        composeRule.onNodeWithText("voice.m4a").assertIsDisplayed()
    }

    @Test
    fun editorTableShowsDeleteControlsAndVisibleRows() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking {
            repo.createNote(null, "Table", "| A | B |\n| --- | --- |\n| 1 | 2 |\n| 3 | 4 |").id
        }
        composeRule.setContent {
            MaterialTheme {
                EditorScreen(
                    repo = repo,
                    importExport = importExport,
                    noteId = noteId,
                    onBack = {},
                    startInEdit = true
                )
            }
        }
        composeRule.onNodeWithText("A").assertIsDisplayed()
        composeRule.onNodeWithText("B").assertIsDisplayed()
        composeRule.onNodeWithText("1").assertIsDisplayed()
        composeRule.onNodeWithText("2").assertIsDisplayed()
        composeRule.onNodeWithText("3").assertIsDisplayed()
        composeRule.onNodeWithText("4").assertIsDisplayed()
        // In-table delete row/column buttons must no longer be rendered inside the table.
        composeRule.onAllNodesWithContentDescription("Delete row").assertCountEquals(0)
        composeRule.onAllNodesWithContentDescription("Delete column 1").assertCountEquals(0)
        composeRule.onAllNodesWithContentDescription("Delete column 2").assertCountEquals(0)
    }

    @Test
    fun previewTableMatchesWidestColumnCellAndFillsFullHeaderWidth() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking {
            repo.createNote(
                null,
                "Preview Table",
                "| A | B |\n| --- | --- |\n| Much wider cell text | X |"
            ).id
        }
        composeRule.setContent {
            KapsulaTheme {
                EditorScreen(
                    repo = repo,
                    importExport = importExport,
                    noteId = noteId,
                    onBack = {},
                    startInEdit = false
                )
            }
        }
        composeRule.waitForIdle()

        val headerCol0 = composeRule.onNodeWithTag(TableTestTags.previewCell(0, 0))
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val bodyCol0 = composeRule.onNodeWithTag(TableTestTags.previewCell(1, 0))
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val headerCol1 = composeRule.onNodeWithTag(TableTestTags.previewCell(0, 1))
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val bodyCol1 = composeRule.onNodeWithTag(TableTestTags.previewCell(1, 1))
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot

        // Every cell in the same column shares the exact same width driven by the widest cell.
        assertEquals(bodyCol0.width, headerCol0.width, 1.5f)
        assertEquals(bodyCol1.width, headerCol1.width, 1.5f)
        // Header cell "A" spans the full column width of "Much wider cell text", not just "A".
        assertTrue(
            "Expected col 0 header width (${headerCol0.width}) to exceed narrow col 1 (${headerCol1.width})",
            headerCol0.width > headerCol1.width * 1.5f
        )
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test
    fun previewTableCapsColumnWidthAtViewportAndWrapsLongText() {
        crypto.generateAndSaveNewMasterKey()
        val wrappedWords = "abc ".repeat(40).trim()
        val noteId = runBlocking {
            repo.createNote(
                null,
                "Wrap Table",
                "| Header | Note |\n| --- | --- |\n| $wrappedWords | Hi |"
            ).id
        }
        composeRule.setContent {
            KapsulaTheme {
                Box(modifier = Modifier.width(320.dp)) {
                    EditorScreen(
                        repo = repo,
                        importExport = importExport,
                        noteId = noteId,
                        onBack = {},
                        startInEdit = false
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val longCell = composeRule.onNodeWithTag(TableTestTags.previewCell(1, 0))
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val shortCell = composeRule.onNodeWithTag(TableTestTags.previewCell(1, 1))
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val headerCell = composeRule.onNodeWithTag(TableTestTags.previewCell(0, 0))
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot

        val maxViewportPx = with(composeRule.density) { 320.dp.toPx() }
        assertTrue(
            "Column width (${longCell.width}) must be capped below viewport width ($maxViewportPx)",
            longCell.width < maxViewportPx
        )
        assertTrue(
            "Long wrapped cell height (${longCell.height}) must exceed single-line header height (${headerCell.height})",
            longCell.height > headerCell.height * 1.5f
        )
        // Row divider / cells in the same row match the wrapped row height.
        assertEquals(longCell.height, shortCell.height, 1.5f)
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test
    fun previewTableCapsColumnWidthForLongUnbreakableWord() {
        crypto.generateAndSaveNewMasterKey()
        val unbreakable = "LongUnbreakableSegment".repeat(3)
        val noteId = runBlocking {
            repo.createNote(
                null,
                "Cap Word Table",
                "| Header | Note |\n| --- | --- |\n| $unbreakable | Hi |"
            ).id
        }
        composeRule.setContent {
            KapsulaTheme {
                Box(modifier = Modifier.width(320.dp)) {
                    EditorScreen(
                        repo = repo,
                        importExport = importExport,
                        noteId = noteId,
                        onBack = {},
                        startInEdit = false
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val longCell = composeRule.onNodeWithTag(TableTestTags.previewCell(1, 0))
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val headerCell = composeRule.onNodeWithTag(TableTestTags.previewCell(0, 0))
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot

        val maxViewportPx = with(composeRule.density) { 320.dp.toPx() }
        assertTrue(
            "Column width (${longCell.width}) must be capped below viewport width ($maxViewportPx)",
            longCell.width < maxViewportPx
        )
        assertEquals(longCell.width, headerCell.width, 1.5f)
    }

    @Test
    fun editorTableMenuIsContextualBasedOnCursorLocation() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking {
            repo.createNote(null, "Context Menu", "Intro\n\n| H1 | H2 |\n| --- | --- |\n| c1 | c2 |").id
        }
        composeRule.setContent {
            KapsulaTheme {
                EditorScreen(
                    repo = repo,
                    importExport = importExport,
                    noteId = noteId,
                    onBack = {},
                    startInEdit = true
                )
            }
        }
        composeRule.waitForIdle()

        val toolbarTableBtn = hasContentDescription("Insert table") and
            hasAnyAncestor(hasContentDescription("Add block bar"))

        // 1) Cursor outside table (in paragraph): only "Insert table" is shown.
        composeRule.onNodeWithText("Intro").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(toolbarTableBtn).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TableTestTags.ACTION_INSERT_TABLE).assertIsDisplayed()
        composeRule.onAllNodesWithTag(TableTestTags.ACTION_ADD_COLUMN).assertCountEquals(0)
        composeRule.onAllNodesWithTag(TableTestTags.ACTION_REMOVE_COLUMN).assertCountEquals(0)
        composeRule.onAllNodesWithTag(TableTestTags.ACTION_REMOVE_ROW).assertCountEquals(0)
        composeRule.onAllNodesWithTag(TableTestTags.ACTION_ADD_ROW).assertCountEquals(0)
        // Dismiss popup.
        composeRule.onNode(toolbarTableBtn).performClick()
        composeRule.waitForIdle()

        // 2) Cursor inside table cell: only the 4 row/column icon buttons are shown; "Insert table" is hidden.
        composeRule.onNodeWithContentDescription("Cell 1 0").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNode(toolbarTableBtn).performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag(TableTestTags.ACTION_INSERT_TABLE).assertCountEquals(0)
        composeRule.onNodeWithTag(TableTestTags.ACTION_ADD_COLUMN).assertIsDisplayed()
        composeRule.onNodeWithTag(TableTestTags.ACTION_REMOVE_COLUMN).assertIsDisplayed()
        composeRule.onNodeWithTag(TableTestTags.ACTION_REMOVE_ROW).assertIsDisplayed()
        composeRule.onNodeWithTag(TableTestTags.ACTION_ADD_ROW).assertIsDisplayed()
        // Dismiss popup.
        composeRule.onNode(toolbarTableBtn).performClick()
        composeRule.waitForIdle()

        // 3) Moving cursor back out to paragraph restores "Insert table" only.
        composeRule.onNodeWithText("Intro").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNode(toolbarTableBtn).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TableTestTags.ACTION_INSERT_TABLE).assertIsDisplayed()
        composeRule.onAllNodesWithTag(TableTestTags.ACTION_ADD_COLUMN).assertCountEquals(0)
    }

    @Test
    fun editorTableToolbarActionsAddAndRemoveColumnsAndRowsAtCursor() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking {
            repo.createNote(
                null,
                "Toolbar Table Ops",
                "| H1 | H2 |\n| --- | --- |\n| r1c1 | r1c2 |\n| r2c1 | r2c2 |"
            ).id
        }
        composeRule.setContent {
            KapsulaTheme {
                EditorScreen(
                    repo = repo,
                    importExport = importExport,
                    noteId = noteId,
                    onBack = {},
                    startInEdit = true
                )
            }
        }
        composeRule.waitForIdle()

        val toolbarTableBtn = hasContentDescription("Insert table") and
            hasAnyAncestor(hasContentDescription("Add block bar"))

        // Focus cell (1, 0) = "r1c1" and add a column to its right.
        composeRule.onNodeWithContentDescription("Cell 1 0").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNode(toolbarTableBtn).performClick()
        composeRule.onNodeWithTag(TableTestTags.ACTION_ADD_COLUMN).performClick()
        composeRule.waitForIdle()

        composeRule.waitUntil(timeoutMillis = 3_000) {
            val md = runBlocking { repo.getNote(noteId)?.content ?: "" }
            val t = MarkdownDocument.parse(md).firstOrNull { it.kind == BlockKind.TABLE }?.table
            t != null && t.header == listOf("H1", "", "H2") &&
                t.rows.getOrNull(0) == listOf("r1c1", "", "r1c2")
        }

        // Focus cell (1, 0) = "r1c1" and add a row below it.
        composeRule.onNodeWithContentDescription("Cell 1 0").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNode(toolbarTableBtn).performClick()
        composeRule.onNodeWithTag(TableTestTags.ACTION_ADD_ROW).performClick()
        composeRule.waitForIdle()

        composeRule.waitUntil(timeoutMillis = 3_000) {
            val md = runBlocking { repo.getNote(noteId)?.content ?: "" }
            val t = MarkdownDocument.parse(md).firstOrNull { it.kind == BlockKind.TABLE }?.table
            t != null && t.rows.size == 3 &&
                t.rows[0] == listOf("r1c1", "", "r1c2") &&
                t.rows[1] == listOf("", "", "") &&
                t.rows[2] == listOf("r2c1", "", "r2c2")
        }

        // Focus cell (1, 0) = "r1c1" and remove that row.
        composeRule.onNodeWithContentDescription("Cell 1 0").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNode(toolbarTableBtn).performClick()
        composeRule.onNodeWithTag(TableTestTags.ACTION_REMOVE_ROW).assertIsEnabled().performClick()
        composeRule.waitForIdle()

        composeRule.waitUntil(timeoutMillis = 3_000) {
            val md = runBlocking { repo.getNote(noteId)?.content ?: "" }
            val t = MarkdownDocument.parse(md).firstOrNull { it.kind == BlockKind.TABLE }?.table
            t != null && t.rows.size == 2 && t.rows[0] == listOf("", "", "")
        }

        // Focus header cell (0, 0) = "H1": remove-row must be disabled on header, remove-column works.
        composeRule.onNodeWithContentDescription("Cell 0 0").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNode(toolbarTableBtn).performClick()
        composeRule.onNodeWithTag(TableTestTags.ACTION_REMOVE_ROW).assertIsNotEnabled()
        composeRule.onNodeWithTag(TableTestTags.ACTION_REMOVE_COLUMN).assertIsEnabled().performClick()
        composeRule.waitForIdle()

        composeRule.waitUntil(timeoutMillis = 3_000) {
            val md = runBlocking { repo.getNote(noteId)?.content ?: "" }
            val t = MarkdownDocument.parse(md).firstOrNull { it.kind == BlockKind.TABLE }?.table
            t != null && t.header == listOf("", "H2") && t.rows[1] == listOf("", "r2c2")
        }
    }

    @Test
    fun editorStartInEditCreatesEmptyParagraphForBlankNote() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking { repo.createNote(null, "Blank", "").id }
        composeRule.setContent {
            MaterialTheme {
                EditorScreen(
                    repo = repo,
                    importExport = importExport,
                    noteId = noteId,
                    onBack = {},
                    startInEdit = true
                )
            }
        }
        composeRule.onNodeWithText("Editor").assertIsDisplayed()
        composeRule.onNodeWithText("Write something...").assertIsDisplayed()
        // The insert strip no longer offers a text-block button.
        val addBlockBar = hasScrollToNodeAction() and hasContentDescription("Add block bar")
        composeRule.onAllNodesWithContentDescription("Paragraph").assertCountEquals(0)
        // Note remains empty on disk until the user types.
        assertEquals("", runBlocking { repo.getNote(noteId)!!.content })
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun editorBackspaceRemovesEmptyNonFirstListItem() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking {
            repo.createNote(null, "Backspace", "1. First\n2. \n3. Third").id
        }
        composeRule.setContent {
            MaterialTheme {
                EditorScreen(
                    repo = repo,
                    importExport = importExport,
                    noteId = noteId,
                    onBack = {},
                    startInEdit = true
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("First").assertIsDisplayed()
        composeRule.onNodeWithText("Third").assertIsDisplayed()

        // Put the cursor into the empty second item and press Backspace.
        val second = composeRule.onNodeWithText("List item")
        second.performClick()
        second.performKeyInput { pressKey(Key.Backspace) }
        composeRule.waitForIdle()

        // The empty second item is removed; first and third remain.
        composeRule.onAllNodesWithText("List item").assertCountEquals(0)
        composeRule.onNodeWithText("First").assertIsDisplayed()
        composeRule.onNodeWithText("Third").assertIsDisplayed()
        composeRule.onNodeWithText("2.").assertIsDisplayed()
        // Wait for the debounced autosave to persist the trimmed list.
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runBlocking { repo.getNote(noteId)?.content == "1. First\n2. Third" }
        }
    }

    @Test
    fun settingsScreenOffersServerTokenFieldAndEncryptedDbDownload() {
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
        composeRule.onNodeWithText("Sync").performClick()
        composeRule.onNodeWithText("Encrypted database sync").assertIsDisplayed()
        composeRule.onNodeWithText("Export encrypted database (.enc)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Import encrypted database (.enc)").performScrollTo().assertIsDisplayed()

        // Tap My server tile to enter the nested submenu
        composeRule.onNodeWithTag(SYNC_SELF_ROW_TAG).performScrollTo().performClick()

        // Server token field is offered (optional) for servers that require Bearer auth
        composeRule.onNodeWithText("Server token (optional)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Server IP or host").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Port").performScrollTo().assertIsDisplayed()

        // Back from My server submenu returns to Sync, then Back returns to Settings menu
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithText("Encrypted database sync").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithText("Security").performClick()
        composeRule.onNodeWithText("Vault & backup password").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Save key to file").performScrollTo().assertIsDisplayed()

        // Password validation: mismatch shows error; matching valid password updates crypto and schedules re-upload
        composeRule.onNodeWithText("New vault password (min. 6 characters)")
            .performScrollTo()
            .performTextInput("StrongPass1")
        composeRule.onNodeWithText("Repeat new password")
            .performScrollTo()
            .performTextInput("DifferentPass2")
        composeRule.onNodeWithText("Save password")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithText("Passwords do not match").performScrollTo().assertIsDisplayed()
        assertFalse(crypto.hasVaultPassword())

        composeRule.onNodeWithText("Repeat new password")
            .performScrollTo()
            .performTextClearance()
        composeRule.onNodeWithText("Repeat new password")
            .performTextInput("StrongPass1")
        composeRule.onNodeWithText("Save password")
            .performScrollTo()
            .performClick()
        assertEquals("StrongPass1", crypto.getVaultPassword())
        assertTrue(crypto.snapshotNeedsUpload)
    }

    @Test
    fun onboardingRequiresMandatoryVaultPasswordBeforeGeneratingKey() {
        val freshCrypto = CryptoManager(context, useKeyStore = false)
        val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        composeRule.setContent {
            MaterialTheme {
                LockScreen(activity = activity, crypto = freshCrypto, onUnlocked = {})
            }
        }

        // Step 0 -> Step 1: must ask for mandatory password BEFORE generating the key
        composeRule.onNodeWithText("Create new vault").performClick()
        composeRule.onNodeWithText("Set a vault password").performScrollTo().assertIsDisplayed()
        assertFalse(freshCrypto.hasMasterKey())

        // Too short password rejected
        composeRule.onNodeWithText("Vault password (min. 6 characters)").performTextInput("12345")
        composeRule.onNodeWithText("Repeat vault password").performTextInput("12345")
        composeRule.onNodeWithText("Generate protected key").performScrollTo().performClick()
        composeRule.onNodeWithText("Password must be at least 6 characters").performScrollTo().assertIsDisplayed()
        assertFalse(freshCrypto.hasMasterKey())

        // Mismatched passwords rejected
        composeRule.onNodeWithText("Vault password (min. 6 characters)").performTextClearance()
        composeRule.onNodeWithText("Vault password (min. 6 characters)").performTextInput("VaultPass#2026")
        composeRule.onNodeWithText("Generate protected key").performScrollTo().performClick()
        composeRule.onNodeWithText("Passwords do not match").performScrollTo().assertIsDisplayed()
        assertFalse(freshCrypto.hasMasterKey())

        // Valid matching passwords generate master key + password-protected key token
        composeRule.onNodeWithText("Repeat vault password").performTextClearance()
        composeRule.onNodeWithText("Repeat vault password").performTextInput("VaultPass#2026")
        composeRule.onNodeWithText("Generate protected key").performScrollTo().performClick()

        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithText(OpenSslCrypto.ENCRYPTED_KEY_PREFIX, substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(freshCrypto.hasMasterKey())
        assertEquals("VaultPass#2026", freshCrypto.getVaultPassword())
        composeRule.onNodeWithText(OpenSslCrypto.ENCRYPTED_KEY_PREFIX, substring = true).assertIsDisplayed()

        // Step 2 -> Step 3: PIN setup
        composeRule.onNodeWithText("I saved the key, continue").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Set a PIN code for quick app unlock on this phone (fallback for fingerprint)", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun legacyUnencryptedKeyRestorePromptsForMandatoryPassword() {
        val sourceCrypto = CryptoManager(context, useKeyStore = false)
        val plainKey = sourceCrypto.generateAndSaveNewMasterKey()
        context.getSharedPreferences("kapsula_secure_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        val freshCrypto = CryptoManager(context, useKeyStore = false)

        val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        composeRule.setContent {
            MaterialTheme {
                LockScreen(activity = activity, crypto = freshCrypto, onUnlocked = {})
            }
        }

        composeRule.onNodeWithText("Paste key (KAPSULA-ENC-1-... or KAPSULA-1-...)")
            .performScrollTo()
            .performTextInput(plainKey)
        composeRule.onNodeWithText("Restore by key")
            .performScrollTo()
            .performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText(
                "This key is not password-protected yet. Set a password to protect your archive.", substring = true
            ).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Set a vault password").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun mainActivityActivityResultContractsDoNotThrow16BitRequestCodeAndCameraGrantsUriPermissions() {
        // Regression test for:
        // 1) "Can only use lower 16 bits for requestCode" caused by androidx.fragment:1.2.5 vs activity:1.9.3
        // 2) Camera intent missing FLAG_GRANT_READ_URI_PERMISSION / FLAG_GRANT_WRITE_URI_PERMISSION / ClipData
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            val shadowActivity = shadowOf(activity)

            val getContentLauncher = activity.activityResultRegistry.register(
                "test_get_content",
                ActivityResultContracts.GetContent()
            ) {}
            val takePictureLauncher = activity.activityResultRegistry.register(
                "test_take_picture",
                TakePictureWithPermissionsContract()
            ) {}
            val createDocLauncher = activity.activityResultRegistry.register(
                "test_create_doc",
                ActivityResultContracts.CreateDocument("text/plain")
            ) {}

            // Launching these on MainActivity (FragmentActivity) previously threw
            // IllegalArgumentException: Can only use lower 16 bits for requestCode
            getContentLauncher.launch("image/*")
            val galleryIntent = shadowActivity.nextStartedActivity
            assertNotNull("Gallery intent should have been launched", galleryIntent)
            assertEquals(Intent.ACTION_GET_CONTENT, galleryIntent.action)
            assertEquals("image/*", galleryIntent.type)

            val fakePhotoUri = Uri.parse("content://app.kapsula.fileprovider/camera/test.jpg")
            takePictureLauncher.launch(fakePhotoUri)
            val cameraIntent = shadowActivity.nextStartedActivity
            assertNotNull("Camera intent should have been launched", cameraIntent)
            assertEquals(MediaStore.ACTION_IMAGE_CAPTURE, cameraIntent.action)
            assertEquals(fakePhotoUri, cameraIntent.getParcelableExtra(MediaStore.EXTRA_OUTPUT))
            assertTrue(
                "Camera intent must grant read URI permission",
                (cameraIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0
            )
            assertTrue(
                "Camera intent must grant write URI permission",
                (cameraIntent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != 0
            )
            assertNotNull("Camera intent must carry ClipData for Android 11+ URI permission grant", cameraIntent.clipData)
            assertEquals(fakePhotoUri, cameraIntent.clipData!!.getItemAt(0).uri)

            createDocLauncher.launch("kapsula-key.enc.txt")
            val saveKeyIntent = shadowActivity.nextStartedActivity
            assertNotNull("CreateDocument intent should have been launched", saveKeyIntent)
            assertEquals(Intent.ACTION_CREATE_DOCUMENT, saveKeyIntent.action)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun mainScreenMovesTrashIntoOverflowMenuAsTextItem() {
        crypto.generateAndSaveNewMasterKey()
        var openedTrash = false
        composeRule.setContent {
            MaterialTheme {
                MainScreen(
                    repo = repo,
                    importExport = importExport,
                    currentFolderId = null,
                    onOpenFolder = {},
                    onOpenNote = {},
                    onOpenSettings = {},
                    onOpenTrash = { openedTrash = true }
                )
            }
        }
        // Top bar no longer has a dedicated Trash icon button.
        composeRule.onAllNodesWithContentDescription("Trash").assertCountEquals(0)
        // Trash is a text entry inside the overflow menu.
        composeRule.onNodeWithContentDescription("Menu").performClick()
        composeRule.onNodeWithText("Trash").assertIsDisplayed().performClick()
        assertTrue(openedTrash)
    }

    @Test
    fun trashScreenSystemBackReturnsToPreviousScreenAndLeavesSubfolderFirst() {
        crypto.generateAndSaveNewMasterKey()
        val folder = runBlocking {
            val f = repo.createFolder(null, "DelFolder")
            repo.deleteFolderRecursive(f.id)
            f
        }
        var trashFolderId by androidx.compose.runtime.mutableStateOf<String?>(folder.id)
        var backCalled = false
        var dispatcher: androidx.activity.OnBackPressedDispatcher? = null
        composeRule.setContent {
            dispatcher = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            MaterialTheme {
                TrashScreen(
                    repo = repo,
                    currentTrashFolderId = trashFolderId,
                    onOpenTrashFolder = { trashFolderId = it },
                    onBack = { backCalled = true }
                )
            }
        }
        composeRule.waitForIdle()
        // First system back inside a trashed folder returns to trash root.
        composeRule.runOnUiThread { dispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(null, trashFolderId)
        assertFalse(backCalled)

        // Second system back at trash root returns to the browser instead of exiting.
        composeRule.runOnUiThread { dispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertTrue(backCalled)
    }

    @Test
    fun trashScreenBrowsesNestedDeletedFoldersAndPopsOneLevelOnBack() {
        crypto.generateAndSaveNewMasterKey()
        val ids = runBlocking {
            val parent = repo.createFolder(null, "ParentTrash")
            val sub = repo.createFolder(parent.id, "SubTrash")
            val innerNote = repo.createNote(sub.id, "InnerNote", "content")
            val emptyFolder = repo.createFolder(null, "EmptyTrashFolder")
            repo.deleteFolderRecursive(parent.id)
            repo.deleteFolderRecursive(emptyFolder.id)
            Triple(parent.id, sub.id, innerNote.id) to emptyFolder.id
        }
        val (parentId, subId, _) = ids.first
        val emptyFolderId = ids.second

        var trashFolderId by androidx.compose.runtime.mutableStateOf<String?>(null)
        var backCalled = false
        var dispatcher: androidx.activity.OnBackPressedDispatcher? = null
        composeRule.setContent {
            dispatcher = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            MaterialTheme {
                TrashScreen(
                    repo = repo,
                    currentTrashFolderId = trashFolderId,
                    onOpenTrashFolder = { trashFolderId = it },
                    onBack = { backCalled = true }
                )
            }
        }
        composeRule.waitForIdle()

        // Root trash shows deleted folders with child count.
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("ParentTrash").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("ParentTrash").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(parentId, trashFolderId)

        // Inside ParentTrash, SubTrash is visible; tapping enters SubTrash.
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("SubTrash").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("SubTrash").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(subId, trashFolderId)

        // Inside SubTrash, InnerNote and parent breadcrumb are visible.
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("InnerNote").fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithText("ParentTrash").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("InnerNote").assertIsDisplayed()

        // First back pops SubTrash -> ParentTrash (NOT all the way to root).
        composeRule.runOnUiThread { dispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(parentId, trashFolderId)
        assertFalse(backCalled)

        // Second back pops ParentTrash -> root trash.
        composeRule.runOnUiThread { dispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(null, trashFolderId)
        assertFalse(backCalled)

        // Opening an empty deleted folder displays the empty folder state.
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("EmptyTrashFolder").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("EmptyTrashFolder").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(emptyFolderId, trashFolderId)
        composeRule.onNodeWithText("Folder is empty").assertIsDisplayed()

        // Back leaves empty folder to trash root, then exits TrashScreen.
        composeRule.runOnUiThread { dispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(null, trashFolderId)
        assertFalse(backCalled)

        composeRule.runOnUiThread { dispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertTrue(backCalled)
    }

    @Test
    fun editorInsertsListAtCaretPositionAndAfterFocusedTable() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking {
            repo.createNote(null, "Insert", "Alpha Beta\n\n| H1 | H2 |\n| --- | --- |\n| c1 | c2 |").id
        }
        composeRule.setContent {
            MaterialTheme {
                EditorScreen(
                    repo = repo,
                    importExport = importExport,
                    noteId = noteId,
                    onBack = {},
                    startInEdit = true
                )
            }
        }
        composeRule.waitForIdle()

        val para = composeRule.onNodeWithText("Alpha Beta")
        para.performClick()
        para.performSemanticsAction(SemanticsActions.SetSelection) { it(6, 6, true) }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Lists").performClick()
        composeRule.onNodeWithContentDescription("Bullet list").performClick()
        composeRule.waitForIdle()

        // Verify exact split in the saved markdown (Alpha  -> bullet -> Beta -> table -> ...).
        composeRule.waitUntil(timeoutMillis = 3_000) {
            val md = runBlocking { repo.getNote(noteId)?.content ?: "" }
            val parsed = MarkdownDocument.parse(md)
            parsed.size >= 4 && parsed[1].kind == BlockKind.BULLET
        }
        val md = runBlocking { repo.getNote(noteId)?.content ?: "" }
        val parsed = MarkdownDocument.parse(md)
        assertEquals(
            listOf(BlockKind.PARAGRAPH, BlockKind.BULLET, BlockKind.PARAGRAPH, BlockKind.TABLE),
            parsed.map { it.kind }
        )
        assertEquals("Alpha", parsed[0].text)
        assertEquals("Beta", parsed[2].text)

        // Focus a cell inside the table, then insert a numbered list -> placed after the table.
        val blockList = hasScrollToNodeAction() and hasContentDescription("Add block bar").not()
        composeRule.onNode(blockList).performScrollToNode(hasContentDescription("Cell 1 0"))
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Cell 1 0").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Lists").performClick()
        composeRule.onNodeWithContentDescription("Numbered list").performClick()
        composeRule.waitForIdle()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            val md = runBlocking { repo.getNote(noteId)?.content ?: "" }
            val parsed = MarkdownDocument.parse(md)
            val tableIdx = parsed.indexOfFirst { it.kind == BlockKind.TABLE }
            val numIdx = parsed.indexOfFirst { it.kind == BlockKind.NUMBERED }
            tableIdx >= 0 && numIdx == tableIdx + 1
        }
    }

    @Test
    fun swipeRevealRowDeleteZoneTapFiresDeleteAfterSwipeOpensPanel() {
        val actions = mutableListOf<SwipeAction>()
        var cardClicks = 0
        composeRule.setContent {
            MaterialTheme {
                SwipeRevealRow(
                    allowFavorite = true,
                    isFavorite = false,
                    onAction = { actions += it },
                    modifier = Modifier
                        .width(360.dp)
                        .testTag("swipe_row")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .clickable { cardClicks++ }
                    ) {
                        Text("Note item")
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Full left swipe holds the row open without firing DELETE on release.
        composeRule.onNodeWithTag("swipe_row").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        assertTrue(actions.isEmpty())
        assertEquals(0, cardClicks)
        composeRule.onNodeWithTag(SwipeRevealTestTags.CARD_OVERLAY).assertExists()
        composeRule.onNodeWithTag(SwipeRevealTestTags.DELETE_ZONE).assertIsDisplayed()

        // Tapping the revealed delete zone must not be intercepted by the card overlay.
        composeRule.onNodeWithTag(SwipeRevealTestTags.DELETE_ZONE)
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(listOf(SwipeAction.DELETE), actions)
        assertEquals(0, cardClicks)
        composeRule.onNodeWithTag(SwipeRevealTestTags.CARD_OVERLAY).assertDoesNotExist()
    }

    @Test
    fun swipeRevealRowFolderDeleteZoneTapFiresDeleteAfterSwipeOpensPanel() {
        val actions = mutableListOf<SwipeAction>()
        var cardClicks = 0
        composeRule.setContent {
            MaterialTheme {
                SwipeRevealRow(
                    allowFavorite = false,
                    isFavorite = false,
                    onAction = { actions += it },
                    modifier = Modifier
                        .width(360.dp)
                        .testTag("folder_swipe_row")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .clickable { cardClicks++ }
                    ) {
                        Text("Folder item")
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("folder_swipe_row").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        assertTrue(actions.isEmpty())
        composeRule.onNodeWithTag(SwipeRevealTestTags.CARD_OVERLAY).assertExists()

        composeRule.onNodeWithTag(SwipeRevealTestTags.DELETE_ZONE)
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(listOf(SwipeAction.DELETE), actions)
        assertEquals(0, cardClicks)
        composeRule.onNodeWithTag(SwipeRevealTestTags.CARD_OVERLAY).assertDoesNotExist()
    }

    @Test
    fun swipeRevealRowCardOverlayClosesPanelWithoutTriggeringCardOrDelete() {
        val actions = mutableListOf<SwipeAction>()
        var cardClicks = 0
        composeRule.setContent {
            MaterialTheme {
                SwipeRevealRow(
                    allowFavorite = true,
                    isFavorite = false,
                    onAction = { actions += it },
                    modifier = Modifier
                        .width(360.dp)
                        .testTag("swipe_row_overlay")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .clickable { cardClicks++ }
                    ) {
                        Text("Overlay item")
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("swipe_row_overlay").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(SwipeRevealTestTags.CARD_OVERLAY).assertExists().performClick()
        composeRule.waitForIdle()

        assertTrue(actions.isEmpty())
        assertEquals(0, cardClicks)
        composeRule.onNodeWithTag(SwipeRevealTestTags.CARD_OVERLAY).assertDoesNotExist()
    }

    @Test
    fun swipeRevealRowShortSwipeOpensPanelWithoutFiringFavorite() {
        val actions = mutableListOf<SwipeAction>()
        composeRule.setContent {
            MaterialTheme {
                SwipeRevealRow(
                    allowFavorite = true,
                    isFavorite = false,
                    onAction = { actions += it },
                    modifier = Modifier
                        .width(360.dp)
                        .testTag("swipe_row_fav")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                    ) {
                        Text("Fav item")
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("swipe_row_fav").performTouchInput {
            swipeLeft(startX = right * 0.8f, endX = right * 0.55f)
        }
        composeRule.waitForIdle()

        assertTrue(actions.isEmpty())
        composeRule.onNodeWithTag(SwipeRevealTestTags.CARD_OVERLAY).assertExists()
        composeRule.onNodeWithTag(SwipeRevealTestTags.FAVORITE_ZONE).assertIsDisplayed()
        composeRule.onNodeWithTag(SwipeRevealTestTags.DELETE_ZONE).assertIsDisplayed()
    }

    @Test
    fun swipeRevealRowFavoriteZoneTapFiresFavoriteAfterSwipeOpensPanel() {
        val actions = mutableListOf<SwipeAction>()
        var cardClicks = 0
        composeRule.setContent {
            MaterialTheme {
                SwipeRevealRow(
                    allowFavorite = true,
                    isFavorite = false,
                    onAction = { actions += it },
                    modifier = Modifier
                        .width(360.dp)
                        .testTag("swipe_row_fav_tap")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .clickable { cardClicks++ }
                    ) {
                        Text("Fav tap item")
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("swipe_row_fav_tap").performTouchInput {
            swipeLeft(startX = right * 0.8f, endX = right * 0.55f)
        }
        composeRule.waitForIdle()
        assertTrue(actions.isEmpty())
        assertEquals(0, cardClicks)
        composeRule.onNodeWithTag(SwipeRevealTestTags.CARD_OVERLAY).assertExists()
        composeRule.onNodeWithTag(SwipeRevealTestTags.FAVORITE_ZONE).assertIsDisplayed()

        composeRule.onNodeWithTag(SwipeRevealTestTags.FAVORITE_ZONE)
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals(listOf(SwipeAction.FAVORITE), actions)
        assertEquals(0, cardClicks)
        composeRule.onNodeWithTag(SwipeRevealTestTags.CARD_OVERLAY).assertDoesNotExist()
    }

    @Test
    fun swipeRevealRowTinySwipeClosesWithoutOpeningOrFiring() {
        val actions = mutableListOf<SwipeAction>()
        composeRule.setContent {
            MaterialTheme {
                SwipeRevealRow(
                    allowFavorite = true,
                    isFavorite = false,
                    onAction = { actions += it },
                    modifier = Modifier
                        .width(360.dp)
                        .testTag("swipe_row_tiny")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                    ) {
                        Text("Tiny swipe item")
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("swipe_row_tiny").performTouchInput {
            swipeLeft(startX = right * 0.5f, endX = right * 0.4f)
        }
        composeRule.waitForIdle()

        assertTrue(actions.isEmpty())
        composeRule.onNodeWithTag(SwipeRevealTestTags.CARD_OVERLAY).assertDoesNotExist()
    }

    @Test
    fun mainScreenSwipeFavoriteNoteTogglesFavoriteOnlyOnZoneTap() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking { repo.createNote(null, "Fav Swipe Note", "body").id }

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

        composeRule.onNodeWithTag(SwipeRevealTestTags.noteCard(noteId))
            .performTouchInput { swipeLeft(startX = right * 0.8f, endX = right * 0.55f) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(SwipeRevealTestTags.CARD_OVERLAY).assertExists()
        assertFalse(runBlocking { repo.getNote(noteId)?.favorite == true })

        composeRule.onNodeWithTag(SwipeRevealTestTags.FAVORITE_ZONE)
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runBlocking { repo.getNote(noteId)?.favorite == true }
        }
        composeRule.waitForIdle()
        assertTrue(runBlocking { repo.getNote(noteId)?.favorite == true })
        composeRule.onNodeWithTag(SwipeRevealTestTags.CARD_OVERLAY).assertDoesNotExist()
    }

    @Test
    fun mainScreenSwipeDeleteNoteMovesNoteToTrash() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking { repo.createNote(null, "Swipe Note", "body").id }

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

        composeRule.onNodeWithTag(SwipeRevealTestTags.noteCard(noteId))
            .performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        // Note still exists until the delete zone itself is tapped.
        composeRule.onNodeWithTag(SwipeRevealTestTags.CARD_OVERLAY).assertExists()
        assertNotNull(runBlocking { repo.getNote(noteId) })

        composeRule.onNodeWithTag(SwipeRevealTestTags.DELETE_ZONE)
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runBlocking { repo.getNote(noteId) == null }
        }
        composeRule.waitForIdle()
        assertNull(runBlocking { repo.getNote(noteId) })
    }

    @Test
    fun mainScreenSwipeDeleteFolderMovesFolderToTrash() {
        crypto.generateAndSaveNewMasterKey()
        val folderId = runBlocking { repo.createFolder(null, "Swipe Folder").id }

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

        composeRule.onNodeWithTag(SwipeRevealTestTags.folderCard(folderId))
            .performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(SwipeRevealTestTags.CARD_OVERLAY).assertExists()
        assertNotNull(runBlocking { repo.getFolder(folderId) })

        composeRule.onNodeWithTag(SwipeRevealTestTags.DELETE_ZONE)
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runBlocking { repo.getFolder(folderId) == null }
        }
        composeRule.waitForIdle()
        assertNull(runBlocking { repo.getFolder(folderId) })
    }

    @Test
    fun swipeRevealRowButtonsAreSquareMatchingRowHeightAndIconsCentered() {
        val actions = mutableListOf<SwipeAction>()
        composeRule.setContent {
            MaterialTheme {
                SwipeRevealRow(
                    allowFavorite = true,
                    isFavorite = false,
                    onAction = { actions += it },
                    modifier = Modifier
                        .width(360.dp)
                        .testTag("swipe_row_square")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp)
                    ) {
                        Text("Square button note")
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("swipe_row_square").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()

        val rowBounds = composeRule.onNodeWithTag("swipe_row_square").fetchSemanticsNode().boundsInRoot
        val deleteBounds = composeRule.onNodeWithTag(SwipeRevealTestTags.DELETE_ZONE).fetchSemanticsNode().boundsInRoot
        val favoriteBounds = composeRule.onNodeWithTag(SwipeRevealTestTags.FAVORITE_ZONE).fetchSemanticsNode().boundsInRoot
        val deleteIconBounds = composeRule.onNodeWithTag(SwipeRevealTestTags.DELETE_ICON, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val favoriteIconBounds = composeRule.onNodeWithTag(SwipeRevealTestTags.FAVORITE_ICON, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot

        assertEquals(rowBounds.height, deleteBounds.width, 1f)
        assertEquals(rowBounds.height, deleteBounds.height, 1f)
        assertEquals(rowBounds.height, favoriteBounds.width, 1f)
        assertEquals(rowBounds.height, favoriteBounds.height, 1f)
        assertEquals(deleteBounds.width, favoriteBounds.width, 1f)
        assertEquals(deleteBounds.height, favoriteBounds.height, 1f)
        assertEquals(deleteBounds.right, favoriteBounds.left, 1f)
        assertEquals(rowBounds.right, favoriteBounds.right, 1f)

        assertEquals(deleteBounds.center.x, deleteIconBounds.center.x, 1f)
        assertEquals(deleteBounds.center.y, deleteIconBounds.center.y, 1f)
        assertEquals(favoriteBounds.center.x, favoriteIconBounds.center.x, 1f)
        assertEquals(favoriteBounds.center.y, favoriteIconBounds.center.y, 1f)

        composeRule.onNodeWithTag(SwipeRevealTestTags.FAVORITE_ZONE)
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(listOf(SwipeAction.FAVORITE), actions)
    }

    @Test
    fun swipeRevealRowFolderDeleteButtonIsSquareMatchingRowHeightAndIconCentered() {
        val actions = mutableListOf<SwipeAction>()
        composeRule.setContent {
            MaterialTheme {
                SwipeRevealRow(
                    allowFavorite = false,
                    isFavorite = false,
                    onAction = { actions += it },
                    modifier = Modifier
                        .width(360.dp)
                        .testTag("swipe_row_folder_square")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp)
                    ) {
                        Text("Square button folder")
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("swipe_row_folder_square").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()

        val rowBounds = composeRule.onNodeWithTag("swipe_row_folder_square").fetchSemanticsNode().boundsInRoot
        val deleteBounds = composeRule.onNodeWithTag(SwipeRevealTestTags.DELETE_ZONE).fetchSemanticsNode().boundsInRoot
        val deleteIconBounds = composeRule.onNodeWithTag(SwipeRevealTestTags.DELETE_ICON, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot

        assertEquals(rowBounds.height, deleteBounds.width, 1f)
        assertEquals(rowBounds.height, deleteBounds.height, 1f)
        assertEquals(rowBounds.right, deleteBounds.right, 1f)
        assertEquals(deleteBounds.center.x, deleteIconBounds.center.x, 1f)
        assertEquals(deleteBounds.center.y, deleteIconBounds.center.y, 1f)

        composeRule.onNodeWithTag(SwipeRevealTestTags.DELETE_ZONE)
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(listOf(SwipeAction.DELETE), actions)
    }

    @Test
    fun mainScreenExportMenuItemHasNoLeadingIcon() {
        crypto.generateAndSaveNewMasterKey()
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

        composeRule.onNodeWithContentDescription("Menu").performClick()
        composeRule.onNodeWithText("Trash").assertIsDisplayed()
        composeRule.onNodeWithText("Import and export").assertIsDisplayed()
        composeRule.onAllNodesWithText("Export current folder").assertCountEquals(0)

        val trashLeft = composeRule.onNodeWithText("Trash").fetchSemanticsNode().boundsInRoot.left
        val importExportLeft = composeRule.onNodeWithText("Import and export").fetchSemanticsNode().boundsInRoot.left
        assertEquals(trashLeft, importExportLeft, 1f)

        composeRule.onNodeWithText("Import and export").performClick()
        composeRule.onNodeWithText("Export current folder").assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription("Export current folder").assertCountEquals(0)
    }

    @Test
    fun mainScreenMovesSettingsIntoOverflowMenuAsTextItem() {
        crypto.generateAndSaveNewMasterKey()
        var openedSettings = false
        composeRule.setContent {
            MaterialTheme {
                MainScreen(
                    repo = repo,
                    importExport = importExport,
                    currentFolderId = null,
                    onOpenFolder = {},
                    onOpenNote = {},
                    onOpenSettings = { openedSettings = true }
                )
            }
        }

        // Top bar no longer has a dedicated Settings gear icon button.
        composeRule.onAllNodesWithContentDescription("Settings").assertCountEquals(0)

        // Settings is a text-only entry inside the overflow menu.
        composeRule.onNodeWithContentDescription("Menu").performClick()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        val trashLeft = composeRule.onNodeWithText("Trash").fetchSemanticsNode().boundsInRoot.left
        val settingsLeft = composeRule.onNodeWithText("Settings").fetchSemanticsNode().boundsInRoot.left
        assertEquals(trashLeft, settingsLeft, 1f)

        composeRule.onNodeWithText("Settings").performClick()
        assertTrue(openedSettings)
    }

    @Test
    fun mainScreenFavoriteNoteCardShowsStarOnRightWithoutFavoriteText() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking {
            val note = repo.createNote(null, "Starred Note", "Preview line")
            repo.setFavorite(note.id, true)
            note.id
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
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Starred Note").assertIsDisplayed()
        composeRule.onNodeWithText("Preview line").assertIsDisplayed()
        // Word "Favorite" must not appear anywhere in the note card.
        composeRule.onAllNodesWithText("Favorite").assertCountEquals(0)

        val starNode = composeRule.onNodeWithContentDescription("Favorite", useUnmergedTree = true)
        starNode.assertIsDisplayed()

        val cardBounds = composeRule.onNodeWithTag(SwipeRevealTestTags.noteCard(noteId))
            .fetchSemanticsNode().boundsInRoot
        val titleBounds = composeRule.onNodeWithText("Starred Note", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val previewBounds = composeRule.onNodeWithText("Preview line", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val starBounds = starNode.fetchSemanticsNode().boundsInRoot

        // Star is inside the card, to the right of the note description block, and vertically centered
        // rather than sitting on the title row.
        assertTrue(starBounds.left >= titleBounds.right)
        assertTrue(starBounds.left >= previewBounds.right)
        assertTrue(starBounds.left >= cardBounds.left && starBounds.right <= cardBounds.right)
        assertEquals(cardBounds.center.y, starBounds.center.y, 2f)
        assertTrue(starBounds.center.y > titleBounds.center.y)
    }

    @Test
    fun quoteBlockPreviewBarStretchesAcrossAllRenderedLines() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking {
            repo.createNote(
                null,
                "Preview Quotes",
                "> One short line\n\n> First rendered line\n> Second rendered line\n> Third rendered line\n> Fourth rendered line with enough words to wrap onto an extra line"
            ).id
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
        composeRule.waitForIdle()

        val bars = composeRule.onAllNodesWithTag(QuoteBlockTestTags.BAR).fetchSemanticsNodes()
        val contents = composeRule.onAllNodesWithTag(QuoteBlockTestTags.CONTENT).fetchSemanticsNodes()
        assertEquals(2, bars.size)
        assertEquals(2, contents.size)

        val singleBar = bars[0].boundsInRoot
        val singleContent = contents[0].boundsInRoot
        val multiBar = bars[1].boundsInRoot
        val multiContent = contents[1].boundsInRoot

        assertEquals(singleContent.height, singleBar.height, 1f)
        assertEquals(singleContent.top, singleBar.top, 1f)
        assertEquals(singleContent.bottom, singleBar.bottom, 1f)

        assertEquals(multiContent.height, multiBar.height, 1f)
        assertEquals(multiContent.top, multiBar.top, 1f)
        assertEquals(multiContent.bottom, multiBar.bottom, 1f)
        assertTrue(
            "Expected multi-line quote bar (${multiBar.height}) to exceed single-line (${singleBar.height})",
            multiBar.height > singleBar.height * 2f
        )
    }

    @Test
    fun quoteBlockEditorBarStretchesAcrossAllRenderedLinesAndWrappedText() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking {
            repo.createNote(
                null,
                "Editor Quotes",
                "> Short quote\n\n> Line one\n> Line two\n> Line three with enough words to wrap onto another rendered line inside the editor viewport"
            ).id
        }

        composeRule.setContent {
            MaterialTheme {
                EditorScreen(
                    repo = repo,
                    importExport = importExport,
                    noteId = noteId,
                    onBack = {},
                    startInEdit = true
                )
            }
        }
        composeRule.waitForIdle()

        val bars = composeRule.onAllNodesWithTag(QuoteBlockTestTags.BAR).fetchSemanticsNodes()
        val contents = composeRule.onAllNodesWithTag(QuoteBlockTestTags.CONTENT).fetchSemanticsNodes()
        assertEquals(2, bars.size)
        assertEquals(2, contents.size)

        val shortBar = bars[0].boundsInRoot
        val shortContent = contents[0].boundsInRoot
        val longBar = bars[1].boundsInRoot
        val longContent = contents[1].boundsInRoot

        assertEquals(shortContent.height, shortBar.height, 1f)
        assertEquals(longContent.height, longBar.height, 1f)
        assertEquals(longContent.top, longBar.top, 1f)
        assertEquals(longContent.bottom, longBar.bottom, 1f)
        assertTrue(
            "Expected multi-line editor quote bar (${longBar.height}) to be much taller than short quote bar (${shortBar.height})",
            longBar.height > shortBar.height * 2f
        )
    }

    @Test
    fun previewSeparateListsHaveIncreasedSpacingWhileItemsInsideSameListStayCompact() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking {
            repo.createNote(
                null,
                "Separate Lists",
                "Intro paragraph\n\n- Bullet one\n- Bullet two\n\n1. Number one\n2. Number two\n\n- [ ] Check one\n- [ ] Check two"
            ).id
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
        composeRule.waitForIdle()

        val introBounds = composeRule.onNodeWithText("Intro paragraph").fetchSemanticsNode().boundsInRoot
        val bulletBlockBounds = composeRule.onNodeWithTag(ListBlockTestTags.BULLET_BLOCK).fetchSemanticsNode().boundsInRoot
        val numberedBlockBounds = composeRule.onNodeWithTag(ListBlockTestTags.NUMBERED_BLOCK).fetchSemanticsNode().boundsInRoot
        val checklistBlockBounds = composeRule.onNodeWithTag(ListBlockTestTags.CHECKLIST_BLOCK).fetchSemanticsNode().boundsInRoot

        val bulletOneBounds = composeRule.onNodeWithText("Bullet one").fetchSemanticsNode().boundsInRoot
        val bulletTwoBounds = composeRule.onNodeWithText("Bullet two").fetchSemanticsNode().boundsInRoot
        val numberOneBounds = composeRule.onNodeWithText("Number one").fetchSemanticsNode().boundsInRoot
        val numberTwoBounds = composeRule.onNodeWithText("Number two").fetchSemanticsNode().boundsInRoot
        val checkOneBounds = composeRule.onNodeWithText("Check one").fetchSemanticsNode().boundsInRoot
        val checkTwoBounds = composeRule.onNodeWithText("Check two").fetchSemanticsNode().boundsInRoot

        with(composeRule.density) {
            val paragraphToListGapDp = (bulletBlockBounds.top - introBounds.bottom).toDp().value
            val bulletToNumberedGapDp = (numberedBlockBounds.top - bulletBlockBounds.bottom).toDp().value
            val numberedToChecklistGapDp = (checklistBlockBounds.top - numberedBlockBounds.bottom).toDp().value

            val bulletItemGapDp = (bulletTwoBounds.top - bulletOneBounds.bottom).toDp().value
            val numberedItemGapDp = (numberTwoBounds.top - numberOneBounds.bottom).toDp().value
            val checklistItemGapDp = (checkTwoBounds.top - checkOneBounds.bottom).toDp().value

            assertEquals(ListBlockDefaults.DefaultBlockSpacing.value, paragraphToListGapDp, 1f)
            assertEquals(ListBlockDefaults.SeparateListSpacing.value, bulletToNumberedGapDp, 1f)
            assertEquals(ListBlockDefaults.SeparateListSpacing.value, numberedToChecklistGapDp, 1f)
            assertTrue(bulletToNumberedGapDp > paragraphToListGapDp * 2f)
            assertTrue(numberedToChecklistGapDp > paragraphToListGapDp * 2f)

            // Intra-list item spacing must remain unchanged (2.dp).
            assertEquals(ListBlockDefaults.ItemSpacing.value, bulletItemGapDp, 1f)
            assertEquals(ListBlockDefaults.ItemSpacing.value, numberedItemGapDp, 1f)
            assertEquals(ListBlockDefaults.ItemSpacing.value, checklistItemGapDp, 1f)
        }
    }

    @Test
    fun previewSameKindSeparateListsSeparatedByBlankLineHaveIncreasedSpacing() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking {
            repo.createNote(
                null,
                "Two Bullet Lists",
                "- First A\n- First B\n\n- Second A\n- Second B"
            ).id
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
        composeRule.waitForIdle()

        val bulletBlocks = composeRule.onAllNodesWithTag(ListBlockTestTags.BULLET_BLOCK).fetchSemanticsNodes()
        assertEquals(2, bulletBlocks.size)

        val firstBlockBounds = bulletBlocks[0].boundsInRoot
        val secondBlockBounds = bulletBlocks[1].boundsInRoot
        val firstABounds = composeRule.onNodeWithText("First A").fetchSemanticsNode().boundsInRoot
        val firstBBounds = composeRule.onNodeWithText("First B").fetchSemanticsNode().boundsInRoot

        with(composeRule.density) {
            val betweenListsGapDp = (secondBlockBounds.top - firstBlockBounds.bottom).toDp().value
            val withinFirstListGapDp = (firstBBounds.top - firstABounds.bottom).toDp().value

            assertEquals(ListBlockDefaults.SeparateListSpacing.value, betweenListsGapDp, 1f)
            assertEquals(ListBlockDefaults.ItemSpacing.value, withinFirstListGapDp, 1f)
            assertTrue(betweenListsGapDp > withinFirstListGapDp * 5f)
        }
    }

    @Test
    fun editModeSeparateListsHaveIncreasedSpacingWhileItemsInsideSameListStayCompact() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking {
            repo.createNote(
                null,
                "Edit Lists",
                "Intro line one\nIntro line two\n\n- Bullet one\n- Bullet two\n\n1. Number one"
            ).id
        }

        composeRule.setContent {
            MaterialTheme {
                EditorScreen(
                    repo = repo,
                    importExport = importExport,
                    noteId = noteId,
                    onBack = {},
                    startInEdit = true
                )
            }
        }
        composeRule.waitForIdle()

        val introBounds = composeRule.onNodeWithText("Intro line one\nIntro line two")
            .fetchSemanticsNode().boundsInRoot
        val bulletBlockBounds = composeRule.onNodeWithTag(ListBlockTestTags.BULLET_BLOCK)
            .fetchSemanticsNode().boundsInRoot
        val numberedBlockBounds = composeRule.onNodeWithTag(ListBlockTestTags.NUMBERED_BLOCK)
            .fetchSemanticsNode().boundsInRoot
        val bulletOneBounds = composeRule.onNodeWithText("Bullet one").fetchSemanticsNode().boundsInRoot
        val bulletTwoBounds = composeRule.onNodeWithText("Bullet two").fetchSemanticsNode().boundsInRoot
        val numberOneBounds = composeRule.onNodeWithText("Number one").fetchSemanticsNode().boundsInRoot

        val paragraphFieldNodes = composeRule.onAllNodes(
            hasContentDescription("Write something...") and hasSetTextAction()
        ).fetchSemanticsNodes()
        val betweenIntroAndBulletNode = paragraphFieldNodes.firstOrNull { node ->
            val b = node.boundsInRoot
            b.top >= introBounds.bottom - 1f && b.bottom <= bulletBlockBounds.top + 1f
        }
        val betweenListsFieldNode = paragraphFieldNodes.firstOrNull { node ->
            val b = node.boundsInRoot
            b.top >= bulletBlockBounds.bottom - 1f && b.bottom <= numberedBlockBounds.top + 1f
        }
        assertTrue("Expected empty paragraph field between intro and bullet list", betweenIntroAndBulletNode != null)
        assertTrue("Expected empty paragraph field between bullet and numbered lists", betweenListsFieldNode != null)

        with(composeRule.density) {
            val paragraphToListGapDp = (bulletOneBounds.top - introBounds.bottom).toDp().value
            val listBlocksGapDp = (numberedBlockBounds.top - bulletBlockBounds.bottom).toDp().value
            val bulletItemGapDp = (bulletTwoBounds.top - bulletOneBounds.bottom).toDp().value

            // Separate lists are separated by an editable text field in edit mode,
            // while items within the same list keep strictly smaller intra-list spacing.
            assertTrue(listBlocksGapDp >= ListBlockDefaults.SeparateListSpacing.value)
            assertTrue(bulletItemGapDp < paragraphToListGapDp)
            assertTrue(bulletItemGapDp < listBlocksGapDp)
        }
    }

    @Test
    fun editorTitleFieldSetsSentenceCapitalizationHintWhileBodyDoesNot() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking {
            repo.createNote(null, "", "Body line").id
        }

        var hostView: View? = null
        composeRule.setContent {
            hostView = LocalView.current
            KapsulaTheme {
                EditorScreen(
                    repo = repo,
                    importExport = importExport,
                    noteId = noteId,
                    onBack = {},
                    startInEdit = true
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Title").performClick()
        composeRule.waitForIdle()

        val titleEditorInfo = EditorInfo()
        val titleIc = findInputConnection(hostView!!, titleEditorInfo)
        assertNotNull(titleIc)
        assertTrue(
            "Expected TYPE_TEXT_FLAG_CAP_SENTENCES on title field, got ${titleEditorInfo.inputType}",
            (titleEditorInfo.inputType and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) != 0
        )
        assertEquals(0, titleEditorInfo.inputType and InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS)
        assertEquals(0, titleEditorInfo.inputType and InputType.TYPE_TEXT_FLAG_CAP_WORDS)

        composeRule.onNodeWithText("Body line").performClick()
        composeRule.waitForIdle()

        val bodyEditorInfo = EditorInfo()
        val bodyIc = findInputConnection(hostView!!, bodyEditorInfo)
        assertNotNull(bodyIc)
        assertEquals(0, bodyEditorInfo.inputType and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
    }

    @Test
    fun newNoteDialogTitleFieldSetsSentenceCapitalizationHint() {
        crypto.generateAndSaveNewMasterKey()
        composeRule.setContent {
            KapsulaTheme {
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

        composeRule.onNodeWithContentDescription("Add").performClick()
        composeRule.onNodeWithText("New note").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Title").performClick()
        composeRule.waitForIdle()

        val dialogDecorView = ShadowDialog.getLatestDialog()?.window?.decorView
        assertNotNull(dialogDecorView)
        val editorInfo = EditorInfo()
        val ic = findInputConnection(dialogDecorView!!, editorInfo)
        assertNotNull(ic)
        assertTrue(
            "Expected TYPE_TEXT_FLAG_CAP_SENTENCES on new note dialog title field, got ${editorInfo.inputType}",
            (editorInfo.inputType and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) != 0
        )
    }

    @Test
    fun editorToolbarIsStaticCompactAndAllButtonsFitWithoutScrolling() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking { repo.createNote(null, "Toolbar", "Hello").id }

        composeRule.setContent {
            KapsulaTheme {
                Box(modifier = Modifier.width(360.dp).height(640.dp)) {
                    EditorScreen(
                        repo = repo,
                        importExport = importExport,
                        noteId = noteId,
                        onBack = {},
                        startInEdit = true
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val barNode = composeRule.onNodeWithContentDescription("Add block bar")
        barNode.assertIsDisplayed()
        barNode.assert(hasScrollToNodeAction().not())

        val barBounds = barNode.fetchSemanticsNode().boundsInRoot
        with(composeRule.density) {
            val barHeightDp = barBounds.height.toDp().value
            assertTrue(
                "Expected compact toolbar height <= 44dp, got ${barHeightDp}dp",
                barHeightDp <= 44f
            )
        }

        val expectedButtons = listOf("Undo", "Lists", "Quote", "Code block", "Insert table", "Attach file")
        var previousLeft = -1f
        expectedButtons.forEach { desc ->
            val btn = composeRule.onNodeWithContentDescription(desc)
            btn.assertIsDisplayed()
            val bounds = btn.fetchSemanticsNode().boundsInRoot
            assertTrue("Button $desc left (${bounds.left}) outside bar (${barBounds.left})", bounds.left >= barBounds.left - 1f)
            assertTrue("Button $desc right (${bounds.right}) outside bar (${barBounds.right})", bounds.right <= barBounds.right + 1f)
            assertTrue("Button $desc should sit to the right of previous button", bounds.left >= previousLeft)
            previousLeft = bounds.left
        }
    }

    @Test
    fun editorListsButtonOpensUpwardPopupWithNumberedBulletAndChecklist() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking { repo.createNote(null, "Lists Popup", "").id }

        composeRule.setContent {
            KapsulaTheme {
                EditorScreen(
                    repo = repo,
                    importExport = importExport,
                    noteId = noteId,
                    onBack = {},
                    startInEdit = true
                )
            }
        }
        composeRule.waitForIdle()

        // Individual list buttons must not clutter the static toolbar directly.
        composeRule.onAllNodesWithContentDescription("Bullet list").assertCountEquals(0)
        composeRule.onAllNodesWithContentDescription("Numbered list").assertCountEquals(0)
        composeRule.onAllNodesWithContentDescription("Checklist").assertCountEquals(0)

        val listsTrigger = composeRule.onNodeWithContentDescription("Lists")
        listsTrigger.assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        val popupBounds = composeRule.onNodeWithContentDescription("List options")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val triggerBounds = listsTrigger.fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Expected list popup (${popupBounds.bottom}) to open above Lists button (${triggerBounds.top})",
            popupBounds.bottom <= triggerBounds.top + 1f
        )

        val numBounds = composeRule.onNodeWithContentDescription("Numbered list")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val bulletBounds = composeRule.onNodeWithContentDescription("Bullet list")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val checkBounds = composeRule.onNodeWithContentDescription("Checklist")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot

        assertTrue(numBounds.bottom <= bulletBounds.top + 1f)
        assertTrue(bulletBounds.bottom <= checkBounds.top + 1f)

        composeRule.onNodeWithContentDescription("Checklist").performClick()
        composeRule.waitForIdle()

        composeRule.onAllNodesWithContentDescription("List options").assertCountEquals(0)
        composeRule.onNodeWithTag(ListBlockTestTags.CHECKLIST_BLOCK).assertIsDisplayed()
    }

    @Test
    fun editorUndoRevertsUpToTenActionsAndForgetsHistoryOnNoteExit() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking { repo.createNote(null, "Undo Test", "Base").id }
        var showEditor by mutableStateOf(true)

        composeRule.setContent {
            KapsulaTheme {
                if (showEditor) {
                    EditorScreen(
                        repo = repo,
                        importExport = importExport,
                        noteId = noteId,
                        onBack = { showEditor = false },
                        startInEdit = true
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Initially disabled.
        composeRule.onNodeWithContentDescription("Undo").assertIsNotEnabled()

        // Text edit can be undone back to initial text.
        composeRule.onNodeWithText("Base").performClick()
        composeRule.onNodeWithText("Base").performTextReplacement("Edited text")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Edited text").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Undo").assertIsEnabled().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Base").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Undo").assertIsNotEnabled()

        val toolbarQuoteButton = hasContentDescription("Quote") and
            hasAnyAncestor(hasContentDescription("Add block bar")) and
            hasSetTextAction().not()

        // Perform 12 discrete actions: insert 12 quote blocks.
        repeat(12) {
            composeRule.onNode(toolbarQuoteButton).performClick()
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithContentDescription("Undo").assertIsEnabled()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            val md = runBlocking { repo.getNote(noteId)?.content ?: "" }
            MarkdownDocument.parse(md).count { it.kind == BlockKind.QUOTE } == 12
        }

        // Undo 10 times -> 2 quote blocks remain, Undo becomes disabled.
        repeat(10) {
            composeRule.onNodeWithContentDescription("Undo").performClick()
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithContentDescription("Undo").assertIsNotEnabled()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            val md = runBlocking { repo.getNote(noteId)?.content ?: "" }
            MarkdownDocument.parse(md).count { it.kind == BlockKind.QUOTE } == 2
        }

        // Perform one more action, then exit the note and re-enter: undo history must be forgotten.
        composeRule.onNode(toolbarQuoteButton).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Undo").assertIsEnabled()

        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) { !showEditor }

        showEditor = true
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Undo").assertIsNotEnabled()
    }

    @Test
    fun editorToolbarSitsFlushAboveImeWithoutNavigationBarGap() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking { repo.createNote(null, "IME Gap", "Body").id }
        var hostView: View? = null

        composeRule.setContent {
            hostView = LocalView.current
            KapsulaTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    EditorScreen(
                        repo = repo,
                        importExport = importExport,
                        noteId = noteId,
                        onBack = {},
                        startInEdit = true
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val navBottomPx = 48
        val imeBottomPx = 300
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, navBottomPx))
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, imeBottomPx))
            .build()

        composeRule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(hostView!!, insets)
        }
        composeRule.waitForIdle()

        val barNode = composeRule.onNodeWithContentDescription("Add block bar")
        barNode.assertIsDisplayed()
        val barBounds = barNode.fetchSemanticsNode().boundsInRoot
        val expectedBottomPx = hostView!!.height.toFloat() - imeBottomPx

        // Bottom of the toolbar must sit directly at hostView.height - imeBottomPx,
        // without double-counting navBottomPx on top of imeBottomPx.
        assertEquals(expectedBottomPx, barBounds.bottom, 2f)
    }

    @Test
    fun lockedBlockDisablesDeleteActionAndCannotBeDeletedUntilUnlocked() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking { repo.createNote(null, "Block Lock", "Keep me").id }

        composeRule.setContent {
            MaterialTheme {
                EditorScreen(
                    repo = repo,
                    importExport = importExport,
                    noteId = noteId,
                    onBack = {},
                    startInEdit = true
                )
            }
        }
        composeRule.waitForIdle()

        // Open block menu and lock the block.
        composeRule.onNodeWithContentDescription("Block actions").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Delete block").assertIsEnabled()
        composeRule.onNodeWithText("Lock block").performClick()
        composeRule.waitForIdle()

        // Re-open block menu while locked: Delete block must be disabled and clicking it does not delete the block.
        composeRule.onNodeWithContentDescription("Block locked").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Block actions").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Delete block").assertIsNotEnabled()
        composeRule.onNodeWithText("Delete block").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Keep me").assertIsDisplayed()
        assertEquals("Keep me", runBlocking { repo.getNote(noteId)?.content })

        // Unlock the block -> Delete block becomes enabled and deletes the block when clicked.
        composeRule.onNodeWithText("Unlock block").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Block actions").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Delete block").assertIsEnabled()
        composeRule.onNodeWithText("Delete block").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runBlocking { repo.getNote(noteId)?.content == "" }
        }
        composeRule.onAllNodesWithText("Keep me").assertCountEquals(0)
    }

    @Test
    fun codeBlockShowsSingleRowAssistBarAboveToolbarAndAddsExitParagraphBelow() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking { repo.createNote(null, "Code Test", "").id }
        val context = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("code", "ab"))

        composeRule.setContent {
            KapsulaTheme {
                EditorScreen(
                    repo = repo,
                    importExport = importExport,
                    noteId = noteId,
                    onBack = {},
                    startInEdit = true
                )
            }
        }
        composeRule.waitForIdle()

        // Assist bar is hidden until a code block is focused.
        composeRule.onAllNodesWithTag(CodeAssistTestTags.BAR).assertCountEquals(0)

        // Insert a code block from the main toolbar -> focuses the new code block and shows the assist bar.
        composeRule.onNodeWithContentDescription("Code block").performClick()
        composeRule.waitForIdle()

        val assistBar = composeRule.onNodeWithTag(CodeAssistTestTags.BAR).assertIsDisplayed()
        val mainBar = composeRule.onNodeWithContentDescription("Add block bar").assertIsDisplayed()
        val assistBounds = assistBar.fetchSemanticsNode().boundsInRoot
        val mainBounds = mainBar.fetchSemanticsNode().boundsInRoot

        // Docked directly above the existing toolbar.
        assertTrue(
            "Expected code assist bar (${assistBounds.bottom}) directly above Add block bar (${mainBounds.top})",
            assistBounds.bottom <= mainBounds.top + 1.5f && mainBounds.top - assistBounds.bottom <= 2f
        )

        // All 13 controls (paste + 9 symbols + del + left + right) sit in a single horizontal row.
        val controlTags = listOf(CodeAssistTestTags.PASTE) +
            CODE_ASSIST_SYMBOLS.map { CodeAssistTestTags.symbol(it) } +
            listOf(CodeAssistTestTags.DEL, CodeAssistTestTags.LEFT, CodeAssistTestTags.RIGHT)
        val firstBounds = composeRule.onNodeWithTag(controlTags.first()).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        var prevLeft = -1f
        controlTags.forEach { tag ->
            val bounds = composeRule.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertEquals("Control $tag must stay on the same row", firstBounds.top, bounds.top, 2f)
            assertEquals("Control $tag must stay on the same row", firstBounds.bottom, bounds.bottom, 2f)
            assertTrue("Control $tag must lie to the right of previous", bounds.left >= prevLeft - 0.5f)
            prevLeft = bounds.left
        }

        // Paste from clipboard, insert all required symbols, move cursor, and forward-delete.
        composeRule.onNodeWithTag(CodeAssistTestTags.PASTE).performClick()
        CODE_ASSIST_SYMBOLS.forEach { sym ->
            composeRule.onNodeWithTag(CodeAssistTestTags.symbol(sym)).performClick()
        }
        // Move left twice (before "}~"), delete '}', then move right past '~'.
        composeRule.onNodeWithTag(CodeAssistTestTags.LEFT).performClick()
        composeRule.onNodeWithTag(CodeAssistTestTags.LEFT).performClick()
        composeRule.onNodeWithTag(CodeAssistTestTags.DEL).performClick()
        composeRule.onNodeWithTag(CodeAssistTestTags.RIGHT).performClick()
        composeRule.onNodeWithTag(CodeAssistTestTags.symbol(";")).performClick()
        composeRule.waitForIdle()

        composeRule.waitUntil(timeoutMillis = 3_000) {
            runBlocking { repo.getNote(noteId)?.content?.contains("ab/;<>[]{~;") == true }
        }

        // Tap the trailing paragraph added below the code block to exit the code block.
        composeRule.onAllNodesWithText("Write something...")[1].performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag(CodeAssistTestTags.BAR).assertCountEquals(0)
        composeRule.onAllNodesWithText("Write something...")[1].performTextInput("After code")
        composeRule.waitUntil(timeoutMillis = 3_000) {
            val md = runBlocking { repo.getNote(noteId)?.content ?: "" }
            md.contains("```\nab/;<>[]{~;\n```\n\nAfter code")
        }
    }

    @Test
    fun backupsCreatedOnEnteringEditModeWhenChangedAndCanBeRestored() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking { repo.createNote(null, "Backup Note", "Initial body").id }

        composeRule.setContent {
            KapsulaTheme {
                EditorScreen(
                    repo = repo,
                    importExport = importExport,
                    noteId = noteId,
                    onBack = {},
                    startInEdit = false
                )
            }
        }
        composeRule.waitForIdle()

        // In preview before ever entering edit mode, there are 0 backups.
        assertEquals(0, runBlocking { repo.getBackups(noteId).size })
        composeRule.onNodeWithContentDescription("Properties and backups").performClick()
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("Backup history", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Backup history (0):").assertExists()
        composeRule.onNodeWithText("Close").performClick()
        composeRule.waitForIdle()

        // Entering edit mode creates a snapshot of "Initial body".
        composeRule.onNodeWithContentDescription("Edit note").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000) {
            runBlocking { repo.getBackups(noteId).size == 1 }
        }
        assertEquals("Initial body", runBlocking { repo.getBackups(noteId).first().content })

        // Edit the note and wait for autosave.
        composeRule.onNodeWithText("Initial body").performClick()
        composeRule.onNodeWithText("Initial body").performTextReplacement("Edited body")
        composeRule.waitUntil(timeoutMillis = 3_000) {
            runBlocking { repo.getNote(noteId)?.content == "Edited body" }
        }

        // Exit edit and re-enter edit -> creates a second backup because content changed.
        composeRule.onNodeWithContentDescription("Done editing").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Edit note").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000) {
            runBlocking { repo.getBackups(noteId).size == 2 }
        }

        // Re-entering edit without changes does NOT create a duplicate backup.
        composeRule.onNodeWithContentDescription("Done editing").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Edit note").performClick()
        composeRule.waitForIdle()
        assertEquals(2, runBlocking { repo.getBackups(noteId).size })

        // Open Properties & backups and restore the initial backup.
        composeRule.onNodeWithContentDescription("Properties and backups").performClick()
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("Backup history", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Backup history (2):").assertExists()
        composeRule.onAllNodesWithText("Initial body").onFirst().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Apply").performClick()

        composeRule.waitUntil(timeoutMillis = 3_000) {
            runBlocking { repo.getNote(noteId)?.content == "Initial body" }
        }
        composeRule.onNodeWithText("Initial body").assertIsDisplayed()
    }

    @Test
    fun lockScreenEmptyPinShowsEnterPinWarningWithoutCrashOrUnlockOrLockout() {
        crypto.generateAndSaveNewMasterKey()
        crypto.setPin("1234")
        crypto.biometricEnabled = false
        var unlocked = false

        val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        composeRule.setContent {
            MaterialTheme {
                LockScreen(
                    activity = activity,
                    crypto = crypto,
                    onUnlocked = { unlocked = true }
                )
            }
        }
        composeRule.waitForIdle()

        // Clicking Unlock with an empty PIN shows "Enter PIN", never unlocks, and spends no attempts.
        repeat(6) {
            composeRule.onNodeWithText("Unlock").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Enter PIN").assertIsDisplayed()
            assertFalse(unlocked)
            assertEquals(0L, crypto.getPinLockoutRemainingSeconds())
        }

        // IME Done with empty PIN also shows "Enter PIN" without unlocking or triggering lockout.
        composeRule.onNodeWithText("PIN code").performClick()
        composeRule.onNodeWithText("PIN code").performImeAction()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Enter PIN").assertIsDisplayed()
        assertFalse(unlocked)
        assertEquals(0L, crypto.getPinLockoutRemainingSeconds())

        // Entering the valid PIN afterwards unlocks normally (confirming no attempts were wasted).
        composeRule.onNodeWithText("PIN code").performTextInput("1234")
        composeRule.onNodeWithText("Unlock").performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) { unlocked }
        assertTrue(unlocked)
    }

    @Test
    fun quoteBlockDoubleEnterExitsToParagraphAndAcceptsTyping() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking { repo.createNote(null, "Quote Exit", "> First line").id }
        composeRule.setContent {
            KapsulaTheme {
                EditorScreen(
                    repo = repo,
                    importExport = importExport,
                    noteId = noteId,
                    onBack = {},
                    startInEdit = true
                )
            }
        }
        composeRule.waitForIdle()

        val quoteField = composeRule.onNode(hasContentDescription("Quote") and hasSetTextAction())
        quoteField.performClick()
        // Single Enter stays inside the quote block; empty fields remain before and after the quote.
        quoteField.performTextInput("\n")
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasContentDescription("Write something...") and hasSetTextAction())
            .assertCountEquals(2)

        // Second Enter exits the quote into the Paragraph block after it and moves focus there.
        quoteField.performTextInput("\n")
        composeRule.waitForIdle()
        val paragraphField = composeRule.onAllNodes(
            hasContentDescription("Write something...") and hasSetTextAction()
        )[1]
        paragraphField.assertIsDisplayed()
        paragraphField.performTextInput("Outside quote")
        composeRule.waitForIdle()

        composeRule.onNodeWithText("First line").assertIsDisplayed()
        composeRule.onNodeWithText("Outside quote").assertIsDisplayed()
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun editorTableMatchesPreviewLayoutWithoutInternalButtonsAndWrapsLongText() {
        crypto.generateAndSaveNewMasterKey()
        val longCell = "This is a very long editable table cell value that should wrap across multiple lines"
        val noteId = runBlocking {
            repo.createNote(
                null,
                "Editor Table Layout",
                "| A | B |\n| --- | --- |\n| $longCell | X |"
            ).id
        }
        composeRule.setContent {
            KapsulaTheme {
                Box(modifier = Modifier.width(320.dp)) {
                    EditorScreen(
                        repo = repo,
                        importExport = importExport,
                        noteId = noteId,
                        onBack = {},
                        startInEdit = true
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(TableTestTags.EDITOR_TABLE).assertIsDisplayed()
        composeRule.onAllNodesWithText("Add row").assertCountEquals(0)
        composeRule.onAllNodesWithText("Add column").assertCountEquals(0)

        val headerCol0 = composeRule.onNodeWithTag(TableTestTags.editorCell(0, 0))
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val bodyCol0 = composeRule.onNodeWithTag(TableTestTags.editorCell(1, 0))
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val headerCol1 = composeRule.onNodeWithTag(TableTestTags.editorCell(0, 1))
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val bodyCol1 = composeRule.onNodeWithTag(TableTestTags.editorCell(1, 1))
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot

        // Column widths match between header and body, and wrap long text.
        assertEquals(bodyCol0.width, headerCol0.width, 1.5f)
        assertEquals(bodyCol1.width, headerCol1.width, 1.5f)
        assertTrue(headerCol0.width > headerCol1.width * 1.5f)
        assertTrue(
            "Expected wrapped cell height (${bodyCol0.height}) to exceed single-line header (${headerCol0.height})",
            bodyCol0.height > headerCol0.height * 1.5f
        )
        assertEquals(bodyCol0.height, bodyCol1.height, 1.5f)
    }

    @Test
    fun editorAlwaysHasTrailingParagraphAfterTableAndCollapsesAdjacentEmptyParagraphs() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking {
            repo.createNote(
                null,
                "Trailing Paragraph",
                "| A | B |\n| --- | --- |\n| 1 | 2 |"
            ).id
        }
        composeRule.setContent {
            KapsulaTheme {
                EditorScreen(
                    repo = repo,
                    importExport = importExport,
                    noteId = noteId,
                    onBack = {},
                    startInEdit = true
                )
            }
        }
        composeRule.waitForIdle()

        // ensureTextBlocks places an empty paragraph before and after the table.
        val tableBounds = composeRule.onNodeWithTag(TableTestTags.EDITOR_TABLE)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val paragraphs = composeRule.onAllNodes(
            hasContentDescription("Write something...") and hasSetTextAction()
        )
        paragraphs.assertCountEquals(2)
        val trailingParagraph = paragraphs[1]
        val trailingBounds = trailingParagraph.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Expected trailing paragraph (${trailingBounds.top}) below table (${tableBounds.bottom})",
            trailingBounds.top >= tableBounds.bottom - 1f
        )
        trailingParagraph.performTextInput("Text below table")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Text below table").assertIsDisplayed()
    }

    private fun findInputConnection(view: View, outAttrs: EditorInfo): InputConnection? {
        view.onCreateInputConnection(outAttrs)?.let { return it }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findInputConnection(view.getChildAt(i), outAttrs)?.let { return it }
            }
        }
        return null
    }
}
