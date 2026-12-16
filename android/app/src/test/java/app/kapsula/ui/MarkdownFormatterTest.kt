package app.kapsula.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownFormatterTest {

    @Test
    fun replacesAsteriskAndDashAtLineStartWithBullet() {
        val old = TextFieldValue("*")
        val next = TextFieldValue("* ", TextRange(2))
        val res = MarkdownFormatter.applyAutoFormatting(old, next)
        assertEquals("• ", res.text)
        assertEquals(TextRange(2), res.selection)

        val oldDash = TextFieldValue("abc\n-")
        val nextDash = TextFieldValue("abc\n- ", TextRange(6))
        val resDash = MarkdownFormatter.applyAutoFormatting(oldDash, nextDash)
        assertEquals("abc\n• ", resDash.text)
        assertEquals(TextRange(6), resDash.selection)
    }

    @Test
    fun replacesChecklistMarkers() {
        val old = TextFieldValue("- [ ]")
        val next = TextFieldValue("- [ ] ", TextRange(6))
        val res = MarkdownFormatter.applyAutoFormatting(old, next)
        assertEquals("☐ ", res.text)

        val oldDone = TextFieldValue("- [x]")
        val nextDone = TextFieldValue("- [x] ", TextRange(6))
        val resDone = MarkdownFormatter.applyAutoFormatting(oldDone, nextDone)
        assertEquals("☑ ", resDone.text)

        // Посимвольный набор "- [ ] ": сначала "- " -> "• ", затем "• [ ] " -> "☐ "
        var cur = TextFieldValue("")
        for (ch in "- [ ] ") {
            val typed = TextFieldValue(cur.text + ch, TextRange(cur.text.length + 1))
            cur = MarkdownFormatter.applyAutoFormatting(cur, typed)
        }
        assertEquals("☐ ", cur.text)

        // Посимвольный набор "[x] " -> "☑ "
        var curDone = TextFieldValue("")
        for (ch in "[x] ") {
            val typed = TextFieldValue(curDone.text + ch, TextRange(curDone.text.length + 1))
            curDone = MarkdownFormatter.applyAutoFormatting(curDone, typed)
        }
        assertEquals("☑ ", curDone.text)
    }

    @Test
    fun continuesBulletChecklistAndNumberedListsOnEnter() {
        val bulletRes = MarkdownFormatter.applyAutoFormatting(
            TextFieldValue("• Первый"),
            TextFieldValue("• Первый\n", TextRange(9))
        )
        assertEquals("• Первый\n• ", bulletRes.text)

        val checkRes = MarkdownFormatter.applyAutoFormatting(
            TextFieldValue("☐ Задача"),
            TextFieldValue("☐ Задача\n", TextRange(9))
        )
        assertEquals("☐ Задача\n☐ ", checkRes.text)

        val numRes = MarkdownFormatter.applyAutoFormatting(
            TextFieldValue("1. Пункт"),
            TextFieldValue("1. Пункт\n", TextRange(9))
        )
        assertEquals("1. Пункт\n2. ", numRes.text)
    }
}
