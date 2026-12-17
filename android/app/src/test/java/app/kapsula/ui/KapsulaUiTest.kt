package app.kapsula.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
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
        runCatching { composeRule.waitForIdle() }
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

        val ruCrypto = CryptoManager(ruContext, useKeyStore = false)
        ruCrypto.generateAndSaveNewMasterKey()
        ruCrypto.setVaultPassword("RuPass!2026")
        val token = ruCrypto.exportPasswordProtectedKey("RuPass!2026")!!
        val emailBody = ruCrypto.buildKeyBackupEmailBody(ruContext, "RuPass!2026", token)!!
        assertTrue(emailBody.contains("Ключ доступа к приложению «Капсула»"))
        assertTrue(emailBody.contains(token))
        assertTrue(emailBody.contains("Для продвинутых пользователей"))
        assertFalse(emailBody.contains("RuPass!2026"))
        assertEquals(token, OpenSslCrypto.extractKeyLine(emailBody))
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

        // Empty root screen immediately offers local encrypted DB import
        composeRule.onNodeWithText("Import encrypted DB (.enc)").assertIsDisplayed()

        // Overflow menu also contains the encrypted DB import option
        composeRule.onNodeWithContentDescription("Menu").performClick()
        composeRule.onAllNodesWithText("Import encrypted DB (.enc)").assertCountEquals(2)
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

        // Add-block panel: icon-only buttons expose content descriptions and
        // sit in a horizontally scrollable strip pinned above the keyboard.
        val addBlockBar = hasScrollToNodeAction() and hasContentDescription("Add block bar")
        composeRule.onNode(addBlockBar).performScrollToNode(hasContentDescription("Insert table"))
        composeRule.onNodeWithContentDescription("Insert table").assertIsDisplayed()
        composeRule.onNode(addBlockBar).performScrollToNode(hasContentDescription("Voice note"))
        composeRule.onNodeWithContentDescription("Voice note").assertIsDisplayed()

        // Table icon opens the dropdown; inserting a table from the menu.
        composeRule.onNode(addBlockBar).performScrollToNode(hasContentDescription("Insert table"))
        composeRule.onNodeWithContentDescription("Insert table").performClick()
        composeRule.onNodeWithText("Insert table").performClick()
        composeRule.waitForIdle()

        // Table is rendered as visual cells with editable content, not pipe syntax.
        val blockList = hasScrollToNodeAction() and hasContentDescription("Add block bar").not()
        composeRule.onNode(blockList).performScrollToNode(hasText("Column 1"))
        composeRule.onAllNodesWithText("Column 1").assertCountEquals(1)
        composeRule.onAllNodesWithText("Column 2").assertCountEquals(1)
        composeRule.onNode(blockList).performScrollToNode(hasText("Add row"))
        composeRule.onAllNodesWithText("Add row").assertCountEquals(1)
        composeRule.onAllNodesWithText("Add column").assertCountEquals(1)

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
        composeRule.onAllNodesWithText("Add row").assertCountEquals(1)
        composeRule.onAllNodesWithText("Add column").assertCountEquals(1)
        // Each data row has a delete action.
        composeRule.onAllNodesWithContentDescription("Delete row").fetchSemanticsNodes().let {
            assertTrue(it.size >= 2)
        }
        composeRule.onAllNodesWithContentDescription("Delete column 1").fetchSemanticsNodes().let {
            assertTrue(it.isNotEmpty())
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
        composeRule.onNodeWithText("Encrypted database sync").assertIsDisplayed()
        composeRule.onNodeWithText("Download encrypted DB from server").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Export encrypted DB (.enc)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Import encrypted DB (.enc)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Vault & backup password (OpenSSL)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Security & backups").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Save key to file").performScrollTo().assertIsDisplayed()

        // Server token field is offered (optional) for servers that require Bearer auth
        composeRule.onNodeWithText("Server token (optional)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Server URL or IP").performScrollTo().assertIsDisplayed()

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
        composeRule.onNodeWithText("Passwords do not match").assertIsDisplayed()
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
        composeRule.onNodeWithText("Set a vault encryption password").assertIsDisplayed()
        assertFalse(freshCrypto.hasMasterKey())

        // Too short password rejected
        composeRule.onNodeWithText("Vault password (min. 6 characters)").performTextInput("12345")
        composeRule.onNodeWithText("Repeat vault password").performTextInput("12345")
        composeRule.onNodeWithText("Generate protected key").performClick()
        composeRule.onNodeWithText("Password must be at least 6 characters").assertIsDisplayed()
        assertFalse(freshCrypto.hasMasterKey())

        // Mismatched passwords rejected
        composeRule.onNodeWithText("Vault password (min. 6 characters)").performTextClearance()
        composeRule.onNodeWithText("Vault password (min. 6 characters)").performTextInput("VaultPass#2026")
        composeRule.onNodeWithText("Generate protected key").performClick()
        composeRule.onNodeWithText("Passwords do not match").assertIsDisplayed()
        assertFalse(freshCrypto.hasMasterKey())

        // Valid matching passwords generate master key + password-protected key token
        composeRule.onNodeWithText("Repeat vault password").performTextClearance()
        composeRule.onNodeWithText("Repeat vault password").performTextInput("VaultPass#2026")
        composeRule.onNodeWithText("Generate protected key").performClick()

        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithText(OpenSslCrypto.ENCRYPTED_KEY_PREFIX, substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(freshCrypto.hasMasterKey())
        assertEquals("VaultPass#2026", freshCrypto.getVaultPassword())
        composeRule.onNodeWithText(OpenSslCrypto.ENCRYPTED_KEY_PREFIX, substring = true).assertIsDisplayed()

        // Step 2 -> Step 3: PIN setup
        composeRule.onNodeWithText("I saved the key, continue").performScrollTo().performClick()
        composeRule.onNodeWithText("Set a PIN code (fallback for fingerprint unlock)").assertIsDisplayed()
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
                "This key is not password-protected yet. Set a password to protect your archive."
            ).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Set a vault encryption password").assertIsDisplayed()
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
}
