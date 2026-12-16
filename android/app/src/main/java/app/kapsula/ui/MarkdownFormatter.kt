package app.kapsula.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

data class ParsedTable(
    val header: List<String>,
    val rows: List<List<String>>,
    val nextLineIndex: Int
)

object MarkdownFormatter {

    fun applyAutoFormatting(old: TextFieldValue, next: TextFieldValue): TextFieldValue {
        val text = next.text
        val cursor = next.selection.start
        if (text.length <= old.text.length || cursor < 2) return next

        val beforeCursor = text.substring(0, cursor)
        val lineStart = beforeCursor.lastIndexOf('\n', cursor - 2) + 1
        val currentLinePrefix = beforeCursor.substring(lineStart, cursor)

        // 1. Auto-replace "- [ ] " / "• [ ] " / "[ ] " -> "☐ " and "- [x] " -> "☑ "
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

        // 2. Auto-replace "* " or "- " at start of line -> "• "
        if (currentLinePrefix == "* " || currentLinePrefix == "- ") {
            val updated = text.substring(0, lineStart) + "• " + text.substring(cursor)
            return TextFieldValue(updated, TextRange(lineStart + 2))
        }

        // 3. Auto-continue lists on Enter
        if (beforeCursor.endsWith("\n")) {
            val prevNewLine = beforeCursor.lastIndexOf('\n', cursor - 2)
            val prevLine = beforeCursor.substring(prevNewLine + 1, cursor - 1)

            if (prevLine.startsWith("• ") && prevLine.length > 2) {
                val updated = text.substring(0, cursor) + "• " + text.substring(cursor)
                return TextFieldValue(updated, TextRange(cursor + 2))
            }
            if ((prevLine.startsWith("☐ ") || prevLine.startsWith("☑ ")) && prevLine.length > 2) {
                val updated = text.substring(0, cursor) + "☐ " + text.substring(cursor)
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
        // Toggle off if selection itself is wrapped
        if (selected.startsWith(prefix) && selected.endsWith(suffix) && selected.length >= prefix.length + suffix.length) {
            val unwrapped = selected.substring(prefix.length, selected.length - suffix.length)
            val updated = text.substring(0, start) + unwrapped + text.substring(end)
            return TextFieldValue(updated, TextRange(start, start + unwrapped.length))
        }
        // Toggle off if directly surrounded by prefix/suffix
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

        return if (currentLine.startsWith("• ")) {
            val insert = "\n• "
            val updated = text.substring(0, lineEnd) + insert + text.substring(lineEnd)
            TextFieldValue(updated, TextRange(lineEnd + insert.length))
        } else {
            val updated = text.substring(0, lineStart) + "• " + text.substring(lineStart)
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

        // Check previous line to continue numbering seamlessly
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

    fun insertTable(
        value: TextFieldValue,
        col1: String = "Column 1",
        col2: String = "Column 2",
        cell1: String = "Value 1",
        cell2: String = "Value 2"
    ): TextFieldValue {
        val text = value.text
        val cursor = value.selection.end.coerceIn(0, text.length)
        val prefix = if (cursor > 0 && text[cursor - 1] != '\n') "\n" else ""
        val suffix = if (cursor < text.length && text[cursor] != '\n') "\n" else ""
        val table = "| $col1 | $col2 |\n| --- | --- |\n| $cell1 | $cell2 |\n"
        val inserted = prefix + table + suffix
        val updated = text.substring(0, cursor) + inserted + text.substring(cursor)
        val newCursor = cursor + prefix.length + table.length
        return TextFieldValue(updated, TextRange(newCursor))
    }

    fun addTableColumn(
        value: TextFieldValue,
        newColNameProvider: (Int) -> String = { "Col $it" }
    ): TextFieldValue {
        val lines = value.text.split("\n").toMutableList()
        val cursor = value.selection.end.coerceIn(0, value.text.length)
        val cursorLine = lineIndexAtOffset(value.text, cursor)
        val tableRange = findTableRange(lines, cursorLine)
            ?: return insertTable(value)

        val headerCells = splitTableCells(lines[tableRange.first])
        val newColIdx = headerCells.size + 1
        val newColHeader = newColNameProvider(newColIdx)

        for (i in tableRange) {
            val trimmed = lines[i].trim()
            val cells = splitTableCells(trimmed)
            val isSep = isSeparatorRow(cells)
            val appended = when {
                i == tableRange.first -> newColHeader
                isSep -> "---"
                else -> " "
            }
            val normalizedCells = cells.toMutableList()
            while (normalizedCells.size < headerCells.size) {
                normalizedCells.add(if (isSep) "---" else "")
            }
            normalizedCells.add(appended)
            lines[i] = formatTableRow(normalizedCells)
        }

        val updated = lines.joinToString("\n")
        val targetLine = cursorLine.coerceIn(tableRange.first, tableRange.last)
        val newCursor = lineEndOffset(updated, targetLine)
        return TextFieldValue(updated, TextRange(newCursor))
    }

    fun addTableRow(value: TextFieldValue): TextFieldValue {
        val lines = value.text.split("\n").toMutableList()
        val cursor = value.selection.end.coerceIn(0, value.text.length)
        val cursorLine = lineIndexAtOffset(value.text, cursor)
        val tableRange = findTableRange(lines, cursorLine)
            ?: return insertTable(value)

        val colCount = splitTableCells(lines[tableRange.first]).size.coerceAtLeast(1)
        val emptyRow = formatTableRow(List(colCount) { "" })

        val insertIdx = if (cursorLine in tableRange && cursorLine >= tableRange.first + 2) {
            cursorLine + 1
        } else {
            tableRange.last + 1
        }
        lines.add(insertIdx, emptyRow)

        val updated = lines.joinToString("\n")
        // Place cursor inside the first cell ("| ")
        val rowStart = lineStartOffset(updated, insertIdx)
        val newCursor = (rowStart + 2).coerceAtMost(updated.length)
        return TextFieldValue(updated, TextRange(newCursor))
    }

    fun isTableLine(line: String): Boolean {
        val t = line.trim()
        return t.startsWith("|") && t.contains("|") && t.length >= 2
    }

    fun isSeparatorRow(cells: List<String>): Boolean {
        return cells.isNotEmpty() && cells.all { it.trim().matches(Regex("^:?-{2,}:?$")) }
    }

    fun splitTableCells(line: String): List<String> {
        val trimmed = line.trim().removePrefix("|").removeSuffix("|")
        return trimmed.split("|").map { it.trim() }
    }

    fun parseTableAt(lines: List<String>, startIndex: Int): ParsedTable? {
        if (startIndex + 1 >= lines.size) return null
        if (!isTableLine(lines[startIndex]) || !isTableLine(lines[startIndex + 1])) return null

        val rawRows = mutableListOf<List<String>>()
        var i = startIndex
        while (i < lines.size && isTableLine(lines[i])) {
            val cells = splitTableCells(lines[i])
            if (!isSeparatorRow(cells)) {
                rawRows.add(cells)
            }
            i++
        }
        if (rawRows.isEmpty()) return null
        val colCount = rawRows.maxOf { it.size }.coerceAtLeast(1)
        val normalized = rawRows.map { row ->
            if (row.size < colCount) row + List(colCount - row.size) { "" } else row
        }
        return ParsedTable(
            header = normalized.first(),
            rows = normalized.drop(1),
            nextLineIndex = i
        )
    }

    private fun formatTableRow(cells: List<String>): String {
        return "| " + cells.joinToString(" | ") { it.trim() } + " |"
    }

    private fun findTableRange(lines: List<String>, cursorLine: Int): IntRange? {
        // 1. If cursor is currently on a table line, expand around cursorLine
        if (cursorLine in lines.indices && isTableLine(lines[cursorLine])) {
            var start = cursorLine
            while (start > 0 && isTableLine(lines[start - 1])) start--
            var end = cursorLine
            while (end + 1 < lines.size && isTableLine(lines[end + 1])) end++
            if (end > start) return start..end
        }
        // 2. Otherwise find the last table in the document
        var end = lines.lastIndex
        while (end >= 0) {
            if (isTableLine(lines[end])) {
                var start = end
                while (start > 0 && isTableLine(lines[start - 1])) start--
                if (end > start) return start..end
                end = start - 1
            } else {
                end--
            }
        }
        return null
    }

    private fun lineIndexAtOffset(text: String, offset: Int): Int {
        var line = 0
        val limit = offset.coerceIn(0, text.length)
        for (i in 0 until limit) {
            if (text[i] == '\n') line++
        }
        return line
    }

    private fun lineStartOffset(text: String, lineIndex: Int): Int {
        if (lineIndex <= 0) return 0
        var line = 0
        for (i in text.indices) {
            if (text[i] == '\n') {
                line++
                if (line == lineIndex) return i + 1
            }
        }
        return text.length
    }

    private fun lineEndOffset(text: String, lineIndex: Int): Int {
        val start = lineStartOffset(text, lineIndex)
        val nextNl = text.indexOf('\n', start)
        return if (nextNl < 0) text.length else nextNl
    }
}
