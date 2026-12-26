package app.kapsula.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.crypto.OpenSslCrypto
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import app.kapsula.export.ImportExportManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-w411dp-h915dp-xxhdpi")
class MainScreenTagsBarTest {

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
    fun tagsRowAndTagsMenuItemAreRemovedAndHashIconOpensTagsList() {
        runBlocking {
            repo.createNote(null, "Work Plan", "Prepare roadmap #work")
            repo.createNote(null, "Home Chores", "Buy groceries #home")
        }

        composeRule.setContent {
            MaterialTheme {
                var activeTagFilter by remember { mutableStateOf<String?>(null) }
                MainScreen(
                    repo = repo,
                    importExport = importExport,
                    currentFolderId = null,
                    activeTagFilter = activeTagFilter,
                    onTagFilterChange = { activeTagFilter = it },
                    onOpenFolder = {},
                    onOpenNote = {},
                    onOpenSettings = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Work Plan").fetchSemanticsNodes().isNotEmpty()
        }

        // The compact tags row is no longer shown on the main screen
        composeRule.onAllNodesWithText("#work (1)").assertCountEquals(0)
        composeRule.onAllNodesWithText("#home (1)").assertCountEquals(0)

        // Open three-dot menu: the "Tags" entry is removed
        composeRule.onNodeWithContentDescription("Menu").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        composeRule.onAllNodesWithText("Tags").assertCountEquals(0)
        composeRule.onNodeWithText("Settings").performClick()
        composeRule.waitForIdle()

        // The # icon in the top bar still opens the tags list
        composeRule.onNodeWithContentDescription("Tags").performClick()
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("#work").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("#work").assertIsDisplayed()
        composeRule.onNodeWithText("#home").assertIsDisplayed()
    }
}
