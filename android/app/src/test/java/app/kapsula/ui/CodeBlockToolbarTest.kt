package app.kapsula.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Test

class CodeBlockToolbarTest {

    @Test
    fun assistSymbolsContainAllRequiredCharactersInOrder() {
        assertEquals(
            listOf("/", ";", "<", ">", "[", "]", "{", "}", "~"),
            CODE_ASSIST_SYMBOLS
        )
    }

    @Test
    fun insertCodeSnippetInsertsSymbolAtCaretAndAdvancesCursor() {
        var value = TextFieldValue("val a = 1", TextRange(5))
        for (sym in CODE_ASSIST_SYMBOLS) {
            value = insertCodeSnippet(value, sym)
        }
        assertEquals("val a/;<>[]{}~ = 1", value.text)
        assertEquals(TextRange(5 + CODE_ASSIST_SYMBOLS.size), value.selection)
    }

    @Test
    fun insertCodeSnippetReplacesSelectionForPasteAndSymbols() {
        val selected = TextFieldValue("hello world", TextRange(6, 11))
        val pasted = insertCodeSnippet(selected, "kapsula()")
        assertEquals("hello kapsula()", pasted.text)
        assertEquals(TextRange(15), pasted.selection)

        val reversedSelection = TextFieldValue("abcdef", TextRange(4, 2))
        val replaced = insertCodeSnippet(reversedSelection, "{}")
        assertEquals("ab{}ef", replaced.text)
        assertEquals(TextRange(4), replaced.selection)
    }

    @Test
    fun deleteCodeForwardOrSelectionDeletesNextCharOrSelection() {
        // Forward delete at cursor removes the character after the caret.
        val atMiddle = TextFieldValue("abcde", TextRange(2))
        val afterDel = deleteCodeForwardOrSelection(atMiddle)
        assertEquals("abde", afterDel.text)
        assertEquals(TextRange(2), afterDel.selection)

        // At end of text, forward delete is a no-op.
        val atEnd = TextFieldValue("ab", TextRange(2))
        assertEquals(atEnd, deleteCodeForwardOrSelection(atEnd))

        // With selection, deletes the selected range.
        val withSelection = TextFieldValue("fn(x, y)", TextRange(3, 7))
        val afterSelDel = deleteCodeForwardOrSelection(withSelection)
        assertEquals("fn()", afterSelDel.text)
        assertEquals(TextRange(3), afterSelDel.selection)
    }

    @Test
    fun moveCodeCursorLeftAndRightRespectBoundsAndCollapseSelection() {
        val start = TextFieldValue("abc", TextRange(2))
        assertEquals(TextRange(1), moveCodeCursorLeft(start).selection)
        assertEquals(TextRange(0), moveCodeCursorLeft(TextFieldValue("abc", TextRange(0))).selection)

        assertEquals(TextRange(3), moveCodeCursorRight(start).selection)
        assertEquals(TextRange(3), moveCodeCursorRight(TextFieldValue("abc", TextRange(3))).selection)

        // Selection collapses to start on left, end on right.
        val selected = TextFieldValue("abcdef", TextRange(1, 4))
        assertEquals(TextRange(1), moveCodeCursorLeft(selected).selection)
        assertEquals(TextRange(4), moveCodeCursorRight(selected).selection)
    }
}
