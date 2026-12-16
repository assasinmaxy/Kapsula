package app.kapsula.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownFormatterTest {

    @Test
    fun normalizesLegacyAndCommonMarkListMarkersOnSpace() {
        val old = TextFieldValue("*")
        val next = TextFieldValue("* ", TextRange(2))
        val res = MarkdownFormatter.applyAutoFormatting(old, next)
        assertEquals("- ", res.text)
        assertEquals(TextRange(2), res.selection)

        val oldDash = TextFieldValue("abc\n-")
        val nextDash = TextFieldValue("abc\n- ", TextRange(6))
        val resDash = MarkdownFormatter.applyAutoFormatting(oldDash, nextDash)
        assertEquals("abc\n- ", resDash.text)
        assertEquals(TextRange(6), resDash.selection)
    }

    @Test
    fun checklistMarkersUseStandardMarkdownWithoutPictograms() {
        val old = TextFieldValue("- [ ]")
        val next = TextFieldValue("- [ ] ", TextRange(6))
        val res = MarkdownFormatter.applyAutoFormatting(old, next)
        assertEquals("- [ ] ", res.text)

        val oldDone = TextFieldValue("- [x]")
        val nextDone = TextFieldValue("- [x] ", TextRange(6))
        val resDone = MarkdownFormatter.applyAutoFormatting(oldDone, nextDone)
        assertEquals("- [x] ", resDone.text)

        var cur = TextFieldValue("")
        for (ch in "- [ ] ") {
            val typed = TextFieldValue(cur.text + ch, TextRange(cur.text.length + 1))
            cur = MarkdownFormatter.applyAutoFormatting(cur, typed)
        }
        assertEquals("- [ ] ", cur.text)

        var curDone = TextFieldValue("")
        for (ch in "[x] ") {
            val typed = TextFieldValue(curDone.text + ch, TextRange(curDone.text.length + 1))
            curDone = MarkdownFormatter.applyAutoFormatting(curDone, typed)
        }
        assertEquals("- [x] ", curDone.text)

        // No pictographic checkboxes or bullets may ever be emitted.
        listOf(cur.text, curDone.text, res.text, resDone.text).forEach { produced ->
            assertFalse(produced.contains('☐'))
            assertFalse(produced.contains('☑'))
            assertFalse(produced.contains('•'))
        }
    }

    @Test
    fun continuesBulletChecklistAndNumberedListsOnEnter() {
        val bulletRes = MarkdownFormatter.applyAutoFormatting(
            TextFieldValue("- First"),
            TextFieldValue("- First\n", TextRange(8))
        )
        assertEquals("- First\n- ", bulletRes.text)

        val checkRes = MarkdownFormatter.applyAutoFormatting(
            TextFieldValue("- [ ] Task"),
            TextFieldValue("- [ ] Task\n", TextRange(11))
        )
        assertEquals("- [ ] Task\n- [ ] ", checkRes.text)

        val checkDoneRes = MarkdownFormatter.applyAutoFormatting(
            TextFieldValue("- [x] Task"),
            TextFieldValue("- [x] Task\n", TextRange(11))
        )
        assertEquals("- [x] Task\n- [ ] ", checkDoneRes.text)

        val numRes = MarkdownFormatter.applyAutoFormatting(
            TextFieldValue("1. Item"),
            TextFieldValue("1. Item\n", TextRange(8))
        )
        assertEquals("1. Item\n2. ", numRes.text)
    }

    @Test
    fun toggleBoldWrapsUnwrapsAndInsertsPlaceholder() {
        val emptyRes = MarkdownFormatter.toggleBold(TextFieldValue("Hello ", TextRange(6)))
        assertEquals("Hello ****", emptyRes.text)
        assertEquals(TextRange(8), emptyRes.selection)

        val wrapped = MarkdownFormatter.toggleBold(TextFieldValue("Hello world", TextRange(6, 11)))
        assertEquals("Hello **world**", wrapped.text)
        assertEquals(TextRange(8, 13), wrapped.selection)

        val unwrapped = MarkdownFormatter.toggleBold(wrapped)
        assertEquals("Hello world", unwrapped.text)
        assertEquals(TextRange(6, 11), unwrapped.selection)
    }

    @Test
    fun toggleUnderlineWrapsUnwrapsAndInsertsPlaceholder() {
        val emptyRes = MarkdownFormatter.toggleUnderline(TextFieldValue("", TextRange(0)))
        assertEquals("<u></u>", emptyRes.text)
        assertEquals(TextRange(3), emptyRes.selection)

        val wrapped = MarkdownFormatter.toggleUnderline(TextFieldValue("Important note", TextRange(0, 9)))
        assertEquals("<u>Important</u> note", wrapped.text)
        assertEquals(TextRange(3, 12), wrapped.selection)

        val unwrapped = MarkdownFormatter.toggleUnderline(wrapped)
        assertEquals("Important note", unwrapped.text)
        assertEquals(TextRange(0, 9), unwrapped.selection)
    }

    @Test
    fun toolbarBulletAndNumberedListButtonsWorkInStandardMarkdown() {
        val bullet1 = MarkdownFormatter.insertBulletListItem(TextFieldValue("Milk", TextRange(4)))
        assertEquals("- Milk", bullet1.text)
        val bullet2 = MarkdownFormatter.insertBulletListItem(bullet1)
        assertEquals("- Milk\n- ", bullet2.text)

        val num1 = MarkdownFormatter.insertNumberedListItem(TextFieldValue("First step", TextRange(10)))
        assertEquals("1. First step", num1.text)
        val num2 = MarkdownFormatter.insertNumberedListItem(num1)
        assertEquals("1. First step\n2. ", num2.text)

        val check1 = MarkdownFormatter.insertChecklistItem(TextFieldValue("Task", TextRange(4)))
        assertEquals("- [ ] Task", check1.text)
    }
}
