package app.kapsula.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.fragment.app.FragmentActivity
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import app.kapsula.export.ImportExportManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.Assume.assumeTrue
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w411dp-h915dp-xxhdpi")
class KapsulaUiScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: KapsulaDatabase
    private lateinit var crypto: CryptoManager
    private lateinit var repo: VaultRepository
    private lateinit var importExport: ImportExportManager
    private lateinit var outDir: File
    private var rootViewRef: View? = null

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
        outDir = File("build/screenshots").apply { mkdirs() }
        rootViewRef = null
    }

    @After
    fun tearDown() {
        // Do not close the in-memory DB: Compose collectAsState Room flows are
        // disposed asynchronously after the test and would hit a closed pool.
    }

    private fun saveScreenshot(name: String) {
        if (System.getProperty("kapsula.screenshots") != "1") return
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            ShadowLooper.idleMainLooper()
            val decorView: View = requireNotNull(rootViewRef) { "rootViewRef was not captured" }
            val width = if (decorView.width > 0) decorView.width else 1233
            val height = if (decorView.height > 0) decorView.height else 2745
            val widthSpec = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY)
            val heightSpec = View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
            decorView.measure(widthSpec, heightSpec)
            decorView.layout(0, 0, width, height)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            decorView.draw(canvas)
            val file = File(outDir, name)
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        }
    }

    private fun seedVault(): String {
        crypto.generateAndSaveNewMasterKey()
        crypto.setPin("1234")
        return runBlocking {
            repo.createFolder(null, "Work")
            repo.createFolder(null, "Personal")
            repo.createNote(
                null,
                "Kapsula v1.1 Plan",
                "# Weekly Plan\n• Configure sync\n☐ Test UI\n**Important:** <u>Underlined</u> https://openclaw.ai\n\n| Module | Status |\n| --- | --- |\n| Server | Ready |\n| Android | Tested |"
            ).id
        }
    }

    private fun requireScreenshots() = assumeTrue(
        "Screenshot tests run only with -Dkapsula.screenshots=1",
        System.getProperty("kapsula.screenshots") == "1"
    )

    @Test
    fun renderLockOnboardingLight() {
        requireScreenshots()
        val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        composeRule.setContent {
            rootViewRef = LocalView.current.rootView
            KapsulaTheme(darkTheme = false) {
                LockScreen(activity = activity, crypto = crypto, onUnlocked = {})
            }
        }
        composeRule.onNodeWithText("Create new vault").assertIsDisplayed().assertHasClickAction()
        composeRule.onNodeWithText("Restore by key").assertIsDisplayed().assertHasClickAction()
        saveScreenshot("01_lock_onboarding_light.png")
    }

    @Test
    fun renderLockPinLight() {
        requireScreenshots()
        crypto.generateAndSaveNewMasterKey()
        crypto.setPin("1234")
        val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        composeRule.setContent {
            rootViewRef = LocalView.current.rootView
            KapsulaTheme(darkTheme = false) {
                LockScreen(activity = activity, crypto = crypto, onUnlocked = {})
            }
        }
        composeRule.onNodeWithText("Unlock").assertIsDisplayed().assertHasClickAction()
        saveScreenshot("01b_lock_pin_light.png")
    }

    @Test
    fun renderMainLight() {
        requireScreenshots()
        seedVault()
        composeRule.setContent {
            rootViewRef = LocalView.current.rootView
            KapsulaTheme(darkTheme = false) {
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
        composeRule.onNodeWithContentDescription("Search").assertIsDisplayed().assertHasClickAction()
        composeRule.onNodeWithContentDescription("Menu").assertIsDisplayed().assertHasClickAction()
        composeRule.onNodeWithContentDescription("Add").assertIsDisplayed().assertHasClickAction()
        saveScreenshot("02_main_light.png")
    }

    @Test
    fun renderEditorEditLight() {
        requireScreenshots()
        val noteId = seedVault()
        composeRule.setContent {
            rootViewRef = LocalView.current.rootView
            KapsulaTheme(darkTheme = false) {
                EditorScreen(
                    repo = repo,
                    importExport = importExport,
                    noteId = noteId,
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithContentDescription("Edit note").assertIsDisplayed().assertHasClickAction()
        composeRule.onNodeWithContentDescription("Properties and backups").assertIsDisplayed().assertHasClickAction()
        composeRule.onNodeWithContentDescription("Edit note").performClick()
        composeRule.onNodeWithContentDescription("Menu").assertIsDisplayed().assertHasClickAction()
        saveScreenshot("03_editor_edit_light.png")
    }

    @Test
    fun renderEditorPreviewLight() {
        requireScreenshots()
        val noteId = seedVault()
        composeRule.setContent {
            rootViewRef = LocalView.current.rootView
            KapsulaTheme(darkTheme = false) {
                EditorScreen(
                    repo = repo,
                    importExport = importExport,
                    noteId = noteId,
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithContentDescription("Edit note").performClick()
        composeRule.onNodeWithContentDescription("Done editing").performClick()
        composeRule.onNodeWithText("Note").assertIsDisplayed()
        saveScreenshot("04_editor_preview_light.png")
    }

    @Test
    fun renderSettingsLight() {
        requireScreenshots()
        seedVault()
        composeRule.setContent {
            rootViewRef = LocalView.current.rootView
            KapsulaTheme(darkTheme = false) {
                SettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    importExport = importExport,
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithText("Sync").performClick()
        composeRule.onNodeWithText("My server").performClick()
        composeRule.onNodeWithText("Test").assertIsDisplayed().assertHasClickAction()
        composeRule.onNodeWithText("Save").assertIsDisplayed().assertHasClickAction()
        saveScreenshot("05_settings_light.png")
    }

    @Test
    fun renderSettingsDark() {
        requireScreenshots()
        seedVault()
        composeRule.setContent {
            rootViewRef = LocalView.current.rootView
            KapsulaTheme(darkTheme = true) {
                SettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    importExport = importExport,
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithText("Sync").performClick()
        composeRule.onNodeWithText("My server").performClick()
        composeRule.onNodeWithText("Test").assertIsDisplayed().assertHasClickAction()
        composeRule.onNodeWithText("Save").assertIsDisplayed().assertHasClickAction()
        saveScreenshot("06_settings_dark.png")
    }
}
