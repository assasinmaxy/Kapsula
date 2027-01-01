package app.kapsula.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.R
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class TextWrappingLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: KapsulaDatabase
    private lateinit var crypto: CryptoManager
    private lateinit var repo: VaultRepository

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
    }

    @After
    fun tearDown() {
        // Do not close the in-memory DB: Compose collectAsState Room flows are
        // disposed asynchronously after the test and would hit a closed pool.
    }

    private fun assertNoMidWordShortWrap(text: String, requireMinLineChars: Int = 0) {
        val node = composeRule.onNodeWithText(text, useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
            .fetchSemanticsNode()
        assertNoMidWordShortWrap(node, text, requireMinLineChars)
    }

    private fun assertNoMidWordShortWrap(
        node: SemanticsNode,
        label: String,
        requireMinLineChars: Int = 0
    ) {
        val results = mutableListOf<TextLayoutResult>()
        val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)
        assertNotNull("Expected GetTextLayoutResult on '$label'", action)
        val ok = action!!.action?.invoke(results) == true
        assertTrue("GetTextLayoutResult failed for '$label'", ok && results.isNotEmpty())

        val layout = results.first()
        val anyEllipsized = (0 until layout.lineCount).any { layout.isLineEllipsized(it) }
        assertFalse(
            "Text '$label' was ellipsized (lines=${layout.lineCount}, size=${layout.size})",
            anyEllipsized
        )
        val text = layout.layoutInput.text.text
        if (layout.lineCount > 1) {
            for (line in 0 until layout.lineCount) {
                val start = layout.getLineStart(line)
                val end = layout.getLineEnd(line).coerceAtMost(text.length)
                val lineStr = text.substring(start, end).trimEnd()
                if (line < layout.lineCount - 1 && end > start && end < text.length) {
                    val prevChar = text[end - 1]
                    val nextChar = text[end]
                    val isCjkBreak = prevChar.code >= 0x2E80 || nextChar.code >= 0x2E80
                    val midWordBreak = !isCjkBreak && prevChar.isLetter() && nextChar.isLetter()
                    assertFalse(
                        "Mid-word break in '$label' line $line ('$lineStr' / '${text.substring(end)}'): full='$text'",
                        midWordBreak
                    )
                }
                if (requireMinLineChars > 0) {
                    val nonSpaceCount = lineStr.count { !it.isWhitespace() }
                    assertTrue(
                        "Short line ($nonSpaceCount chars: '$lineStr') in '$label' full='$text'",
                        nonSpaceCount >= requireMinLineChars || text.length < requireMinLineChars
                    )
                }
            }
        }
    }

    private fun verifyCloudRegistrationAndSignInLinksAt360dp() {
        composeRule.setContent {
            MaterialTheme {
                Box(modifier = Modifier.width(360.dp)) {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        CloudSyncPanel(
                            crypto = crypto,
                            repo = repo,
                            busy = false,
                            onBusyChange = {},
                            onStatusMessage = {}
                        )
                    }
                }
            }
        }

        val registerText = context.getString(R.string.cloud_register)
        val forgotText = context.getString(R.string.cloud_forgot_password)
        assertNoMidWordShortWrap(registerText, requireMinLineChars = 3)
        assertNoMidWordShortWrap(forgotText, requireMinLineChars = 3)

        composeRule.onNodeWithText(registerText).performClick()

        val privacyText = context.getString(R.string.about_privacy_policy)
        val termsText = context.getString(R.string.about_terms_of_use)
        val consentText = context.getString(R.string.cloud_consent_checkbox)

        assertNoMidWordShortWrap(consentText)
        assertNoMidWordShortWrap(privacyText, requireMinLineChars = 4)
        assertNoMidWordShortWrap(termsText, requireMinLineChars = 4)

        val privacyBounds = composeRule.onNodeWithTag(CLOUD_PRIVACY_POLICY_LINK_TAG)
            .performScrollTo()
            .getUnclippedBoundsInRoot()
        val termsBounds = composeRule.onNodeWithTag(CLOUD_TERMS_LINK_TAG)
            .performScrollTo()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Privacy policy (${privacyBounds.bottom}) must be stacked cleanly above Terms (${termsBounds.top})",
            privacyBounds.bottom <= termsBounds.top + 1.dp
        )
        val privacyWidth = privacyBounds.right - privacyBounds.left
        val termsWidth = termsBounds.right - termsBounds.left
        assertTrue(
            "Legal link width must use full available column ($privacyWidth)",
            privacyWidth >= 200.dp
        )
        assertTrue(
            "Legal link width must use full available column ($termsWidth)",
            termsWidth >= 200.dp
        )
    }

    private fun verifySelfHostedButtonsAt320dp() {
        composeRule.setContent {
            MaterialTheme {
                Box(modifier = Modifier.width(320.dp)) {
                    SelfHostedSyncSettingsScreen(
                        crypto = crypto,
                        repo = repo,
                        scope = rememberCoroutineScope(),
                        selfHostedSyncEnabled = true,
                        onSelfHostedSyncEnabledChange = {},
                        syncEnabled = true,
                        onSyncEnabledChange = {},
                        serverHost = "notes.example.com",
                        onServerHostChange = {},
                        serverPort = "8443",
                        onServerPortChange = {},
                        serverToken = "sample-token-123",
                        onServerTokenChange = {},
                        connectionStatus = null,
                        onConnectionStatusChange = {},
                        busy = false,
                        onBusyChange = {},
                        onLaunchSaveEncryptedDb = {}
                    )
                }
            }
        }

        assertNoMidWordShortWrap(context.getString(R.string.server_token_generate), requireMinLineChars = 4)
        assertNoMidWordShortWrap(context.getString(R.string.server_token_copy), requireMinLineChars = 4)
        assertNoMidWordShortWrap(context.getString(R.string.test_connection), requireMinLineChars = 4)
        assertNoMidWordShortWrap(context.getString(R.string.save), requireMinLineChars = 4)
    }

    @Test
    @Config(sdk = [34], qualifiers = "en")
    fun registrationLinksAndButtonsWrapCleanly_en() {
        verifyCloudRegistrationAndSignInLinksAt360dp()
    }

    @Test
    @Config(sdk = [34], qualifiers = "ru")
    fun registrationLinksAndButtonsWrapCleanly_ru() {
        verifyCloudRegistrationAndSignInLinksAt360dp()
    }

    @Test
    @Config(sdk = [34], qualifiers = "de")
    fun registrationLinksAndButtonsWrapCleanly_de() {
        verifyCloudRegistrationAndSignInLinksAt360dp()
    }

    @Test
    @Config(sdk = [34], qualifiers = "es")
    fun registrationLinksAndButtonsWrapCleanly_es() {
        verifyCloudRegistrationAndSignInLinksAt360dp()
    }

    @Test
    @Config(sdk = [34], qualifiers = "fr")
    fun registrationLinksAndButtonsWrapCleanly_fr() {
        verifyCloudRegistrationAndSignInLinksAt360dp()
    }

    @Test
    @Config(sdk = [34], qualifiers = "pt-rBR")
    fun registrationLinksAndButtonsWrapCleanly_ptBr() {
        verifyCloudRegistrationAndSignInLinksAt360dp()
    }

    @Test
    @Config(sdk = [34], qualifiers = "ja")
    fun registrationLinksAndButtonsWrapCleanly_ja() {
        verifyCloudRegistrationAndSignInLinksAt360dp()
    }

    @Test
    @Config(sdk = [34], qualifiers = "ko")
    fun registrationLinksAndButtonsWrapCleanly_ko() {
        verifyCloudRegistrationAndSignInLinksAt360dp()
    }

    @Test
    @Config(sdk = [34], qualifiers = "zh-rCN")
    fun registrationLinksAndButtonsWrapCleanly_zhCn() {
        verifyCloudRegistrationAndSignInLinksAt360dp()
    }

    @Test
    @Config(sdk = [34], qualifiers = "ru")
    fun selfHostedActionButtonsDoNotBreakWordsOn320dp_ru() {
        verifySelfHostedButtonsAt320dp()
    }

    @Test
    @Config(sdk = [34], qualifiers = "de")
    fun selfHostedActionButtonsDoNotBreakWordsOn320dp_de() {
        verifySelfHostedButtonsAt320dp()
    }

    @Test
    @Config(sdk = [34], qualifiers = "fr")
    fun selfHostedActionButtonsDoNotBreakWordsOn320dp_fr() {
        verifySelfHostedButtonsAt320dp()
    }
}
