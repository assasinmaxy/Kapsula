package app.kapsula.ui

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.R
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import app.kapsula.export.ImportExportManager
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class KeysAndAccessUiTest {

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
        crypto.generateAndSaveNewMasterKey()
        repo = VaultRepository(context, crypto, db)
        importExport = ImportExportManager(context, repo)
    }

    @After
    fun tearDown() {
        runCatching { composeRule.waitForIdle() }
        db.close()
    }

    private fun assertAllThreeCardsAndDecryptBlockDisplayed() {
        composeRule.onNodeWithTag(KeysAndAccessTestTags.SCREEN).assertIsDisplayed()

        // Card 1: App
        composeRule.onNodeWithTag(KeysAndAccessTestTags.CARD_APP).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_app_title))
            .performScrollTo()
            .assertIsDisplayed()

        // Card 2: Database + "What is required to decrypt the database" block
        composeRule.onNodeWithTag(KeysAndAccessTestTags.CARD_DATABASE).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_db_title))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(KeysAndAccessTestTags.DECRYPT_REQUIREMENTS)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_db_req_title))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_db_req_archive))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_db_req_key))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_db_req_password))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_db_not_needed_title))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_db_warning))
            .performScrollTo()
            .assertIsDisplayed()

        // Card 3: Sync (Cloud + My server)
        composeRule.onNodeWithTag(KeysAndAccessTestTags.CARD_SYNC).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(KeysAndAccessTestTags.CLOUD_BLOCK).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(KeysAndAccessTestTags.SERVER_BLOCK).performScrollTo().assertIsDisplayed()

        // Main rule banner
        composeRule.onNodeWithTag(KeysAndAccessTestTags.MAIN_RULE).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun opensKeysAndAccessFromSecurityAndBackReturnsToSecurity() {
        composeRule.setContent {
            KapsulaTheme(darkTheme = false) {
                SettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    importExport = importExport,
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.settings_section_security)).performClick()
        composeRule.onNodeWithTag(KeysAndAccessTestTags.SECURITY_ENTRY)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()

        assertAllThreeCardsAndDecryptBlockDisplayed()

        composeRule.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        composeRule.onNodeWithTag(KeysAndAccessTestTags.SECURITY_ENTRY)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun opensKeysAndAccessFromCloudSettingsAndBackReturnsToCloud() {
        composeRule.setContent {
            KapsulaTheme(darkTheme = false) {
                SettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    importExport = importExport,
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.settings_section_sync)).performClick()
        composeRule.onNodeWithTag(SYNC_CLOUD_ROW_TAG).performScrollTo().performClick()

        composeRule.onNodeWithTag(KeysAndAccessTestTags.CLOUD_HINT_LINK)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()

        composeRule.onNodeWithTag(KeysAndAccessTestTags.CLOUD_BLOCK).assertIsDisplayed()
        assertAllThreeCardsAndDecryptBlockDisplayed()

        composeRule.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        composeRule.onNodeWithTag(KeysAndAccessTestTags.CLOUD_HINT_LINK)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun opensKeysAndAccessFromMyServerSettingsAndBackReturnsToMyServer() {
        composeRule.setContent {
            KapsulaTheme(darkTheme = true) {
                SettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    importExport = importExport,
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.settings_section_sync)).performClick()
        composeRule.onNodeWithTag(SYNC_SELF_ROW_TAG).performScrollTo().performClick()

        composeRule.onNodeWithTag(KeysAndAccessTestTags.SERVER_HINT_LINK)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()

        composeRule.onNodeWithTag(KeysAndAccessTestTags.SERVER_BLOCK).assertIsDisplayed()
        assertAllThreeCardsAndDecryptBlockDisplayed()

        composeRule.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        composeRule.onNodeWithTag(KeysAndAccessTestTags.SERVER_HINT_LINK)
            .performScrollTo()
            .assertIsDisplayed()
    }
}
