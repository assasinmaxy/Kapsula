package app.kapsula.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/**
 * Plain-text Markdown editing helpers used by the source-code view.
 * All output is standard CommonMark: `- ` bullets, `1. ` numbered items and
 * `- [ ] ` / `- [x] ` checklists. No pictographic markers are ever produced.
 */
object MarkdownFormatter {

    fun applyAutoFormatting(old: TextFieldValue, next: TextFieldValue): TextFieldValue {
        val text = next.text
        val cursor = next.selection.start
        if (text.length <= old.text.length || cursor < 2) return next

        val beforeCursor = text.substring(0, cursor)
        val lineStart = beforeCursor.lastIndexOf('\n', cursor - 2) + 1
        val currentLinePrefix = beforeCursor.substring(lineStart, cursor)

        // Normalize list markers to standard Markdown at the start of a line.
        when (currentLinePrefix) {
            "- [ ] ", "* [ ] ", "[ ] " -> {
                val insert = "- [ ] "
                val updated = text.substring(0, lineStart) + insert + text.substring(cursor)
                return TextFieldValue(updated, TextRange(lineStart + insert.length))
            }
            "- [x] ", "- [X] ", "* [x] ", "* [X] ", "[x] ", "[X] " -> {
                val insert = "- [x] "
                val updated = text.substring(0, lineStart) + insert + text.substring(cursor)
                return TextFieldValue(updated, TextRange(lineStart + insert.length))
            }
            "* " -> {
                val updated = text.substring(0, lineStart) + "- " + text.substring(cursor)
                return TextFieldValue(updated, TextRange(lineStart + 2))
            }
        }

        // Auto-continue lists on Enter.
        if (beforeCursor.endsWith("\n")) {
            val prevNewLine = beforeCursor.lastIndexOf('\n', cursor - 2)
            val prevLine = beforeCursor.substring(prevNewLine + 1, cursor - 1)

            if (prevLine.startsWith("- [ ] ") && prevLine.length > 6) {
                val insert = "- [ ] "
                val updated = text.substring(0, cursor) + insert + text.substring(cursor)
                return TextFieldValue(updated, TextRange(cursor + insert.length))
            }
            if (prevLine.startsWith("- [x] ") && prevLine.length > 6) {
                val insert = "- [ ] "
                val updated = text.substring(0, cursor) + insert + text.substring(cursor)
                return TextFieldValue(updated, TextRange(cursor + insert.length))
            }
            if (prevLine.startsWith("- ") && prevLine.length > 2) {
                val updated = text.substring(0, cursor) + "- " + text.substring(cursor)
                return TextFieldValue(updated, TextRange(cursor + 2))
            }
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

    fun toggleBold(value: TextFieldValue): TextFieldValue = wrapSelection(value, "**", "**")

    fun toggleUnderline(value: TextFieldValue): TextFieldValue = wrapSelection(value, "<u>", "</u>")

    private fun wrapSelection(value: TextFieldValue, prefix: String, suffix: String): TextFieldValue {
        val text = value.text
        val start = value.selection.min.coerceIn(0, text.length)
        val end = value.selection.max.coerceIn(0, text.length)

        if (start == end) {
            val updated = text.substring(0, start) + prefix + suffix + text.substring(end)
            return TextFieldValue(updated, TextRange(start + prefix.length))
        }

        val selected = text.substring(start, end)
        if (selected.startsWith(prefix) && selected.endsWith(suffix) && selected.length >= prefix.length + suffix.length) {
            val unwrapped = selected.substring(prefix.length, selected.length - suffix.length)
            val updated = text.substring(0, start) + unwrapped + text.substring(end)
            return TextFieldValue(updated, TextRange(start, start + unwrapped.length))
        }
        if (start >= prefix.length &&
            end + suffix.length <= text.length &&
            text.substring(start - prefix.length, start) == prefix &&
            text.substring(end, end + suffix.length) == suffix
        ) {
            val updated = text.substring(0, start - prefix.length) + selected + text.substring(end + suffix.length)
            return TextFieldValue(updated, TextRange(start - prefix.length, end - prefix.length))
        }

        val updated = text.substring(0, start) + prefix + selected + suffix + text.substring(end)
        return TextFieldValue(updated, TextRange(start + prefix.length, end + prefix.length))
    }

    fun insertBulletListItem(value: TextFieldValue): TextFieldValue {
        val text = value.text
        val cursor = value.selection.end.coerceIn(0, text.length)
        val lineStart = text.lastIndexOf('\n', (cursor - 1).coerceAtLeast(0))
            .let { if (cursor == 0 || it < 0) 0 else it + 1 }
        val lineEnd = text.indexOf('\n', cursor).let { if (it < 0) text.length else it }
        val currentLine = text.substring(lineStart, lineEnd)

        return if (currentLine.startsWith("- ")) {
            val insert = "\n- "
            val updated = text.substring(0, lineEnd) + insert + text.substring(lineEnd)
            TextFieldValue(updated, TextRange(lineEnd + insert.length))
        } else {
            val updated = text.substring(0, lineStart) + "- " + text.substring(lineStart)
            TextFieldValue(updated, TextRange(cursor + 2))
        }
    }

    fun insertNumberedListItem(value: TextFieldValue): TextFieldValue {
        val text = value.text
        val cursor = value.selection.end.coerceIn(0, text.length)
        val lineStart = text.lastIndexOf('\n', (cursor - 1).coerceAtLeast(0))
            .let { if (cursor == 0 || it < 0) 0 else it + 1 }
        val lineEnd = text.indexOf('\n', cursor).let { if (it < 0) text.length else it }
        val currentLine = text.substring(lineStart, lineEnd)
        val numRegex = Regex("^(\\d+)\\.\\s")

        val currentMatch = numRegex.find(currentLine)
        if (currentMatch != null) {
            val nextNum = (currentMatch.groupValues[1].toIntOrNull() ?: 1) + 1
            val insert = "\n$nextNum. "
            val updated = text.substring(0, lineEnd) + insert + text.substring(lineEnd)
            return TextFieldValue(updated, TextRange(lineEnd + insert.length))
        }

        var nextNum = 1
        if (lineStart > 1) {
            val prevLineEnd = lineStart - 1
            val prevLineStart = text.lastIndexOf('\n', (prevLineEnd - 1).coerceAtLeast(0))
                .let { if (prevLineEnd == 0 || it < 0) 0 else it + 1 }
            val prevLine = text.substring(prevLineStart, prevLineEnd)
            val prevMatch = numRegex.find(prevLine)
            if (prevMatch != null) {
                nextNum = (prevMatch.groupValues[1].toIntOrNull() ?: 0) + 1
            }
        }
        val prefix = "$nextNum. "
        val updated = text.substring(0, lineStart) + prefix + text.substring(lineStart)
        return TextFieldValue(updated, TextRange(cursor + prefix.length))
    }

    /** Inserts a standard Markdown checklist item at the cursor. */
    fun insertChecklistItem(value: TextFieldValue): TextFieldValue {
        val text = value.text
        val cursor = value.selection.end.coerceIn(0, text.length)
        val lineStart = text.lastIndexOf('\n', (cursor - 1).coerceAtLeast(0))
            .let { if (cursor == 0 || it < 0) 0 else it + 1 }
        val lineEnd = text.indexOf('\n', cursor).let { if (it < 0) text.length else it }
        val currentLine = text.substring(lineStart, lineEnd)

        return if (currentLine.startsWith("- [ ] ") || currentLine.startsWith("- [x] ")) {
            val insert = "\n- [ ] "
            val updated = text.substring(0, lineEnd) + insert + text.substring(lineEnd)
            TextFieldValue(updated, TextRange(lineEnd + insert.length))
        } else {
            val updated = text.substring(0, lineStart) + "- [ ] " + text.substring(lineStart)
            TextFieldValue(updated, TextRange(cursor + 6))
        }
    }
}
