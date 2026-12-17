package app.kapsula.ui

import java.security.MessageDigest

const val ATTACHMENT_SCHEME = "kapsula-attachment://"

enum class BlockKind {
    HEADING_1,
    HEADING_2,
    HEADING_3,
    PARAGRAPH,
    BULLET,
    NUMBERED,
    CHECKLIST,
    QUOTE,
    CODE,
    TABLE,
    IMAGE,
    AUDIO,
    DIVIDER
}

data class MdTable(
    val header: List<String>,
    val rows: List<List<String>>
) {
    val columns: Int get() = header.size

    fun cell(row: Int, col: Int): String =
        if (row == 0) header.getOrElse(col) { "" } else rows.getOrNull(row - 1)?.getOrElse(col) { "" } ?: ""

    fun withCell(row: Int, col: Int, value: String): MdTable {
        if (row == 0) {
            val updated = header.toMutableList()
            while (updated.size <= col) updated.add("")
            updated[col] = value
            return copy(header = updated)
        }
        val newRows = rows.map { it.toMutableList() }.toMutableList()
        while (newRows.size <= row - 1) newRows.add(MutableList(columns.coerceAtLeast(1)) { "" })
        val target = newRows[row - 1]
        while (target.size <= col) target.add("")
        target[col] = value
        return copy(rows = newRows.map { it.toList() })
    }

    fun addRow(): MdTable = copy(rows = rows + listOf(List(columns.coerceAtLeast(1)) { "" }))

    fun removeRow(row: Int): MdTable {
        if (row <= 0 || row - 1 >= rows.size) return this
        return copy(rows = rows.filterIndexed { index, _ -> index != row - 1 })
    }

    fun addColumn(): MdTable = copy(
        header = header + "",
        rows = rows.map { it + "" }
    )

    fun removeColumn(col: Int): MdTable {
        if (columns <= 1 || col < 0 || col >= columns) return this
        return copy(
            header = header.filterIndexed { index, _ -> index != col },
            rows = rows.map { it.filterIndexed { index, _ -> index != col } }
        )
    }
}

data class MdBlock(
    val kind: BlockKind,
    val text: String = "",
    val checked: Boolean = false,
    val number: Int = 1,
    val language: String = "",
    val imageAlt: String = "",
    val imageId: String = "",
    val table: MdTable? = null,
    val code: String = ""
) {
    val isPlainText: Boolean
        get() = kind in setOf(
            BlockKind.HEADING_1,
            BlockKind.HEADING_2,
            BlockKind.HEADING_3,
            BlockKind.PARAGRAPH,
            BlockKind.BULLET,
            BlockKind.NUMBERED,
            BlockKind.CHECKLIST,
            BlockKind.QUOTE
        )
}

/**
 * Bidirectional conversion between the plain Markdown stored in the encrypted database
 * and the visual block model used by the WYSIWYG editor.
 *
 * Canonical output is standard CommonMark (dashes for bullets, `- [ ]` / `- [x]` for
 * checklists). Legacy Kapsula markers (`•`, `☐`, `☑`) are understood on input and
 * normalized on write, so no pictographic symbols ever reach the UI or exported files.
 */
object MarkdownDocument {

    private val IMAGE_LINE = Regex("^!\\[([^\\]]*)]\\(kapsula-attachment://([A-Za-z0-9_-]+)\\)$")
    private val AUDIO_LINE = Regex("^!audio\\[([^\\]]*)]\\(kapsula-attachment://([A-Za-z0-9_-]+)\\)$")
    private val NUMBERED_LINE = Regex("^(\\d+)\\.\\s*(.*)$")
    private val CHECK_OPEN = Regex("^(?:[-*+]\\s+\\[\\s]\\s+|•\\s+\\[\\s]\\s+|\\[\\s]\\s+|☐\\s+)(.*)$")
    private val CHECK_DONE = Regex("^(?:[-*+]\\s+\\[[xX]]\\s+|•\\s+\\[[xX]]\\s+|\\[[xX]]\\s+|☑\\s+)(.*)$")
    // Tolerant variants also accept a checkbox with no trailing space (empty item)
    // and checkbox-like bracket text such as `- [] task` / `- [x]task`.
    private val CHECK_EMPTY_OPEN = Regex("^(?:[-*+]\\s*\\[\\s]|•\\s*\\[\\s])\\s*$")
    private val CHECK_EMPTY_DONE = Regex("^(?:[-*+]\\s*\\[[xX]]|•\\s*\\[[xX]])\\s*$")
    private val SEPARATOR_CELL = Regex("^:?-{2,}:?$")

