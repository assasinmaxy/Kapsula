package app.kapsula.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.R
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import app.kapsula.export.ImportExportManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
        // Do not close the in-memory DB: Compose collectAsState Room flows are
        // disposed asynchronously after the test and would hit a closed pool.
    }

    private fun assertAllInfographicContentDisplayed() {
        composeRule.onNodeWithTag(KeysAndAccessTestTags.SCREEN).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_intro))
            .performScrollTo()
            .assertIsDisplayed()

        // Card 1: App + pill flow
        composeRule.onNodeWithTag(KeysAndAccessTestTags.CARD_APP).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_app_title))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_app_subtitle))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_pill_pin))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_pill_unlock))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_app_body))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_app_forgot))
            .performScrollTo()
            .assertIsDisplayed()

        // Card 2: Database + pill flow + "What is required to decrypt the database" block
        composeRule.onNodeWithTag(KeysAndAccessTestTags.CARD_DATABASE).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_db_title))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_pill_vault_key))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_pill_vault_password))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_pill_notes))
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
        composeRule.onNodeWithText(context.getString(R.string.keys_access_db_not_needed_body))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_db_warning))
            .performScrollTo()
            .assertIsDisplayed()

        // Card 3: Sync (Cloud + My server)
        composeRule.onNodeWithTag(KeysAndAccessTestTags.CARD_SYNC).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_sync_title))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(KeysAndAccessTestTags.CLOUD_BLOCK).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_cloud_title))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_pill_cloud_auth))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_cloud_body))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(KeysAndAccessTestTags.SERVER_BLOCK).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_server_title))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_pill_server_token))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_server_body))
            .performScrollTo()
            .assertIsDisplayed()

        // Main rule banner
        composeRule.onNodeWithTag(KeysAndAccessTestTags.MAIN_RULE).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_main_rule_title))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.keys_access_main_rule_body))
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun rendersAllBlocksAndPillsInDarkTheme() {
        var paletteInComposition: KeysAccessColors? = null
        composeRule.setContent {
            KapsulaTheme(darkTheme = true) {
                paletteInComposition = KeysAccessPalette()
                KeysAndAccessSection(focusTarget = KeysAccessFocusTarget.DATABASE)
            }
        }

        assertEquals(Color(0xFF0B1220), paletteInComposition?.screenBg)
        assertEquals(Color(0xFF19E3B1), paletteInComposition?.dbAccent)
        assertAllInfographicContentDisplayed()
    }

    @Test
    fun rendersAllBlocksAndPillsInLightTheme() {
        var paletteInComposition: KeysAccessColors? = null
        composeRule.setContent {
            KapsulaTheme(darkTheme = false) {
                paletteInComposition = KeysAccessPalette()
                KeysAndAccessSection(focusTarget = KeysAccessFocusTarget.APP)
            }
        }

        assertEquals(Color(0xFFF4F7FB), paletteInComposition?.screenBg)
        assertEquals(Color(0xFF0D9488), paletteInComposition?.dbAccent)
        assertAllInfographicContentDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "en-w411dp-h900dp-xxhdpi")
    fun rendersCloudAndServerSideBySideOnWideScreen() {
        composeRule.setContent {
            KapsulaTheme(darkTheme = true) {
                KeysAndAccessSection()
            }
        }

        assertAllInfographicContentDisplayed()
        composeRule.onNodeWithTag(KeysAndAccessTestTags.CARD_SYNC).performScrollTo()
        val cloudBounds = composeRule.onNodeWithTag(KeysAndAccessTestTags.CLOUD_BLOCK)
            .fetchSemanticsNode().boundsInRoot
        val serverBounds = composeRule.onNodeWithTag(KeysAndAccessTestTags.SERVER_BLOCK)
            .fetchSemanticsNode().boundsInRoot

        assertTrue("Expected non-zero Cloud width", cloudBounds.width > 0f)
        assertTrue("Expected non-zero Server width", serverBounds.width > 0f)
        assertEquals(cloudBounds.top, serverBounds.top, 2f)
        assertTrue(
            "Expected Cloud to appear to the left of Server on wide screens",
            cloudBounds.right <= serverBounds.left + 1f
        )
    }

    @Test
    fun stacksCloudAndServerVerticallyOnNarrowWidth() {
        composeRule.setContent {
            KapsulaTheme(darkTheme = false) {
                Box(modifier = Modifier.width(280.dp).height(800.dp)) {
                    KeysAndAccessSection()
                }
            }
        }

        assertAllInfographicContentDisplayed()
        composeRule.onNodeWithTag(KeysAndAccessTestTags.CARD_SYNC).performScrollTo()
        val cloudBounds = composeRule.onNodeWithTag(KeysAndAccessTestTags.CLOUD_BLOCK)
            .fetchSemanticsNode().boundsInRoot
        val serverBounds = composeRule.onNodeWithTag(KeysAndAccessTestTags.SERVER_BLOCK)
            .fetchSemanticsNode().boundsInRoot

        assertTrue("Expected non-zero Cloud width", cloudBounds.width > 0f)
        assertTrue("Expected non-zero Server width", serverBounds.width > 0f)
        assertTrue(
            "Expected Cloud to stack above Server on narrow screens",
            cloudBounds.bottom <= serverBounds.top + 1f
        )
    }

    @Test
    @Config(sdk = [34], qualifiers = "en-w320dp-h800dp-xxhdpi")
    fun stacksCloudAndServerVerticallyOn320dpDevice() {
        composeRule.setContent {
            KapsulaTheme(darkTheme = true) {
                KeysAndAccessSection()
            }
        }

        assertAllInfographicContentDisplayed()
        composeRule.onNodeWithTag(KeysAndAccessTestTags.CARD_SYNC).performScrollTo()
        val cloudBounds = composeRule.onNodeWithTag(KeysAndAccessTestTags.CLOUD_BLOCK)
            .fetchSemanticsNode().boundsInRoot
        val serverBounds = composeRule.onNodeWithTag(KeysAndAccessTestTags.SERVER_BLOCK)
            .fetchSemanticsNode().boundsInRoot

        assertTrue(
            "Expected Cloud to stack above Server on w320dp screens",
            cloudBounds.bottom <= serverBounds.top + 1f
        )
    }

    @Test
    @Config(sdk = [34], qualifiers = "en-w411dp-h900dp-xxhdpi")
    fun stacksCloudAndServerVerticallyWhenFontScaleIsLarge() {
        composeRule.setContent {
            KapsulaTheme(darkTheme = false) {
                val baseDensity = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density = baseDensity.density, fontScale = 1.5f)
                ) {
                    KeysAndAccessSection()
                }
            }
        }

        assertAllInfographicContentDisplayed()
        composeRule.onNodeWithTag(KeysAndAccessTestTags.CARD_SYNC).performScrollTo()
        val cloudBounds = composeRule.onNodeWithTag(KeysAndAccessTestTags.CLOUD_BLOCK)
            .fetchSemanticsNode().boundsInRoot
        val serverBounds = composeRule.onNodeWithTag(KeysAndAccessTestTags.SERVER_BLOCK)
            .fetchSemanticsNode().boundsInRoot

        assertTrue(
            "Expected Cloud to stack above Server when fontScale > 1.25f",
            cloudBounds.bottom <= serverBounds.top + 1f
        )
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

        assertAllInfographicContentDisplayed()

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

        composeRule.onNodeWithTag(KeysAndAccessTestTags.CARD_APP).assertIsDisplayed()
        composeRule.onNodeWithTag(KeysAndAccessTestTags.CLOUD_BLOCK).performScrollTo().assertIsDisplayed()
        assertAllInfographicContentDisplayed()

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

        composeRule.onNodeWithTag(KeysAndAccessTestTags.CARD_APP).assertIsDisplayed()
        composeRule.onNodeWithTag(KeysAndAccessTestTags.SERVER_BLOCK).performScrollTo().assertIsDisplayed()
        assertAllInfographicContentDisplayed()

        composeRule.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        composeRule.onNodeWithTag(KeysAndAccessTestTags.SERVER_HINT_LINK)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "en-w360dp-h640dp-xxhdpi")
    fun doesNotAutoScrollWhenOpenedWithCloudOrServerFocusTarget() {
        composeRule.setContent {
            KapsulaTheme(darkTheme = false) {
                KeysAndAccessSection(focusTarget = KeysAccessFocusTarget.SERVER)
            }
        }

        val appTop = composeRule.onNodeWithTag(KeysAndAccessTestTags.CARD_APP)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot.top
        assertTrue(
            "Expected top card to remain near the top without auto-scroll, got top=$appTop",
            appTop >= 0f && appTop < 260f
        )
    }
}
