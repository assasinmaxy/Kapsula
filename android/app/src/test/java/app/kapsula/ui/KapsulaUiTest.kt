package app.kapsula.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.fragment.app.FragmentActivity
import org.robolectric.Robolectric
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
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
        db.close()
    }

    @Test
    fun lockScreenShowsOnboardingOnFirstLaunch() {
        val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        composeRule.setContent {
            MaterialTheme {
                LockScreen(activity = activity, crypto = crypto, onUnlocked = {})
            }
        }
        composeRule.onNodeWithText("Добро пожаловать в Капсулу").assertIsDisplayed()
        composeRule.onNodeWithText("Создать новое хранилище").assertIsDisplayed()
        composeRule.onNodeWithText("Восстановить по ключу").assertIsDisplayed()
    }

    @Test
    fun mainScreenDisplaysFoldersNotesAndSearch() {
        crypto.generateAndSaveNewMasterKey()
        runBlocking {
            repo.createFolder(null, "Личное")
            repo.createNote(null, "Добро пожаловать", "• Первый пункт\nhttps://example.com")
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

        composeRule.onNodeWithText("Капсула").assertIsDisplayed()
        composeRule.onNodeWithText("Личное").assertIsDisplayed()
        composeRule.onNodeWithText("Добро пожаловать").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Поиск").performClick()
        composeRule.onNodeWithText("Поиск по заметкам...").assertIsDisplayed()
    }

    @Test
    fun editorScreenTogglesPreviewAndShowsProperties() {
        crypto.generateAndSaveNewMasterKey()
        val noteId = runBlocking {
            repo.createNote(null, "Тест", "# Заголовок\n**Жирный** и https://openclaw.ai").id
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

        composeRule.onNodeWithText("Редактор").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Переключить режим").performClick()
        composeRule.onNodeWithText("Просмотр").assertIsDisplayed()
        composeRule.onNodeWithText("Заголовок").assertIsDisplayed()
    }

    @Test
    fun settingsScreenDisplaysSections() {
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

        composeRule.onNodeWithText("Настройки").assertIsDisplayed()
        composeRule.onNodeWithText("Синхронизация с сервером").assertIsDisplayed()
        composeRule.onNodeWithText("Безопасность и бэкапы").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Ключ шифрования (для нового устройства)").performScrollTo().assertIsDisplayed()
    }
}