    fun parse(markdown: String): List<MdBlock> {
        val lines = markdown.replace("\r\n", "\n").replace('\r', '\n').split("\n")
        val blocks = mutableListOf<MdBlock>()
        var i = 0
        while (i < lines.size) {
            val raw = lines[i]
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) {
                i++
                continue
            }

            // Fenced code block
            if (trimmed.startsWith("```")) {
                val language = trimmed.removePrefix("```").trim()
                val codeLines = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    codeLines.add(lines[i])
                    i++
                }
                if (i < lines.size) i++
                blocks.add(MdBlock(kind = BlockKind.CODE, language = language, code = codeLines.joinToString("\n")))
                continue
            }

            // Table
            val table = parseTable(lines, i)
            if (table != null) {
                blocks.add(MdBlock(kind = BlockKind.TABLE, table = table.first))
                i = table.second
                continue
            }

            // Horizontal rule
            if (trimmed == "---" || trimmed == "***" || trimmed == "___") {
                blocks.add(MdBlock(kind = BlockKind.DIVIDER))
                i++
                continue
            }

            // Encrypted audio attachment
            val audioMatch = AUDIO_LINE.matchEntire(trimmed)
            if (audioMatch != null) {
                blocks.add(
                    MdBlock(
                        kind = BlockKind.AUDIO,
                        imageAlt = audioMatch.groupValues[1],
                        imageId = audioMatch.groupValues[2]
                    )
                )
                i++
                continue
            }

            // Encrypted attachment image
            val imageMatch = IMAGE_LINE.matchEntire(trimmed)
            if (imageMatch != null) {
                blocks.add(
                    MdBlock(
                        kind = BlockKind.IMAGE,
                        imageAlt = imageMatch.groupValues[1],
                        imageId = imageMatch.groupValues[2]
                    )
                )
                i++
                continue
            }

            // Headings (check longest marker first)
            when {
                trimmed.startsWith("### ") -> {
                    blocks.add(MdBlock(BlockKind.HEADING_3, text = trimmed.removePrefix("### ").trim()))
                    i++
                    continue
                }
                trimmed.startsWith("## ") -> {
                    blocks.add(MdBlock(BlockKind.HEADING_2, text = trimmed.removePrefix("## ").trim()))
                    i++
                    continue
                }
                trimmed.startsWith("# ") -> {
                    blocks.add(MdBlock(BlockKind.HEADING_1, text = trimmed.removePrefix("# ").trim()))
                    i++
                    continue
                }
            }

            // Blockquote
            if (trimmed.startsWith(">") && (trimmed == ">" || trimmed.startsWith("> "))) {
                val quoteLines = mutableListOf<String>()
                while (i < lines.size) {
                    val q = lines[i].trim()
                    if (q == ">") {
                        quoteLines.add("")
                        i++
                    } else if (q.startsWith("> ")) {
                        quoteLines.add(q.removePrefix("> "))
                        i++
                    } else {
                        break
                    }
                }
                blocks.add(MdBlock(BlockKind.QUOTE, text = quoteLines.joinToString("\n")))
                continue
            }

            // Tolerant bracket checklists: "[] text", "[x] text" (also without dash)
            val bracketOpen = Regex("^\\[\\s]\\s*(.*)$").matchEntire(trimmed)
            if (bracketOpen != null) {
                blocks.add(MdBlock(BlockKind.CHECKLIST, text = bracketOpen.groupValues[1], checked = false))
                i++
                continue
            }
            val bracketDone = Regex("^\\[[xX]]\\s*(.*)$").matchEntire(trimmed)
            if (bracketDone != null) {
                blocks.add(MdBlock(BlockKind.CHECKLIST, text = bracketDone.groupValues[1], checked = true))
                i++
                continue
            }

            // Checklists (legacy and standard markers)
            val done = CHECK_DONE.matchEntire(trimmed)
            if (done != null) {
                blocks.add(MdBlock(BlockKind.CHECKLIST, text = done.groupValues[1], checked = true))
                i++
                continue
            }
            val open = CHECK_OPEN.matchEntire(trimmed)
            if (open != null) {
                blocks.add(MdBlock(BlockKind.CHECKLIST, text = open.groupValues[1], checked = false))
                i++
                continue
            }

            // Empty checkbox items without trailing space (e.g. "- [ ]")
            if (CHECK_EMPTY_DONE.matches(trimmed)) {
                blocks.add(MdBlock(BlockKind.CHECKLIST, text = "", checked = true))
                i++
                continue
            }
            if (CHECK_EMPTY_OPEN.matches(trimmed)) {
                blocks.add(MdBlock(BlockKind.CHECKLIST, text = "", checked = false))
                i++
                continue
            }

