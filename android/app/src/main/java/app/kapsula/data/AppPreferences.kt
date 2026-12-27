package app.kapsula.data

import android.content.Context
import android.content.res.Configuration
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * User-selected appearance preferences (language and theme mode), persisted in
 * a small dedicated shared preferences file so they are available from
 * `Activity.attachBaseContext` before Compose or CryptoManager initialize.
 */
object AppPreferences {
    private const val PREFS_NAME = "kapsula_app_prefs"
    private const val KEY_LANGUAGE = "language_code"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_LANGUAGE_INITIALIZED = "language_initialized"
    private const val KEY_ALLOW_CHECKLIST_TOGGLE_IN_PREVIEW = "allow_checklist_toggle_in_preview"

    const val LANGUAGE_SYSTEM = ""
    const val LANGUAGE_ENGLISH = "en"
    const val LANGUAGE_RUSSIAN = "ru"
    const val LANGUAGE_CHINESE = "zh-CN"
    const val LANGUAGE_SPANISH = "es"
    const val LANGUAGE_PORTUGUESE = "pt-BR"
    const val LANGUAGE_GERMAN = "de"
    const val LANGUAGE_FRENCH = "fr"
    const val LANGUAGE_JAPANESE = "ja"
    const val LANGUAGE_KOREAN = "ko"

    /** Endonyms shown in the language picker; identical in every locale. */
    val languageLabels: List<Pair<String, String>> = listOf(
        LANGUAGE_ENGLISH to "English",
        LANGUAGE_RUSSIAN to "\u0420\u0443\u0441\u0441\u043a\u0438\u0439",
        LANGUAGE_CHINESE to "\u4e2d\u6587 (\u7b80\u4f53)",
        LANGUAGE_SPANISH to "Espa\u00f1ol",
        LANGUAGE_PORTUGUESE to "Portugu\u00eas (Brasil)",
        LANGUAGE_GERMAN to "Deutsch",
        LANGUAGE_FRENCH to "Fran\u00e7ais",
        LANGUAGE_JAPANESE to "\u65e5\u672c\u8a9e",
        LANGUAGE_KOREAN to "\ud55c\uad6d\uc5b4"
    )

    const val THEME_SYSTEM = "system"
    const val THEME_DARK = "dark"
    const val THEME_LIGHT = "light"

    private val _themeModeFlow = MutableStateFlow(THEME_SYSTEM)
    val themeModeFlow: StateFlow<String> = _themeModeFlow.asStateFlow()

    private val _languageFlow = MutableStateFlow(LANGUAGE_SYSTEM)
    val languageFlow: StateFlow<String> = _languageFlow.asStateFlow()

    private val _allowChecklistToggleInPreviewFlow = MutableStateFlow(true)
    val allowChecklistToggleInPreviewFlow: StateFlow<Boolean> =
        _allowChecklistToggleInPreviewFlow.asStateFlow()

    private var initializedFor: Context? = null

    fun ensureInitialized(context: Context) {
        val appContext = context.applicationContext ?: context
        if (initializedFor === appContext) return
        initializedFor = appContext
        _themeModeFlow.value = getThemeMode(appContext)
        _languageFlow.value = getLanguage(appContext)
        _allowChecklistToggleInPreviewFlow.value = getAllowChecklistToggleInPreview(appContext)
    }

    fun refreshAllowChecklistToggleInPreview(context: Context): Boolean {
        val value = getAllowChecklistToggleInPreview(context)
        _allowChecklistToggleInPreviewFlow.value = value
        return value
    }

    /** Languages offered by the in-app picker (system + explicit locales). */
    val supportedLanguages: List<Pair<String, String>> = languageLabels
    val supportedLanguageCodes: List<String> = languageLabels.map { it.first }

    private fun prefs(context: Context) =
        (context.applicationContext ?: context).getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getLanguage(context: Context): String =
        prefs(context).getString(KEY_LANGUAGE, LANGUAGE_SYSTEM) ?: LANGUAGE_SYSTEM

