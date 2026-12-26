package app.kapsula.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import app.kapsula.data.AppPreferences
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class AppearanceSettingsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("kapsula_app_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun appearanceSectionShowsLanguageAndThemeOptionsAndPersistsSelection() {
        var changedLanguage: String? = null
        var changedTheme: String? = null

        composeRule.setContent {
            MaterialTheme {
                AppearanceSettingsSection(
                    onLanguageChange = { changedLanguage = it },
                    onThemeChange = { changedTheme = it }
                )
            }
        }

        composeRule.onNodeWithText("Language").assertExists()
        composeRule.onNodeWithTag("appearance_language_ru").performScrollTo().performClick()
        assertEquals("ru", changedLanguage)
        assertEquals("ru", AppPreferences.getLanguage(context))

        composeRule.onNodeWithText("Theme").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Dark").performScrollTo().performClick()
        assertEquals(AppPreferences.THEME_DARK, changedTheme)
        assertEquals(AppPreferences.THEME_DARK, AppPreferences.getThemeMode(context))

        composeRule.onNodeWithTag("appearance_theme_light").performScrollTo().performClick()
        assertEquals(AppPreferences.THEME_LIGHT, changedTheme)
    }

    @Test
    fun languagePickerListsAllTranslatedLocalesAndPersistsThem() {
        var changedLanguage: String? = null

        composeRule.setContent {
            MaterialTheme {
                AppearanceSettingsSection(
                    onLanguageChange = { changedLanguage = it },
                    onThemeChange = {}
                )
            }
        }

        AppPreferences.languageLabels.forEach { (code, label) ->
            composeRule.onNodeWithTag("appearance_language_" + code).performScrollTo().assertExists()
            composeRule.onNodeWithText(label).performScrollTo().assertExists()
        }

        composeRule.onNodeWithTag("appearance_language_de").performScrollTo().performClick()
        assertEquals("de", changedLanguage)
        assertEquals("de", AppPreferences.getLanguage(context))

        composeRule.onNodeWithTag("appearance_language_ja").performScrollTo().performClick()
        assertEquals("ja", changedLanguage)
        assertEquals("ja", AppPreferences.getLanguage(context))

        composeRule.onNodeWithTag("appearance_language_pt-BR").performScrollTo().performClick()
        assertEquals("pt-BR", changedLanguage)
        assertEquals("pt-BR", AppPreferences.getLanguage(context))
    }
}