            // Bullet list (keep empty items as list items, not paragraphs)
            if (trimmed == "-" || trimmed == "*" || trimmed == "+" || trimmed == "•" ||
                trimmed.startsWith("- ") || trimmed.startsWith("* ") ||
                trimmed.startsWith("+ ") || trimmed.startsWith("• ")
            ) {
                val text = when {
                    trimmed.startsWith("• ") -> trimmed.removePrefix("• ")
                    trimmed.startsWith("- ") -> trimmed.removePrefix("- ")
                    trimmed.startsWith("* ") -> trimmed.removePrefix("* ")
                    trimmed.startsWith("+ ") -> trimmed.removePrefix("+ ")
                    else -> ""
                }
                blocks.add(MdBlock(BlockKind.BULLET, text = text))
                i++
                continue
            }

            // Legacy corruption: numbered item whose text starts with a checkbox bracket
            val numberedCheck = Regex("^(\\d+)\\.\\s+\\[([ xX]?)]\\s*(.*)$").matchEntire(trimmed)
            if (numberedCheck != null) {
                blocks.add(
                    MdBlock(
                        kind = BlockKind.CHECKLIST,
                        text = numberedCheck.groupValues[3],
                        checked = numberedCheck.groupValues[2].equals("x", ignoreCase = true)
                    )
                )
                i++
                continue
            }

            // Numbered list (keep empty items as list items, not paragraphs)
            val numbered = Regex("^(\\d+)\\.\\s*(.*)$").matchEntire(trimmed)
            if (numbered != null) {
                val n = numbered.groupValues[1].toIntOrNull() ?: 1
                blocks.add(MdBlock(BlockKind.NUMBERED, number = n, text = numbered.groupValues[2]))
                i++
                continue
            }

