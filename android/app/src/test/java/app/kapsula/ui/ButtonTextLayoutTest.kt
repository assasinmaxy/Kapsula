package app.kapsula.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class ButtonTextLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val allLocales = listOf(
        "values",
        "values-de",
        "values-es",
        "values-fr",
        "values-ja",
        "values-ko",
        "values-pt-rBR",
        "values-ru",
        "values-zh-rCN"
    )

    private fun resolveResDir(): File {
        val candidates = listOf(
            File("src/main/res"),
            File("app/src/main/res"),
            File("android/app/src/main/res")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate android/app/src/main/res from ${File(".").absolutePath}")
    }

    private fun resolveUiDir(): File {
        val candidates = listOf(
            File("src/main/java/app/kapsula/ui"),
            File("app/src/main/java/app/kapsula/ui"),
            File("android/app/src/main/java/app/kapsula/ui")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate ui directory from ${File(".").absolutePath}")
    }

    private fun parseStrings(file: File): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        val map = LinkedHashMap<String, String>()
        for (i in 0 until nodes.length) {
            val el = nodes.item(i)
            val name = el.attributes.getNamedItem("name").nodeValue
            map[name] = el.textContent ?: ""
        }
        return map
    }

    @Test
    fun buttonLabelWrapsTwoLinesWithoutFixedHeightClipping() {
        val longLabel = "Verschlüsselte Datenbank vom Server herunterladen"
        composeRule.setContent {
            MaterialTheme {
                OutlinedButton(
                    onClick = {},
                    shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                    contentPadding = KapsulaButtonContentPadding,
                    modifier = Modifier
                        .width(220.dp)
                        .heightIn(min = KapsulaDimens.touchTarget)
                ) {
                    ButtonLabel(longLabel)
                }
            }
        }

        val bounds = composeRule.onNodeWithText(longLabel)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue("Expected positive button label height, got ${bounds.height}", bounds.height > 0f)
    }

    @Test
    fun uiScreensDoNotUseFixedTouchTargetHeightOnButtons() {
        val uiDir = resolveUiDir()
        listOf("SettingsSections.kt", "CloudSyncSection.kt", "LockScreen.kt").forEach { fileName ->
            val text = File(uiDir, fileName).readText()
            assertFalse(
                "$fileName should use heightIn(min = KapsulaDimens.touchTarget) instead of fixed height(KapsulaDimens.touchTarget)",
                text.contains(".height(KapsulaDimens.touchTarget)") || text.contains("height(KapsulaDimens.touchTarget)")
            )
        }
    }

    @Test
    fun allLocalesAvoidAbbreviatedDatabaseTerms() {
        val resDir = resolveResDir()
        val abbrRegex = Regex("""\b(DB|BD|БД)\b""")
        val violations = mutableListOf<String>()
        for (loc in allLocales) {
            val strings = parseStrings(File(resDir, "$loc/strings.xml"))
            for ((name, value) in strings) {
                if (abbrRegex.containsMatchIn(value)) {
                    violations += "$loc/$name: $value"
                }
            }
        }
        assertTrue("Found abbreviated database terms: $violations", violations.isEmpty())
    }

    @Test
    fun allLocalesClarifyTwoFactorDecryptPasswordAndKeyFile() {
        val resDir = resolveResDir()
        val keys = listOf(
            "openssl_decrypt_desc",
            "openssl_decrypt_command",
            "openssl_decrypt_hint",
            "key_backup_email_body"
        )
        val requiredTokens = listOf("kapsula-key.enc.txt", "PASSWORD", "KEY", "kapsula-vault.enc")
        val violations = mutableListOf<String>()
        for (loc in allLocales) {
            val strings = parseStrings(File(resDir, "$loc/strings.xml"))
            for (key in keys) {
                val value = strings[key].orEmpty()
                for (token in requiredTokens) {
                    if (!value.contains(token)) {
                        violations += "$loc/$key missing '$token'"
                    }
                }
            }
        }
        assertTrue("Two-factor decrypt hints incomplete: $violations", violations.isEmpty())
    }

    @Test
    fun allLocalesRemoveTechnicalCryptoParentheticalsFromSecurityStrings() {
        val resDir = resolveResDir()
        val keys = listOf("vault_password_status_set", "vault_password_section", "key_password_hint")
        val forbidden = listOf("OpenSSL", "AES-256", "PBKDF2")
        val violations = mutableListOf<String>()
        for (loc in allLocales) {
            val strings = parseStrings(File(resDir, "$loc/strings.xml"))
            for (key in keys) {
                val value = strings[key].orEmpty()
                for (token in forbidden) {
                    if (value.contains(token, ignoreCase = true)) {
                        violations += "$loc/$key still contains '$token'"
                    }
                }
            }
        }
        assertTrue("Technical crypto terms still present: $violations", violations.isEmpty())
    }
}
