package app.kapsula.ui

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class PasswordFieldsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun passwordKeyboardOptionsUsesPasswordTypeAndDisablesAutoCorrect() {
        val defaultOptions = passwordKeyboardOptions()
        assertEquals(KeyboardType.Password, defaultOptions.keyboardType)
        assertEquals(ImeAction.Default, defaultOptions.imeAction)
        assertEquals(false, defaultOptions.autoCorrectEnabled)

        val pinOptions = passwordKeyboardOptions(
            keyboardType = KeyboardType.NumberPassword,
            imeAction = ImeAction.Done
        )
        assertEquals(KeyboardType.NumberPassword, pinOptions.keyboardType)
        assertEquals(ImeAction.Done, pinOptions.imeAction)
        assertEquals(false, pinOptions.autoCorrectEnabled)
    }

    @Test
    fun isPasswordMismatchReturnsTrueOnlyWhenBothNonEmptyAndDifferent() {
        assertFalse(isPasswordMismatch("", ""))
        assertFalse(isPasswordMismatch("secret", ""))
        assertFalse(isPasswordMismatch("", "secret"))
        assertFalse(isPasswordMismatch("secret", "secret"))
        assertTrue(isPasswordMismatch("secret1", "secret2"))
    }

    @Test
    fun passwordTextFieldTogglesVisibilityAndUpdatesPasswordSemantics() {
        composeRule.setContent {
            KapsulaTheme(darkTheme = false) {
                PasswordTextField(
                    value = "secret123",
                    onValueChange = {},
                    label = { Text("Password") }
                )
            }
        }

        val hasPasswordSemantics = SemanticsMatcher.keyIsDefined(SemanticsProperties.Password)
        composeRule.onAllNodes(hasPasswordSemantics).assertCountEquals(1)
        composeRule.onNodeWithContentDescription("Show password").assertIsDisplayed().performClick()

        composeRule.onAllNodes(hasPasswordSemantics).assertCountEquals(0)
        composeRule.onNodeWithContentDescription("Hide password").assertIsDisplayed().performClick()

        composeRule.onAllNodes(hasPasswordSemantics).assertCountEquals(1)
    }

    @Test
    fun passwordTextFieldSetsErrorSemanticsOnMismatchAndClearsOnMatch() {
        var mismatch by mutableStateOf(true)
        composeRule.setContent {
            KapsulaTheme(darkTheme = true) {
                PasswordTextField(
                    value = "secret1",
                    onValueChange = {},
                    label = { Text("Password") },
                    isMismatch = mismatch
                )
            }
        }

        val hasErrorSemantics = SemanticsMatcher.keyIsDefined(SemanticsProperties.Error)
        composeRule.onAllNodes(hasErrorSemantics).assertCountEquals(1)

        mismatch = false
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasErrorSemantics).assertCountEquals(0)
    }

    @Test
    fun cloudSyncRegisterShowsErrorOnMismatchAndClearsWhenPasswordsMatch() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("kapsula_secure_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        val db = Room.inMemoryDatabaseBuilder(context, KapsulaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val crypto = CryptoManager(context, useKeyStore = false)
            val repo = VaultRepository(context, crypto, db)

            composeRule.setContent {
                KapsulaTheme(darkTheme = true) {
                    CloudSyncPanel(
                        crypto = crypto,
                        repo = repo,
                        busy = false,
                        onBusyChange = {},
                        onStatusMessage = {}
                    )
                }
            }

            composeRule.onNodeWithText("Register").performClick()
            composeRule.onAllNodesWithContentDescription("Show password").assertCountEquals(2)

            composeRule.onNodeWithText("Password").performTextReplacement("pass1234")
            composeRule.onNodeWithText("Repeat password").performTextReplacement("pass9999")

            val hasErrorSemantics = SemanticsMatcher.keyIsDefined(SemanticsProperties.Error)
            composeRule.onAllNodes(hasErrorSemantics).assertCountEquals(2)

            composeRule.onNodeWithText("Repeat password").performTextReplacement("pass1234")
            composeRule.onAllNodes(hasErrorSemantics).assertCountEquals(0)
        } finally {
            // Do not close the in-memory DB: Compose collectAsState Room flows are
            // disposed asynchronously after the test and would hit a closed pool.
        }
    }
}