            // Paragraph: merge consecutive plain lines
            val paragraph = mutableListOf(raw.trimEnd())
            i++
            while (i < lines.size) {
                val next = lines[i]
                val nextTrimmed = next.trim()
                if (nextTrimmed.isEmpty() || startsSpecialBlock(nextTrimmed) ||
                    isTableStart(lines, i)
                ) {
                    break
                }
                paragraph.add(next.trimEnd())
                i++
            }
            blocks.add(MdBlock(BlockKind.PARAGRAPH, text = paragraph.joinToString("\n")))
        }
        return blocks
    }

    private fun startsSpecialBlock(trimmed: String): Boolean {
        if (trimmed.startsWith("```")) return true
        if (trimmed == "---" || trimmed == "***" || trimmed == "___") return true
        if (trimmed.startsWith("# ") || trimmed.startsWith("## ") || trimmed.startsWith("### ")) return true
        if (trimmed == ">" || trimmed.startsWith("> ")) return true
        if (trimmed.startsWith("- ") || trimmed.startsWith("* ") ||
            trimmed.startsWith("+ ") || trimmed.startsWith("• ")
        ) return true
        if (trimmed.startsWith("☐ ") || trimmed.startsWith("☑ ")) return true
        if (trimmed == "-" || trimmed == "*" || trimmed == "+" || trimmed == "•") return true
        if (Regex("^\\d+\\.\\s*").matches(trimmed)) return true
        if (IMAGE_LINE.matches(trimmed)) return true
        if (AUDIO_LINE.matches(trimmed)) return true
        return false
    }

    fun serialize(blocks: List<MdBlock>): String {
        val out = StringBuilder()
        blocks.forEachIndexed { index, block ->
            val rendered = renderBlock(block)
            if (rendered.isEmpty()) return@forEachIndexed
            if (out.isNotEmpty()) {
                // Tables and fenced code need a surrounding blank line to stay unambiguous.
                val needsBlank = block.kind == BlockKind.TABLE || block.kind == BlockKind.CODE ||
                    (index > 0 && (blocks[index - 1].kind == BlockKind.TABLE || blocks[index - 1].kind == BlockKind.CODE))
                out.append(if (needsBlank) "\n\n" else "\n")
            }
            out.append(rendered)
        }
        return out.toString()
    }

    fun renderBlock(block: MdBlock): String = when (block.kind) {
        BlockKind.HEADING_1 -> "# ${block.text}"
        BlockKind.HEADING_2 -> "## ${block.text}"
        BlockKind.HEADING_3 -> "### ${block.text}"
        BlockKind.PARAGRAPH -> block.text
        BlockKind.BULLET -> "- ${block.text}"
        BlockKind.NUMBERED -> "${block.number}. ${block.text}"
        BlockKind.CHECKLIST -> "- [${if (block.checked) "x" else " "}] ${block.text}"
        BlockKind.QUOTE -> block.text.split("\n").joinToString("\n") { if (it.isEmpty()) ">" else "> $it" }
        BlockKind.CODE -> "```${block.language}\n${block.code}\n```"
        BlockKind.TABLE -> renderTable(block.table ?: MdTable(listOf("Column 1", "Column 2"), emptyList()))
        BlockKind.IMAGE -> "![${block.imageAlt}]($ATTACHMENT_SCHEME${block.imageId})"
        BlockKind.AUDIO -> "!audio[${block.imageAlt}]($ATTACHMENT_SCHEME${block.imageId})"
        BlockKind.DIVIDER -> "---"
    }

    /**
     * Applies an Enter key within a list block: the current item keeps the text
     * before the line break and a new sibling item is inserted after it with the
     * remaining text. Numbered items increment, checklist items start unchecked.
     * Pressing Enter on an empty item converts it to a plain paragraph instead.
     */
    fun splitOnEnter(blocks: List<MdBlock>, index: Int, newText: String): List<MdBlock>? {
        val block = blocks.getOrNull(index) ?: return null
        val breakAt = newText.indexOf('\n')
        if (breakAt < 0) return null
        if (block.kind != BlockKind.BULLET && block.kind != BlockKind.NUMBERED && block.kind != BlockKind.CHECKLIST) {
            return null
        }
        val before = newText.substring(0, breakAt)
        val after = newText.substring(breakAt + 1)
        val updated = blocks.toMutableList()
        if (before.isEmpty() && after.isEmpty()) {
            updated[index] = MdBlock(kind = BlockKind.PARAGRAPH, text = "")
            return updated
        }
        updated[index] = block.copy(text = before)
        val next = when (block.kind) {
            BlockKind.NUMBERED -> MdBlock(kind = BlockKind.NUMBERED, number = block.number + 1, text = after)
            BlockKind.CHECKLIST -> MdBlock(kind = BlockKind.CHECKLIST, text = after, checked = false)
            else -> MdBlock(kind = BlockKind.BULLET, text = after)
        }
        updated.add(index + 1, next)
        // Renumber the contiguous numbered run that follows so that no
        // duplicate item numbers remain after the insertion.
        if (block.kind == BlockKind.NUMBERED) {
            var n = next.number
            for (j in index + 2 until updated.size) {
                val existing = updated[j]
                if (existing.kind != BlockKind.NUMBERED) break
                n += 1
                updated[j] = existing.copy(number = n)
            }
        }
        return updated
    }

    fun renderTable(table: MdTable): String {
        val cols = table.header.size.coerceAtLeast(1)
        val header = normalizeRow(table.header, cols)
        val separator = List(cols) { "---" }
        val sb = StringBuilder()
        sb.append(formatRow(header))
        sb.append("\n").append(formatRow(separator))
        table.rows.forEach { row ->
            sb.append("\n").append(formatRow(normalizeRow(row, cols)))
        }
        return sb.toString()
    }

    private fun normalizeRow(row: List<String>, cols: Int): List<String> {
        val out = row.take(cols).toMutableList()
        while (out.size < cols) out.add("")
        return out
    }

    private fun formatRow(cells: List<String>): String =
        "| " + cells.joinToString(" | ") { it.replace("\n", " ").trim() } + " |"

    /**
     * Stable identity of a block for per-block read-only locks: the hash of the
     * canonical Markdown representation. A locked block cannot be edited, so its
     * hash remains stable until the lock is explicitly removed.
     */
    fun blockKey(block: MdBlock): String {
        val payload = renderBlock(block).trim()
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    // --- Table parsing ---

    fun isTableLine(line: String): Boolean {
        val t = line.trim()
        return t.startsWith("|") && t.length >= 2 && t.endsWith("|")
    }

    fun splitTableCells(line: String): List<String> {
        val trimmed = line.trim().removePrefix("|").removeSuffix("|")
        return trimmed.split("|").map { it.trim() }
    }

    fun isSeparatorRow(cells: List<String>): Boolean =
        cells.isNotEmpty() && cells.all { SEPARATOR_CELL.matches(it.trim()) }

    private fun isTableStart(lines: List<String>, index: Int): Boolean {
        if (index + 1 >= lines.size) return false
        if (!isTableLine(lines[index]) || !isTableLine(lines[index + 1])) return false
        return isSeparatorRow(splitTableCells(lines[index + 1]))
    }

    private fun parseTable(lines: List<String>, startIndex: Int): Pair<MdTable, Int>? {
        if (!isTableStart(lines, startIndex)) return null
        val header = splitTableCells(lines[startIndex])
        val rawRows = mutableListOf<List<String>>()
        var i = startIndex + 2
        while (i < lines.size && isTableLine(lines[i])) {
            val cells = splitTableCells(lines[i])
            if (!isSeparatorRow(cells)) rawRows.add(cells)
            i++
        }
        val cols = maxOf(header.size, rawRows.maxOfOrNull { it.size } ?: 0).coerceAtLeast(1)
        val normalizedRows = rawRows.map { normalizeRow(it, cols) }
        return MdTable(normalizeRow(header, cols), normalizedRows) to i
    }
}
