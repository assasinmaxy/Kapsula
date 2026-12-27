package app.kapsula.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class AppPreferencesTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("kapsula_app_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun normalizeLanguageMapsUnknownToSystem() {
        assertEquals(AppPreferences.LANGUAGE_SYSTEM, AppPreferences.normalizeLanguage(null))
        assertEquals(AppPreferences.LANGUAGE_SYSTEM, AppPreferences.normalizeLanguage(""))
        assertEquals(AppPreferences.LANGUAGE_ENGLISH, AppPreferences.normalizeLanguage("en"))
        assertEquals(AppPreferences.LANGUAGE_ENGLISH, AppPreferences.normalizeLanguage("EN-us"))
        assertEquals(AppPreferences.LANGUAGE_RUSSIAN, AppPreferences.normalizeLanguage("ru"))
        assertEquals(AppPreferences.LANGUAGE_RUSSIAN, AppPreferences.normalizeLanguage("ru-RU"))
        assertEquals(AppPreferences.LANGUAGE_CHINESE, AppPreferences.normalizeLanguage("zh-CN"))
        assertEquals(AppPreferences.LANGUAGE_CHINESE, AppPreferences.normalizeLanguage("zh"))
        assertEquals(AppPreferences.LANGUAGE_SPANISH, AppPreferences.normalizeLanguage("es"))
        assertEquals(AppPreferences.LANGUAGE_SPANISH, AppPreferences.normalizeLanguage("es-419"))
        assertEquals(AppPreferences.LANGUAGE_PORTUGUESE, AppPreferences.normalizeLanguage("pt-BR"))
        assertEquals(AppPreferences.LANGUAGE_PORTUGUESE, AppPreferences.normalizeLanguage("pt"))
        assertEquals(AppPreferences.LANGUAGE_GERMAN, AppPreferences.normalizeLanguage("de"))
        assertEquals(AppPreferences.LANGUAGE_GERMAN, AppPreferences.normalizeLanguage("de-AT"))
        assertEquals(AppPreferences.LANGUAGE_FRENCH, AppPreferences.normalizeLanguage("fr"))
        assertEquals(AppPreferences.LANGUAGE_FRENCH, AppPreferences.normalizeLanguage("fr-CA"))
        assertEquals(AppPreferences.LANGUAGE_JAPANESE, AppPreferences.normalizeLanguage("ja"))
        assertEquals(AppPreferences.LANGUAGE_JAPANESE, AppPreferences.normalizeLanguage("ja-JP"))
        assertEquals(AppPreferences.LANGUAGE_KOREAN, AppPreferences.normalizeLanguage("ko"))
        assertEquals(AppPreferences.LANGUAGE_KOREAN, AppPreferences.normalizeLanguage("ko-KR"))
        assertEquals(AppPreferences.LANGUAGE_SYSTEM, AppPreferences.normalizeLanguage("xx"))
    }

    @Test
    fun languageLabelsCoverEverySupportedLocale() {
        val codes = AppPreferences.supportedLanguageCodes
        assertEquals(
            listOf("en", "ru", "zh-CN", "es", "pt-BR", "de", "fr", "ja", "ko"),
            codes
        )
        assertEquals(codes.size, codes.distinct().size)
        assertTrue(AppPreferences.languageLabels.all { it.second.isNotBlank() })
        assertTrue(AppPreferences.languageLabels.none { it.second == "System default" })
    }

    @Test
    fun normalizeThemeModeMapsUnknownToSystem() {
        assertEquals(AppPreferences.THEME_SYSTEM, AppPreferences.normalizeThemeMode(null))
        assertEquals(AppPreferences.THEME_SYSTEM, AppPreferences.normalizeThemeMode("weird"))
        assertEquals(AppPreferences.THEME_DARK, AppPreferences.normalizeThemeMode("DARK"))
        assertEquals(AppPreferences.THEME_LIGHT, AppPreferences.normalizeThemeMode("light"))
    }

    @Test
    fun resolveDarkThemeFollowsModeAndSystem() {
        assertTrue(AppPreferences.resolveDarkTheme(AppPreferences.THEME_DARK, false))
        assertFalse(AppPreferences.resolveDarkTheme(AppPreferences.THEME_LIGHT, true))
        assertTrue(AppPreferences.resolveDarkTheme(AppPreferences.THEME_SYSTEM, true))
        assertFalse(AppPreferences.resolveDarkTheme(AppPreferences.THEME_SYSTEM, false))
    }

    @Test
    fun localeForSupportedLanguages() {
        assertEquals(Locale.ENGLISH, AppPreferences.localeFor("en"))
        assertEquals("ru", AppPreferences.localeFor("ru")?.language)
        assertEquals("zh", AppPreferences.localeFor("zh-CN")?.language)
        assertEquals("pt", AppPreferences.localeFor("pt-BR")?.language)
        AppPreferences.supportedLanguageCodes.forEach { code ->
            val locale = AppPreferences.localeFor(code)
            assertTrue("missing locale for " + code, locale != null)
            assertTrue("blank locale for " + code, locale!!.language.isNotBlank())
        }
        assertNull(AppPreferences.localeFor(""))
    }

    @Test
    fun persistsLanguageAndThemeAndUpdatesFlows() {
        AppPreferences.ensureInitialized(context)
        AppPreferences.setLanguage(context, "ru")
        AppPreferences.setThemeMode(context, AppPreferences.THEME_DARK)

        assertEquals("ru", AppPreferences.getLanguage(context))
        assertEquals(AppPreferences.THEME_DARK, AppPreferences.getThemeMode(context))
        assertEquals("ru", AppPreferences.languageFlow.value)
        assertEquals(AppPreferences.THEME_DARK, AppPreferences.themeModeFlow.value)

        AppPreferences.setLanguage(context, "xx")
        assertEquals(AppPreferences.LANGUAGE_SYSTEM, AppPreferences.getLanguage(context))
    }

    @Test
    fun wrapContextAppliesRussianLocale() {
        AppPreferences.setLanguage(context, "ru")
        val wrapped = AppPreferences.wrapContext(context)
        assertEquals("ru", wrapped.resources.configuration.locales[0].language)
        assertEquals("ru", Locale.getDefault().language)
        // Reset default locale for other tests
        Locale.setDefault(Locale.ENGLISH)
    }

    @Test
    fun allowChecklistToggleInPreviewDefaultsTrueAndPersists() {
        assertTrue(AppPreferences.getAllowChecklistToggleInPreview(context))
        assertTrue(AppPreferences.refreshAllowChecklistToggleInPreview(context))
        assertTrue(AppPreferences.allowChecklistToggleInPreviewFlow.value)

        AppPreferences.setAllowChecklistToggleInPreview(context, false)
        assertFalse(AppPreferences.getAllowChecklistToggleInPreview(context))
        assertFalse(AppPreferences.allowChecklistToggleInPreviewFlow.value)

        AppPreferences.setAllowChecklistToggleInPreview(context, true)
        assertTrue(AppPreferences.getAllowChecklistToggleInPreview(context))
        assertTrue(AppPreferences.allowChecklistToggleInPreviewFlow.value)
    }
}
