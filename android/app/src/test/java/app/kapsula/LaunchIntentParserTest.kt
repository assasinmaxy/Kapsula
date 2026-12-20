package app.kapsula

import android.content.Intent
import android.text.SpannableString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LaunchIntentParserTest {

    @Test
    fun parseReturnsNullForLauncherAndNullIntent() {
        assertNull(LaunchIntentParser.parse(null))
        val launcherIntent = Intent(Intent.ACTION_MAIN)
        assertNull(LaunchIntentParser.parse(launcherIntent))
    }

    @Test
    fun parseReturnsQuickNoteForWidgetAction() {
        val intent = Intent(LaunchIntentParser.ACTION_QUICK_NOTE)
        assertEquals(PendingLaunchAction.QuickNote, LaunchIntentParser.parse(intent))
    }

    @Test
    fun parseExtractsSubjectAndBodyForTextPlain() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Meeting notes")
            putExtra(Intent.EXTRA_TEXT, "Line 1\nLine 2")
        }

        val parsed = LaunchIntentParser.parse(intent, "Shared note")
        assertEquals(
            PendingLaunchAction.Share(title = "Meeting notes", content = "Line 1\nLine 2"),
            parsed
        )
    }

    @Test
    fun parseSupportsTextWildcardSubtypesAndCharSequenceExtras() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/markdown"
            putExtra(Intent.EXTRA_SUBJECT, SpannableString("Clipped article"))
            putExtra(Intent.EXTRA_TEXT, SpannableString("# Heading\nBody text"))
        }

        val parsed = LaunchIntentParser.parse(intent, "Shared note")
        assertEquals(
            PendingLaunchAction.Share(title = "Clipped article", content = "# Heading\nBody text"),
            parsed
        )
    }

    @Test
    fun parseUsesFirstNonEmptyLineWhenSubjectMissing() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "\n   \nFirst meaningful line\nSecond line")
        }

        val parsed = LaunchIntentParser.parse(intent, "Shared note")
        assertEquals(
            PendingLaunchAction.Share(
                title = "First meaningful line",
                content = "\n   \nFirst meaningful line\nSecond line"
            ),
            parsed
        )
    }

    @Test
    fun parseIgnoresNonTextMimeOrBlankBody() {
        val imageIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_TEXT, "Caption")
        }
        assertNull(LaunchIntentParser.parse(imageIntent))

        val blankTextIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "   \n  ")
        }
        assertNull(LaunchIntentParser.parse(blankTextIntent))
    }

    @Test
    fun deriveTitleFallsBackWhenNoNonEmptyLines() {
        val title = LaunchIntentParser.deriveTitle("  ", "\n\t", "Shared note")
        assertEquals("Shared note", title)
    }
}
