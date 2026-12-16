package app.kapsula.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

object MarkdownFormatter {

    fun applyAutoFormatting(old: TextFieldValue, next: TextFieldValue): TextFieldValue {
        val text = next.text
        val cursor = next.selection.start
        if (text.length <= old.text.length || cursor < 2) return next

        val beforeCursor = text.substring(0, cursor)
        val lineStart = beforeCursor.lastIndexOf('\n', cursor - 2) + 1
        val currentLinePrefix = beforeCursor.substring(lineStart, cursor)

        // 1. Автозамена "- [ ] " / "• [ ] " / "[ ] " на "☐ " и "- [x] " / "• [x] " / "[x] " на "☑ "
        if (currentLinePrefix == "- [ ] " || currentLinePrefix == "• [ ] " || currentLinePrefix == "[ ] ") {
            val updated = text.substring(0, lineStart) + "☐ " + text.substring(cursor)
            return TextFieldValue(updated, TextRange(lineStart + 2))
        }
        if (currentLinePrefix == "- [x] " || currentLinePrefix == "- [X] " ||
            currentLinePrefix == "• [x] " || currentLinePrefix == "• [X] " ||
            currentLinePrefix == "[x] " || currentLinePrefix == "[X] "
        ) {
            val updated = text.substring(0, lineStart) + "☑ " + text.substring(cursor)
            return TextFieldValue(updated, TextRange(lineStart + 2))
        }

        // 2. Автозамена "* " или "- " в начале строки на "• "
        if (currentLinePrefix == "* " || currentLinePrefix == "- ") {
            val updated = text.substring(0, lineStart) + "• " + text.substring(cursor)
            return TextFieldValue(updated, TextRange(lineStart + 2))
        }

        // 3. Автопродолжение списков при нажатии Enter
        if (beforeCursor.endsWith("\n")) {
            val prevNewLine = beforeCursor.lastIndexOf('\n', cursor - 2)
            val prevLine = beforeCursor.substring(prevNewLine + 1, cursor - 1)

            // Маркированный список
            if (prevLine.startsWith("• ") && prevLine.length > 2) {
                val updated = text.substring(0, cursor) + "• " + text.substring(cursor)
                return TextFieldValue(updated, TextRange(cursor + 2))
            }
            // Чек-лист
            if ((prevLine.startsWith("☐ ") || prevLine.startsWith("☑ ")) && prevLine.length > 2) {
                val updated = text.substring(0, cursor) + "☐ " + text.substring(cursor)
                return TextFieldValue(updated, TextRange(cursor + 2))
            }
            // Нумерованный список "1. ", "2. ", ...
            val numMatch = Regex("^(\\d+)\\.\\s+(.+)$").find(prevLine)
            if (numMatch != null) {
                val nextNum = (numMatch.groupValues[1].toIntOrNull() ?: 0) + 1
                val insert = "$nextNum. "
                val updated = text.substring(0, cursor) + insert + text.substring(cursor)
                return TextFieldValue(updated, TextRange(cursor + insert.length))
            }
        }

        return next
    }
}