    fun setLanguage(context: Context, code: String) {
        val normalized = normalizeLanguage(code)
        prefs(context).edit()
            .putString(KEY_LANGUAGE, normalized)
            .putBoolean(KEY_LANGUAGE_INITIALIZED, true)
            .apply()
        _languageFlow.value = normalized
    }

    fun getThemeMode(context: Context): String =
        normalizeThemeMode(prefs(context).getString(KEY_THEME_MODE, THEME_SYSTEM))

    fun setThemeMode(context: Context, mode: String) {
        val normalized = normalizeThemeMode(mode)
        prefs(context).edit().putString(KEY_THEME_MODE, normalized).apply()
        _themeModeFlow.value = normalized
    }

    fun getAllowChecklistToggleInPreview(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ALLOW_CHECKLIST_TOGGLE_IN_PREVIEW, true)

    fun setAllowChecklistToggleInPreview(context: Context, allowed: Boolean) {
        prefs(context).edit().putBoolean(KEY_ALLOW_CHECKLIST_TOGGLE_IN_PREVIEW, allowed).apply()
        _allowChecklistToggleInPreviewFlow.value = allowed
    }

    fun normalizeLanguage(code: String?): String {
        val clean = code?.trim()?.replace('_', '-').orEmpty()
        if (clean.isEmpty()) return LANGUAGE_SYSTEM
        val lower = clean.lowercase()
        return when {
            lower == "en" || lower.startsWith("en-") -> LANGUAGE_ENGLISH
            lower == "ru" || lower.startsWith("ru-") -> LANGUAGE_RUSSIAN
            lower == "zh" || lower.startsWith("zh-") -> LANGUAGE_CHINESE
            lower == "es" || lower.startsWith("es-") -> LANGUAGE_SPANISH
            lower == "pt" || lower.startsWith("pt-") -> LANGUAGE_PORTUGUESE
            lower == "de" || lower.startsWith("de-") -> LANGUAGE_GERMAN
            lower == "fr" || lower.startsWith("fr-") -> LANGUAGE_FRENCH
            lower == "ja" || lower.startsWith("ja-") -> LANGUAGE_JAPANESE
            lower == "ko" || lower.startsWith("ko-") -> LANGUAGE_KOREAN
            else -> LANGUAGE_SYSTEM
        }
    }

    fun normalizeThemeMode(mode: String?): String = when (mode?.trim()?.lowercase()) {
        THEME_DARK -> THEME_DARK
        THEME_LIGHT -> THEME_LIGHT
        else -> THEME_SYSTEM
    }

    fun resolveDarkTheme(mode: String, systemInDarkTheme: Boolean): Boolean = when (normalizeThemeMode(mode)) {
        THEME_DARK -> true
        THEME_LIGHT -> false
        else -> systemInDarkTheme
    }

    fun localeFor(code: String): Locale? = when (normalizeLanguage(code)) {
        LANGUAGE_ENGLISH -> Locale.forLanguageTag("en")
        LANGUAGE_RUSSIAN -> Locale.forLanguageTag("ru")
        LANGUAGE_CHINESE -> Locale.forLanguageTag("zh-CN")
        LANGUAGE_SPANISH -> Locale.forLanguageTag("es")
        LANGUAGE_PORTUGUESE -> Locale.forLanguageTag("pt-BR")
        LANGUAGE_GERMAN -> Locale.forLanguageTag("de")
        LANGUAGE_FRENCH -> Locale.forLanguageTag("fr")
        LANGUAGE_JAPANESE -> Locale.forLanguageTag("ja")
        LANGUAGE_KOREAN -> Locale.forLanguageTag("ko")
        else -> null
    }

    fun wrapContext(base: Context): Context {
        val locale = localeFor(getLanguage(base)) ?: return base
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }
}
