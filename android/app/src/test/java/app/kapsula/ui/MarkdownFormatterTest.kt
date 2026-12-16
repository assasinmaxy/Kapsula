package app.kapsula.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

        var cur = TextFieldValue("")
        for (ch in "- [ ] ") {
            val typed = TextFieldValue(cur.text + ch, TextRange(cur.text.length + 1))
            cur = MarkdownFormatter.applyAutoFormatting(cur, typed)
        }
        assertEquals("☐ ", cur.text)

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
            TextFieldValue("• First"),
            TextFieldValue("• First\n", TextRange(8))
        )
        assertEquals("• First\n• ", bulletRes.text)

        val checkRes = MarkdownFormatter.applyAutoFormatting(
            TextFieldValue("☐ Task"),
            TextFieldValue("☐ Task\n", TextRange(7))
        )
        assertEquals("☐ Task\n☐ ", checkRes.text)

        val numRes = MarkdownFormatter.applyAutoFormatting(
            TextFieldValue("1. Item"),
            TextFieldValue("1. Item\n", TextRange(8))
        )
        assertEquals("1. Item\n2. ", numRes.text)
    }

    @Test
    fun toggleBoldWrapsUnwrapsAndInsertsPlaceholder() {
        // Empty selection inserts **** with cursor in between
        val emptyRes = MarkdownFormatter.toggleBold(TextFieldValue("Hello ", TextRange(6)))
        assertEquals("Hello ****", emptyRes.text)
        assertEquals(TextRange(8), emptyRes.selection)

        // Wrap selected word
        val wrapped = MarkdownFormatter.toggleBold(TextFieldValue("Hello world", TextRange(6, 11)))
        assertEquals("Hello **world**", wrapped.text)
        assertEquals(TextRange(8, 13), wrapped.selection)

        // Toggle off when surrounded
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
    fun toolbarBulletAndNumberedListButtonsWork() {
        val bullet1 = MarkdownFormatter.insertBulletListItem(TextFieldValue("Milk", TextRange(4)))
        assertEquals("• Milk", bullet1.text)
        val bullet2 = MarkdownFormatter.insertBulletListItem(bullet1)
        assertEquals("• Milk\n• ", bullet2.text)

        val num1 = MarkdownFormatter.insertNumberedListItem(TextFieldValue("First step", TextRange(10)))
        assertEquals("1. First step", num1.text)
        val num2 = MarkdownFormatter.insertNumberedListItem(num1)
        assertEquals("1. First step\n2. ", num2.text)
    }

    @Test
    fun insertTableAddColumnAddRowAndParseTableWork() {
        val inserted = MarkdownFormatter.insertTable(
            TextFieldValue("Summary", TextRange(7)),
            col1 = "Name",
            col2 = "Value",
            cell1 = "A",
            cell2 = "1"
        )
        assertEquals("Summary\n| Name | Value |\n| --- | --- |\n| A | 1 |\n", inserted.text)

        // Place cursor inside table header and add a column
        val cursorInTable = inserted.copy(selection = TextRange(10))
        val withCol = MarkdownFormatter.addTableColumn(cursorInTable) { "Col $it" }
        val linesWithCol = withCol.text.lines()
        assertEquals("| Name | Value | Col 3 |", linesWithCol[1])
        assertEquals("| --- | --- | --- |", linesWithCol[2])
        assertEquals("| A | 1 |  |", linesWithCol[3])

        // Add a new row to the 3-column table
        val withRow = MarkdownFormatter.addTableRow(withCol)
        val parsed = MarkdownFormatter.parseTableAt(withRow.text.lines(), 1)
        assertNotNull(parsed)
        assertEquals(listOf("Name", "Value", "Col 3"), parsed!!.header)
        assertEquals(2, parsed.rows.size)
        assertEquals(listOf("A", "1", ""), parsed.rows[0])
        assertEquals(listOf("", "", ""), parsed.rows[1])

        // Non-table lines return null
        assertNull(MarkdownFormatter.parseTableAt(listOf("Just text", "Second line"), 0))
    }

    @Test
    fun addRowOrColumnWithoutTableCreatesNewTable() {
        val fromEmptyRow = MarkdownFormatter.addTableRow(TextFieldValue("", TextRange(0)))
        assertTrue(fromEmptyRow.text.contains("| Column 1 | Column 2 |"))

        val fromEmptyCol = MarkdownFormatter.addTableColumn(TextFieldValue("", TextRange(0)))
        assertTrue(fromEmptyCol.text.contains("| Column 1 | Column 2 |"))
    }
}
