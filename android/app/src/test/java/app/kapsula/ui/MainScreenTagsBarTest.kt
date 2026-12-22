package app.kapsula.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.crypto.OpenSslCrypto
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import app.kapsula.export.ImportExportManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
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
    fun tagsBarRendersCompactlyAndFiltersNotesOnTap() {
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
            composeRule.onAllNodesWithText("#work (1)").fetchSemanticsNodes().isNotEmpty()
        }

        val tagsBarNode = composeRule.onNodeWithTag(MainScreenTestTags.TAGS_BAR).assertIsDisplayed()
        val initialBounds = tagsBarNode.fetchSemanticsNode().boundsInRoot
        val initialHeightDp = with(composeRule.density) { (initialBounds.bottom - initialBounds.top).toDp() }
        assertTrue("Expected compact tags bar height >= 24.dp, got $initialHeightDp", initialHeightDp >= 24.dp)
        assertTrue("Expected compact tags bar height <= 40.dp, got $initialHeightDp", initialHeightDp <= 40.dp)

        composeRule.onNodeWithText("Work Plan").assertIsDisplayed()
        composeRule.onNodeWithText("Home Chores").assertIsDisplayed()

        // Tap #work tag chip to filter notes
        composeRule.onNodeWithText("#work (1)").performClick()
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Home Chores").fetchSemanticsNodes().isEmpty() &&
                composeRule.onAllNodesWithText("Work Plan").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText("Work Plan").assertIsDisplayed()
        composeRule.onAllNodesWithText("Home Chores").assertCountEquals(0)
        val activeChip = hasText("#work") and hasAnyAncestor(hasTestTag(MainScreenTestTags.TAGS_BAR))
        composeRule.onNode(activeChip).assertIsDisplayed()

        val activeBounds = composeRule.onNodeWithTag(MainScreenTestTags.TAGS_BAR)
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        val activeHeightDp = with(composeRule.density) { (activeBounds.bottom - activeBounds.top).toDp() }
        assertTrue("Expected active tags bar height <= 40.dp, got $activeHeightDp", activeHeightDp <= 40.dp)

        // Tap active filter chip to clear filter
        composeRule.onNode(activeChip).performClick()
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Home Chores").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Work Plan").assertIsDisplayed()
        composeRule.onNodeWithText("Home Chores").assertIsDisplayed()
    }
}
