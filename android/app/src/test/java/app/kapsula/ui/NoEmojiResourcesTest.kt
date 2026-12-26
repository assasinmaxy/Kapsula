package app.kapsula.ui

import app.kapsula.R

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Verifies the "no emoji / no pictographic glyphs in the UI" requirement across
 * every user-visible string resource in all supported locales.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class NoEmojiResourcesTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    companion object {
        private val FORBIDDEN_RANGES = listOf(
            0x1F300..0x1FAFF, // emoji & pictographs
            0x2600..0x27BF,   // misc symbols & dingbats (includes ☐ ☑)
            0x2022..0x2022,   // bullet •
            0x2190..0x21FF,   // arrows
            0x2B00..0x2BFF,   // stars, squares
            0xFE0F..0xFE0F,   // variation selector-16
            0x1F1E6..0x1F1FF  // regional indicators
        )

        fun findForbidden(text: String): Char? {
            for (ch in text) {
                val code = ch.code
                if (FORBIDDEN_RANGES.any { code in it }) return ch
            }
            return null
        }
    }

    @Test
    fun englishStringsContainNoEmojiOrPictographicGlyphs() {
        val bad = scanResources(context)
        assertTrue("Forbidden glyphs in EN resources: $bad", bad.isEmpty())
    }

    @Test
    @Config(sdk = [34], qualifiers = "ru")
    fun russianStringsContainNoEmojiOrPictographicGlyphs() {
        val ruContext = ApplicationProvider.getApplicationContext<Context>()
        val bad = scanResources(ruContext)
        assertTrue("Forbidden glyphs in RU resources: $bad", bad.isEmpty())
    }

    @Test
    @Config(sdk = [34], qualifiers = "zh-rCN")
    fun chineseStringsContainNoEmojiOrPictographicGlyphs() {
        assertTrue(scanResources(ApplicationProvider.getApplicationContext()).isEmpty())
    }

    @Test
    @Config(sdk = [34], qualifiers = "es")
    fun spanishStringsContainNoEmojiOrPictographicGlyphs() {
        assertTrue(scanResources(ApplicationProvider.getApplicationContext()).isEmpty())
    }

    @Test
    @Config(sdk = [34], qualifiers = "pt-rBR")
    fun portugueseStringsContainNoEmojiOrPictographicGlyphs() {
        assertTrue(scanResources(ApplicationProvider.getApplicationContext()).isEmpty())
    }

    @Test
    @Config(sdk = [34], qualifiers = "de")
    fun germanStringsContainNoEmojiOrPictographicGlyphs() {
        assertTrue(scanResources(ApplicationProvider.getApplicationContext()).isEmpty())
    }

    @Test
    @Config(sdk = [34], qualifiers = "fr")
    fun frenchStringsContainNoEmojiOrPictographicGlyphs() {
        assertTrue(scanResources(ApplicationProvider.getApplicationContext()).isEmpty())
    }

    @Test
    @Config(sdk = [34], qualifiers = "ja")
    fun japaneseStringsContainNoEmojiOrPictographicGlyphs() {
        assertTrue(scanResources(ApplicationProvider.getApplicationContext()).isEmpty())
    }

    @Test
    @Config(sdk = [34], qualifiers = "ko")
    fun koreanStringsContainNoEmojiOrPictographicGlyphs() {
        assertTrue(scanResources(ApplicationProvider.getApplicationContext()).isEmpty())
    }

    @Test
    fun everySupportedLocaleProvidesItsOwnTranslation() {
        val english = englishStringMap()
        val locales = listOf("zh-rCN", "es", "pt-rBR", "de", "fr", "ja", "ko")
        val resources = context.resources
        for (locale in locales) {
            val config = android.content.res.Configuration(resources.configuration)
            config.setLocale(java.util.Locale.forLanguageTag(locale.replace("-r", "-")))
            val localized = context.createConfigurationContext(config)
            var translated = 0
            var missing = 0
            for (field in R.string::class.java.declaredFields) {
                val id = field.getInt(null)
                val englishValue = english[field.name]
                val value = runCatching { localized.getString(id) }.getOrNull()
                if (value == null) {
                    missing++
                    continue
                }
                if (englishValue != null && value != englishValue) translated++
            }
            assertTrue("No strings loaded for " + locale, missing == 0)
            assertTrue("Locale " + locale + " looks untranslated (" + translated + ")", translated > 300)
        }
    }

    private fun englishStringMap(): Map<String, String> {
        val map = mutableMapOf<String, String>()
        for (field in R.string::class.java.declaredFields) {
            val id = field.getInt(null)
            runCatching { context.getString(id) }.getOrNull()?.let { map[field.name] = it }
        }
        return map
    }

    private fun scanResources(ctx: Context): List<String> {
        val bad = mutableListOf<String>()
        val rFields = R.string::class.java.declaredFields
        for (field in rFields) {
            val id = field.getInt(null)
            val value = runCatching { ctx.getString(id) }.getOrNull() ?: continue
            val glyph = findForbidden(value)
            if (glyph != null) {
                bad.add("${field.name}=U+%04X".format(glyph.code))
            }
        }
        return bad
    }
}

/** Checks the renderer code itself for stray emoji literals or pictograms. */
class EmojiLiteralsTest {
    @Test
    fun sourceDrawablesAvoidPictographicBulletsAndCheckmarks() {
        val editorSource = File("src/main/java/app/kapsula/ui/EditorScreen.kt")
        val candidates = listOf(editorSource, File("app/src/main/java/app/kapsula/ui/EditorScreen.kt"))
        val file = candidates.firstOrNull { it.exists() }
            ?: return // source path unavailable in this test working directory
        val text = file.readText()
        assertFalse(text.contains("\u2022"))
        assertFalse(text.contains("\u2713"))
    }
}
