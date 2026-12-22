package app.kapsula.ui

import java.security.MessageDigest
import java.util.UUID

const val ATTACHMENT_SCHEME = "kapsula-attachment://"

enum class BlockKind {
    HEADING_1,
    HEADING_2,
    HEADING_3,
    HEADING_4,
    HEADING_5,
    HEADING_6,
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

enum class NumberedListStyle(val delimiter: String, val label: String) {
    DECIMAL_DOT(".", "1."),
    DECIMAL_PAREN(")", "1)")
}

data class MdListItem(
    val id: String = UUID.randomUUID().toString(),
    val text: String = "",
    val checked: Boolean = false,
    val level: Int = 0
)

data class MdLinkDef(
    val id: String,
    val url: String,
    val title: String = ""
)

data class ParsedMarkdown(
    val blocks: List<MdBlock>,
    val linkDefs: List<MdLinkDef> = emptyList()
)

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

    /**
     * Inserts a blank row immediately below [row] (where 0 is the header row and
     * 1..rows.size are data rows).
     */
    fun addRowAfter(row: Int): MdTable {
        val cols = columns.coerceAtLeast(1)
        val insertAt = row.coerceIn(0, rows.size)
        val newRows = rows.toMutableList().apply { add(insertAt, List(cols) { "" }) }
        return copy(rows = newRows)
    }

    fun removeRow(row: Int): MdTable {
        if (row <= 0 || row - 1 >= rows.size) return this
        return copy(rows = rows.filterIndexed { index, _ -> index != row - 1 })
    }

    fun addColumn(): MdTable = copy(
        header = header + "",
        rows = rows.map { it + "" }
    )

    /**
     * Inserts a blank column immediately to the right of [col].
     */
    fun addColumnAfter(col: Int): MdTable {
        val cols = columns.coerceAtLeast(1)
        val insertAt = (col + 1).coerceIn(0, cols)
        val newHeader = header.toMutableList().apply {
            while (size < cols) add("")
            add(insertAt, "")
        }
        val newRows = rows.map { row ->
            val mutable = row.take(cols).toMutableList()
            while (mutable.size < cols) mutable.add("")
            mutable.add(insertAt, "")
            mutable.toList()
        }
        return copy(header = newHeader, rows = newRows)
    }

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
    val numberStyle: NumberedListStyle = NumberedListStyle.DECIMAL_DOT,
    val language: String = "",
    val imageAlt: String = "",
    val imageId: String = "",
    val table: MdTable? = null,
    val code: String = "",
    val items: List<MdListItem> = emptyList(),
    val uid: String = UUID.randomUUID().toString()
) {
    val isList: Boolean
        get() = kind == BlockKind.BULLET || kind == BlockKind.NUMBERED || kind == BlockKind.CHECKLIST

    val isPlainText: Boolean
        get() = kind in setOf(
            BlockKind.HEADING_1,
            BlockKind.HEADING_2,
            BlockKind.HEADING_3,
            BlockKind.HEADING_4,
            BlockKind.HEADING_5,
            BlockKind.HEADING_6,
            BlockKind.PARAGRAPH,
            BlockKind.BULLET,
            BlockKind.NUMBERED,
            BlockKind.CHECKLIST,
            BlockKind.QUOTE
        )

    /**
     * Returns the list items belonging to this list block. Supports both the
     * multi-item [items] representation and legacy single-item construction via
     * [text]/[checked].
     */
    fun listItems(): List<MdListItem> = when {
        items.isNotEmpty() -> items
        isList -> listOf(MdListItem(id = "${uid}_0", text = text, checked = checked))
        else -> emptyList()
    }

    fun withListItems(updatedItems: List<MdListItem>): MdBlock = copy(
        items = updatedItems,
        text = updatedItems.firstOrNull()?.text ?: "",
        checked = updatedItems.firstOrNull()?.checked ?: false
    )
}

/**
 * Result of splitting a list item on Enter: the updated document blocks plus
 * the item (or block) that should receive focus next.
 */
data class EnterSplitResult(
    val blocks: List<MdBlock>,
    val focusItemId: String? = null,
    val focusBlockUid: String? = null
)

/**
 * Bidirectional conversion between the plain Markdown stored in the encrypted database
 * and the visual block model used by the WYSIWYG editor.
 *
 * Canonical output is standard CommonMark (dashes for bullets, `- [ ]` / `- [x]` for
 * checklists). Legacy Kapsula markers (`•`, `☐`, `☑`) are understood on input and
 * normalized on write, so no pictographic symbols ever reach the UI or exported files.
 *
 * Each list block holds one or more items separated by single newlines in Markdown,
 * while separate blocks are always separated by a blank line (`\n\n`).
 */
object MarkdownDocument {

    const val MAX_LIST_LEVEL = 5
    const val LIST_INDENT_SPACES = 2

    private val IMAGE_LINE = Regex("^!\\[([^\\]]*)]\\(kapsula-attachment://([A-Za-z0-9_-]+)\\)$")
    private val AUDIO_LINE = Regex("^!audio\\[([^\\]]*)]\\(kapsula-attachment://([A-Za-z0-9_-]+)\\)$")
    private val NUMBERED_LINE = Regex("^(\\d+)([.)])\\s*(.*)$")
    private val CHECK_OPEN = Regex("^(?:[-*+]\\s+\\[\\s]\\s+|•\\s+\\[\\s]\\s+|\\[\\s]\\s+|☐\\s+)(.*)$")
    private val CHECK_DONE = Regex("^(?:[-*+]\\s+\\[[xX]]\\s+|•\\s+\\[[xX]]\\s+|\\[[xX]]\\s+|☑\\s+)(.*)$")
    private val CHECK_EMPTY_OPEN = Regex("^(?:[-*+]\\s*\\[\\s]|•\\s*\\[\\s])\\s*$")
    private val CHECK_EMPTY_DONE = Regex("^(?:[-*+]\\s*\\[[xX]]|•\\s*\\[[xX]])\\s*$")
    private val BRACKET_OPEN = Regex("^\\[\\s]\\s*(.*)$")
    private val BRACKET_DONE = Regex("^\\[[xX]]\\s*(.*)$")
    private val NUMBERED_CHECK = Regex("^(\\d+)[.)]\\s+\\[([ xX]?)]\\s*(.*)$")
    private val CHECKLIST_MARKER_TOGGLE = Regex("^([ \\t]*(?:[-*+•]|\\d+[.)])[ \\t]*\\[)([ xX]?)(\\].*)$")
    private val CHECKLIST_BRACKET_TOGGLE = Regex("^([ \\t]*\\[)([ xX]?)(\\].*)$")
    private val CHECKLIST_GLYPH_TOGGLE = Regex("^([ \\t]*)([☐☑])(.*)$")
    private val SEPARATOR_CELL = Regex("^:?-{2,}:?$")
    private val LINK_DEF_LINE = Regex(
        "^\\s{0,3}\\[([^\\]]+)]:\\s*<?([^\\s>]+)>?(?:\\s+(?:\"([^\"]*)\"|'([^']*)'|\\(([^)]*)\\)))?\\s*$"
    )

    private fun parseLeadingIndentLevel(rawLine: String): Int {
        var spaces = 0
        for (ch in rawLine) {
            when (ch) {
                ' ' -> spaces++
                '\t' -> spaces += LIST_INDENT_SPACES
                else -> break
            }
        }
        return (spaces / LIST_INDENT_SPACES).coerceIn(0, MAX_LIST_LEVEL)
    }

    private fun parseLinkDefLine(rawLine: String): MdLinkDef? {
        val m = LINK_DEF_LINE.matchEntire(rawLine) ?: return null
        val id = m.groupValues[1].trim()
        val url = m.groupValues[2].trim()
        if (id.isEmpty() || url.isEmpty()) return null
        val title = m.groupValues[3].ifEmpty { m.groupValues[4].ifEmpty { m.groupValues[5] } }
        return MdLinkDef(id = id, url = url, title = title)
    }

    /**
     * Toggles the [checklistItemIndex]-th checklist item (0-based across the whole
     * document, skipping fenced code blocks) to [checked] while preserving the
     * line's exact indentation, bullet marker (`-`, `*`, `+`, `•`, or numbered
     * marker), spacing, and text.
     *
     * Returns `null` if [checklistItemIndex] is out of bounds or the target line
     * could not be updated.
     */
    fun toggleChecklistItem(markdown: String, checklistItemIndex: Int, checked: Boolean): String? {
        if (checklistItemIndex < 0) return null
        val lines = markdown.split("\n").toMutableList()
        var inFence = false
        var currentIndex = 0
        for (i in lines.indices) {
            val raw = lines[i]
            val trimmed = raw.trim()
            if (trimmed.startsWith("```")) {
                inFence = !inFence
                continue
            }
            if (inFence || trimmed.isEmpty()) continue
            if (parseChecklistLine(trimmed) != null) {
                if (currentIndex == checklistItemIndex) {
                    val updatedLine = replaceChecklistMarkerOnLine(raw, checked)
                    if (updatedLine == raw) return null
                    lines[i] = updatedLine
                    return lines.joinToString("\n")
                }
                currentIndex++
            }
        }
        return null
    }

    private fun replaceChecklistMarkerOnLine(rawLine: String, checked: Boolean): String {
        val mark = if (checked) "x" else " "
        CHECKLIST_MARKER_TOGGLE.matchEntire(rawLine)?.let { m ->
            return "${m.groupValues[1]}$mark${m.groupValues[3]}"
        }
        CHECKLIST_BRACKET_TOGGLE.matchEntire(rawLine)?.let { m ->
            return "${m.groupValues[1]}$mark${m.groupValues[3]}"
        }
        CHECKLIST_GLYPH_TOGGLE.matchEntire(rawLine)?.let { m ->
            val glyph = if (checked) "☑" else "☐"
            return "${m.groupValues[1]}$glyph${m.groupValues[3]}"
        }
        return rawLine
    }

    private fun parseChecklistLine(trimmed: String, level: Int = 0): MdListItem? {
        BRACKET_OPEN.matchEntire(trimmed)?.let { return MdListItem(text = it.groupValues[1], checked = false, level = level) }
        BRACKET_DONE.matchEntire(trimmed)?.let { return MdListItem(text = it.groupValues[1], checked = true, level = level) }
        CHECK_DONE.matchEntire(trimmed)?.let { return MdListItem(text = it.groupValues[1], checked = true, level = level) }
        CHECK_OPEN.matchEntire(trimmed)?.let { return MdListItem(text = it.groupValues[1], checked = false, level = level) }
        if (CHECK_EMPTY_DONE.matches(trimmed)) return MdListItem(text = "", checked = true, level = level)
        if (CHECK_EMPTY_OPEN.matches(trimmed)) return MdListItem(text = "", checked = false, level = level)
        NUMBERED_CHECK.matchEntire(trimmed)?.let {
            return MdListItem(
                text = it.groupValues[3],
                checked = it.groupValues[2].equals("x", ignoreCase = true),
                level = level
            )
        }
        return null
    }

    private fun parseBulletLine(trimmed: String, level: Int = 0): MdListItem? {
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
            return MdListItem(text = text, level = level)
        }
        return null
    }

    private fun parseNumberedLine(trimmed: String, level: Int = 0): Triple<Int, NumberedListStyle, MdListItem>? {
        val m = NUMBERED_LINE.matchEntire(trimmed) ?: return null
        val n = m.groupValues[1].toIntOrNull() ?: 1
        val style = if (m.groupValues[2] == ")") NumberedListStyle.DECIMAL_PAREN else NumberedListStyle.DECIMAL_DOT
        return Triple(n, style, MdListItem(text = m.groupValues[3], level = level))
    }

    fun parse(markdown: String): List<MdBlock> = parseWithRefs(markdown).blocks

    fun parseWithRefs(markdown: String): ParsedMarkdown {
        val lines = markdown.replace("\r\n", "\n").replace('\r', '\n').split("\n")

        // Pre-scan for reference link definitions outside fenced code blocks.
        val linkDefs = mutableListOf<MdLinkDef>()
        val seenLinkIds = HashSet<String>()
        var inFence = false
        for (line in lines) {
            val t = line.trim()
            if (t.startsWith("```")) {
                inFence = !inFence
                continue
            }
            if (inFence) continue
            val def = parseLinkDefLine(line)
            if (def != null) {
                val key = def.id.lowercase()
                if (seenLinkIds.add(key)) {
                    linkDefs.add(def)
                }
            }
        }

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

            // Reference link definition (stored in document linkDefs, not as a visual paragraph)
            if (parseLinkDefLine(raw) != null) {
                i++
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
                trimmed.startsWith("###### ") -> {
                    blocks.add(MdBlock(BlockKind.HEADING_6, text = trimmed.removePrefix("###### ").trim()))
                    i++
                    continue
                }
                trimmed.startsWith("##### ") -> {
                    blocks.add(MdBlock(BlockKind.HEADING_5, text = trimmed.removePrefix("##### ").trim()))
                    i++
                    continue
                }
                trimmed.startsWith("#### ") -> {
                    blocks.add(MdBlock(BlockKind.HEADING_4, text = trimmed.removePrefix("#### ").trim()))
                    i++
                    continue
                }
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

            // Checklist block: group contiguous checklist lines (separated from other blocks by blank lines)
            val firstCheck = parseChecklistLine(trimmed, parseLeadingIndentLevel(raw))
            if (firstCheck != null) {
                val listItems = mutableListOf(firstCheck)
                i++
                while (i < lines.size) {
                    val nextRaw = lines[i]
                    val nextTrimmed = nextRaw.trim()
                    if (nextTrimmed.isEmpty()) break
                    val nextCheck = parseChecklistLine(nextTrimmed, parseLeadingIndentLevel(nextRaw)) ?: break
                    listItems.add(nextCheck)
                    i++
                }
                blocks.add(
                    MdBlock(
                        kind = BlockKind.CHECKLIST,
                        text = listItems.first().text,
                        checked = listItems.first().checked,
                        items = listItems
                    )
                )
                continue
            }

            // Bullet list block: group contiguous bullet lines
            val firstBullet = parseBulletLine(trimmed, parseLeadingIndentLevel(raw))
            if (firstBullet != null) {
                val listItems = mutableListOf(firstBullet)
                i++
                while (i < lines.size) {
                    val nextRaw = lines[i]
                    val nextTrimmed = nextRaw.trim()
                    if (nextTrimmed.isEmpty()) break
                    // A checklist line starts with "- [ ]", so reject checklists before bullets.
                    if (parseChecklistLine(nextTrimmed) != null) break
                    val nextBullet = parseBulletLine(nextTrimmed, parseLeadingIndentLevel(nextRaw)) ?: break
                    listItems.add(nextBullet)
                    i++
                }
                blocks.add(
                    MdBlock(
                        kind = BlockKind.BULLET,
                        text = listItems.first().text,
                        items = listItems
                    )
                )
                continue
            }

            // Numbered list block: group contiguous numbered lines
            val firstNumbered = parseNumberedLine(trimmed, parseLeadingIndentLevel(raw))
            if (firstNumbered != null) {
                val startNum = firstNumbered.first
                val listStyle = firstNumbered.second
                val listItems = mutableListOf(firstNumbered.third)
                i++
                while (i < lines.size) {
                    val nextRaw = lines[i]
                    val nextTrimmed = nextRaw.trim()
                    if (nextTrimmed.isEmpty()) break
                    if (parseChecklistLine(nextTrimmed) != null) break
                    val nextNum = parseNumberedLine(nextTrimmed, parseLeadingIndentLevel(nextRaw)) ?: break
                    listItems.add(nextNum.third)
                    i++
                }
                blocks.add(
                    MdBlock(
                        kind = BlockKind.NUMBERED,
                        number = startNum,
                        numberStyle = listStyle,
                        text = listItems.first().text,
                        items = listItems
                    )
                )
                continue
            }

            // Paragraph: merge consecutive plain lines
            val paragraph = mutableListOf(raw.trimEnd())
            i++
            while (i < lines.size) {
                val next = lines[i]
                val nextTrimmed = next.trim()
                if (nextTrimmed.isEmpty() || startsSpecialBlock(nextTrimmed) ||
                    parseLinkDefLine(next) != null ||
                    isTableStart(lines, i)
                ) {
                    break
                }
                paragraph.add(next.trimEnd())
                i++
            }
            blocks.add(MdBlock(BlockKind.PARAGRAPH, text = paragraph.joinToString("\n")))
        }
        return ParsedMarkdown(blocks = blocks, linkDefs = linkDefs)
    }

    private fun startsSpecialBlock(trimmed: String): Boolean {
        if (trimmed.startsWith("```")) return true
        if (trimmed == "---" || trimmed == "***" || trimmed == "___") return true
        if (trimmed.startsWith("# ") || trimmed.startsWith("## ") || trimmed.startsWith("### ") ||
            trimmed.startsWith("#### ") || trimmed.startsWith("##### ") || trimmed.startsWith("###### ")
        ) return true
        if (trimmed == ">" || trimmed.startsWith("> ")) return true
        if (trimmed.startsWith("- ") || trimmed.startsWith("* ") ||
            trimmed.startsWith("+ ") || trimmed.startsWith("• ")
        ) return true
        if (trimmed.startsWith("☐ ") || trimmed.startsWith("☑ ")) return true
        if (trimmed == "-" || trimmed == "*" || trimmed == "+" || trimmed == "•") return true
        if (Regex("^\\d+[.)]\\s*").matches(trimmed)) return true
        if (IMAGE_LINE.matches(trimmed)) return true
        if (AUDIO_LINE.matches(trimmed)) return true
        return false
    }

    /**
     * Computes display numbers for each item in a (possibly nested) numbered list.
     * Level 0 starts at [startNumber]; deeper levels start at 1 and reset whenever
     * entering from a shallower level.
     */
    fun computeListItemNumbers(items: List<MdListItem>, startNumber: Int = 1): List<Int> {
        if (items.isEmpty()) return emptyList()
        val counters = IntArray(MAX_LIST_LEVEL + 1)
        counters[0] = startNumber - 1
        var prevLevel = 0
        return items.map { item ->
            val lvl = item.level.coerceIn(0, MAX_LIST_LEVEL)
            if (lvl > prevLevel) {
                for (l in (prevLevel + 1)..lvl) {
                    counters[l] = 0
                }
            }
            counters[lvl] = counters[lvl] + 1
            prevLevel = lvl
            counters[lvl]
        }
    }

    /**
     * Serializes blocks into canonical Markdown. Distinct blocks are always
     * separated by a blank line (`\n\n`) so adjacent blocks (including two
     * separate lists of the same kind) never merge on re-parse, while items
     * inside a single list block are joined by a single newline (`\n`).
     * Reference link definitions (if any) are appended at the end.
     */
    fun serialize(blocks: List<MdBlock>, linkDefs: List<MdLinkDef> = emptyList()): String {
        val out = StringBuilder()
        blocks.forEach { block ->
            val rendered = renderBlock(block)
            if (rendered.isEmpty()) return@forEach
            if (out.isNotEmpty()) {
                out.append("\n\n")
            }
            out.append(rendered)
        }
        if (linkDefs.isNotEmpty()) {
            val defsText = linkDefs.joinToString("\n") { def ->
                if (def.title.isNotBlank()) "[${def.id}]: ${def.url} \"${def.title}\""
                else "[${def.id}]: ${def.url}"
            }
            if (out.isNotEmpty()) {
                out.append("\n\n")
            }
            out.append(defsText)
        }
        return out.toString()
    }

    fun renderBlock(block: MdBlock): String = when (block.kind) {
        BlockKind.HEADING_1 -> "# ${block.text}"
        BlockKind.HEADING_2 -> "## ${block.text}"
        BlockKind.HEADING_3 -> "### ${block.text}"
        BlockKind.HEADING_4 -> "#### ${block.text}"
        BlockKind.HEADING_5 -> "##### ${block.text}"
        BlockKind.HEADING_6 -> "###### ${block.text}"
        BlockKind.PARAGRAPH -> block.text
        BlockKind.BULLET -> block.listItems().joinToString("\n") { item ->
            val indent = " ".repeat(item.level.coerceIn(0, MAX_LIST_LEVEL) * LIST_INDENT_SPACES)
            "$indent- ${item.text}"
        }
        BlockKind.NUMBERED -> {
            val items = block.listItems()
            val numbers = computeListItemNumbers(items, block.number)
            items.mapIndexed { idx, item ->
                val indent = " ".repeat(item.level.coerceIn(0, MAX_LIST_LEVEL) * LIST_INDENT_SPACES)
                "$indent${numbers[idx]}${block.numberStyle.delimiter} ${item.text}"
            }.joinToString("\n")
        }
        BlockKind.CHECKLIST -> block.listItems().joinToString("\n") { item ->
            val indent = " ".repeat(item.level.coerceIn(0, MAX_LIST_LEVEL) * LIST_INDENT_SPACES)
            "$indent- [${if (item.checked) "x" else " "}] ${item.text}"
        }
        BlockKind.QUOTE -> block.text.split("\n").joinToString("\n") { if (it.isEmpty()) ">" else "> $it" }
        BlockKind.CODE -> "```${block.language}\n${block.code}\n```"
        BlockKind.TABLE -> renderTable(block.table ?: MdTable(listOf("Column 1", "Column 2"), emptyList()))
        BlockKind.IMAGE -> "![${block.imageAlt}]($ATTACHMENT_SCHEME${block.imageId})"
        BlockKind.AUDIO -> "!audio[${block.imageAlt}]($ATTACHMENT_SCHEME${block.imageId})"
        BlockKind.DIVIDER -> "---"
    }

    /**
     * Applies an Enter key within a list item: the current item keeps the text
     * before the line break and a new item is inserted inside the same list
     * block with the remaining text (checklist items start unchecked).
     * Pressing Enter on an empty item exits the list into a plain paragraph.
     */
    fun splitListItemOnEnter(
        blocks: List<MdBlock>,
        blockIndex: Int,
        itemIndex: Int,
        newText: String
    ): EnterSplitResult? {
        val block = blocks.getOrNull(blockIndex) ?: return null
        if (!block.isList) return null
        val breakAt = newText.indexOf('\n')
        if (breakAt < 0) return null
        val currentItems = block.listItems()
        if (itemIndex !in currentItems.indices) return null

        val before = newText.substring(0, breakAt)
        val after = newText.substring(breakAt + 1)
        val updated = blocks.toMutableList()

        // Pressing Enter on an empty item: if indented, outdent by 1 level; otherwise exit the list.
        if (before.isEmpty() && after.isEmpty()) {
            val currentItem = currentItems[itemIndex]
            if (currentItem.level > 0) {
                val newItems = currentItems.toMutableList()
                newItems[itemIndex] = currentItem.copy(level = currentItem.level - 1)
                updated[blockIndex] = block.withListItems(newItems)
                return EnterSplitResult(blocks = updated, focusItemId = currentItem.id)
            }
            val paragraph = MdBlock(kind = BlockKind.PARAGRAPH, text = "")
            if (currentItems.size <= 1) {
                updated[blockIndex] = paragraph
                return EnterSplitResult(blocks = updated, focusBlockUid = paragraph.uid)
            }
            val remaining = currentItems.toMutableList().apply { removeAt(itemIndex) }
            if (itemIndex == currentItems.lastIndex) {
                updated[blockIndex] = block.withListItems(remaining)
                updated.add(blockIndex + 1, paragraph)
                return EnterSplitResult(blocks = updated, focusBlockUid = paragraph.uid)
            }
            // Empty item in the middle splits the list around a new paragraph.
            val head = currentItems.subList(0, itemIndex)
            val tail = currentItems.subList(itemIndex + 1, currentItems.size)
            updated[blockIndex] = block.withListItems(head)
            updated.add(blockIndex + 1, paragraph)
            updated.add(blockIndex + 2, block.copy(uid = UUID.randomUUID().toString()).withListItems(tail))
            return EnterSplitResult(blocks = updated, focusBlockUid = paragraph.uid)
        }

        val newItems = currentItems.toMutableList()
        val currentLevel = newItems[itemIndex].level
        newItems[itemIndex] = newItems[itemIndex].copy(text = before)
        val inserted = MdListItem(text = after, checked = false, level = currentLevel)
        newItems.add(itemIndex + 1, inserted)
        updated[blockIndex] = block.withListItems(newItems)
        return EnterSplitResult(blocks = updated, focusItemId = inserted.id)
    }

    fun indentListItem(
        blocks: List<MdBlock>,
        blockIndex: Int,
        itemIndex: Int
    ): List<MdBlock>? {
        val block = blocks.getOrNull(blockIndex) ?: return null
        if (!block.isList) return null
        val items = block.listItems()
        val item = items.getOrNull(itemIndex) ?: return null
        if (item.level >= MAX_LIST_LEVEL) return null
        val updatedItems = items.toMutableList()
        updatedItems[itemIndex] = item.copy(level = item.level + 1)
        return blocks.toMutableList().apply {
            this[blockIndex] = block.withListItems(updatedItems)
        }
    }

    fun outdentListItem(
        blocks: List<MdBlock>,
        blockIndex: Int,
        itemIndex: Int
    ): List<MdBlock>? {
        val block = blocks.getOrNull(blockIndex) ?: return null
        if (!block.isList) return null
        val items = block.listItems()
        val item = items.getOrNull(itemIndex) ?: return null
        if (item.level <= 0) return null
        val updatedItems = items.toMutableList()
        updatedItems[itemIndex] = item.copy(level = item.level - 1)
        return blocks.toMutableList().apply {
            this[blockIndex] = block.withListItems(updatedItems)
        }
    }

    fun toggleNumberedListStyle(
        blocks: List<MdBlock>,
        blockIndex: Int
    ): List<MdBlock>? {
        val block = blocks.getOrNull(blockIndex) ?: return null
        if (block.kind != BlockKind.NUMBERED) return null
        val nextStyle = if (block.numberStyle == NumberedListStyle.DECIMAL_DOT) {
            NumberedListStyle.DECIMAL_PAREN
        } else {
            NumberedListStyle.DECIMAL_DOT
        }
        return blocks.toMutableList().apply {
            this[blockIndex] = block.copy(numberStyle = nextStyle)
        }
    }

    fun nextLinkDefId(linkDefs: List<MdLinkDef>): String {
        val used = linkDefs.map { it.id.lowercase() }.toSet()
        var n = 1
        while (n.toString() in used) n++
        return n.toString()
    }

    /**
     * Exits a quote block when the user enters a blank line (two consecutive
     * newlines, `\n\n`). A single newline inside the quote returns `null` so
     * normal multi-line quotes continue working. When `\n\n` is present, the
     * quote keeps the text before the blank line (without trailing `\n`), and
     * a new PARAGRAPH block is created immediately after with focus moved to it.
     */
    fun splitQuoteOnBlankLine(
        blocks: List<MdBlock>,
        blockIndex: Int,
        newText: String
    ): EnterSplitResult? {
        val block = blocks.getOrNull(blockIndex) ?: return null
        if (block.kind != BlockKind.QUOTE) return null
        val breakAt = newText.indexOf("\n\n")
        if (breakAt < 0) return null

        val before = newText.substring(0, breakAt).trimEnd('\n')
        val after = newText.substring(breakAt + 2).trimStart('\n')
        val paragraph = MdBlock(kind = BlockKind.PARAGRAPH, text = after)
        val updated = blocks.toMutableList()
        if (before.isEmpty()) {
            updated[blockIndex] = paragraph
        } else {
            updated[blockIndex] = block.copy(text = before)
            updated.add(blockIndex + 1, paragraph)
        }
        return EnterSplitResult(blocks = updated, focusBlockUid = paragraph.uid)
    }

    /**
     * Inserts [newBlock] relative to the current cursor inside the document:
     * - If the cursor is inside a text block (e.g. a paragraph) with a caret
     *   offset, splits that text block at the caret and inserts [newBlock] right
     *   there (discarding empty halves so an empty paragraph does not leave a gap).
     * - If the cursor is inside a non-text block (e.g. a table, list, code,
     *   quote, image, audio, divider), inserts [newBlock] immediately after that
     *   block.
     * - If no block is focused, appends at the end.
     */
    fun insertBlockAtCaret(
        blocks: List<MdBlock>,
        focusedBlockIndex: Int,
        caretOffset: Int?,
        newBlock: MdBlock
    ): EnterSplitResult {
        val updated = blocks.toMutableList()
        if (focusedBlockIndex !in updated.indices) {
            updated.add(newBlock)
            val normalized = ensureTextBlocks(updated)
            val focusKey = if (newBlock.isList) newBlock.listItems().firstOrNull()?.id else newBlock.uid
            val finalIdx = normalized.indexOfFirst { it.uid == newBlock.uid }.takeIf { it >= 0 } ?: 0
            return EnterSplitResult(blocks = normalized, focusItemId = focusKey, focusBlockUid = newBlock.uid)
        }

        val current = updated[focusedBlockIndex]
        val isSplitTextBlock = current.kind == BlockKind.PARAGRAPH ||
            current.kind == BlockKind.HEADING_1 ||
            current.kind == BlockKind.HEADING_2 ||
            current.kind == BlockKind.HEADING_3 ||
            current.kind == BlockKind.HEADING_4 ||
            current.kind == BlockKind.HEADING_5 ||
            current.kind == BlockKind.HEADING_6

        var insertAt: Int
        if (isSplitTextBlock) {
            val text = current.text
            val offset = (caretOffset ?: text.length).coerceIn(0, text.length)
            val before = text.substring(0, offset).trimEnd('\n')
            val after = text.substring(offset).trimStart('\n')
            when {
                before.isEmpty() && after.isEmpty() -> {
                    // Replace the empty paragraph right at this spot.
                    updated[focusedBlockIndex] = newBlock
                    insertAt = focusedBlockIndex
                }
                before.isEmpty() -> {
                    // Caret at start: insert before the current text block.
                    updated[focusedBlockIndex] = current.copy(text = after)
                    updated.add(focusedBlockIndex, newBlock)
                    insertAt = focusedBlockIndex
                }
                after.isEmpty() -> {
                    // Caret at end: insert after the current text block.
                    updated[focusedBlockIndex] = current.copy(text = before)
                    updated.add(focusedBlockIndex + 1, newBlock)
                    insertAt = focusedBlockIndex + 1
                }
                else -> {
                    // Caret in the middle: split into before -> newBlock -> after.
                    updated[focusedBlockIndex] = current.copy(text = before)
                    updated.add(focusedBlockIndex + 1, newBlock)
                    updated.add(focusedBlockIndex + 2, MdBlock(BlockKind.PARAGRAPH, text = after))
                    insertAt = focusedBlockIndex + 1
                }
            }
        } else {
            // Cursor is inside a table, list, quote, code, image, audio, or divider:
            // insert right after that block.
            insertAt = focusedBlockIndex + 1
            updated.add(insertAt, newBlock)
        }

        val normalized = ensureTextBlocks(updated)
        val newBlockIdx = normalized.indexOfFirst { it.uid == newBlock.uid }.takeIf { it >= 0 } ?: insertAt
        val focusKey = when {
            newBlock.isList -> newBlock.listItems().firstOrNull()?.id
            newBlock.kind == BlockKind.PARAGRAPH || newBlock.kind == BlockKind.QUOTE || newBlock.kind == BlockKind.CODE -> newBlock.uid
            else -> normalized.getOrNull(newBlockIdx + 1)?.uid ?: newBlock.uid
        }
        return EnterSplitResult(blocks = normalized, focusItemId = focusKey, focusBlockUid = newBlock.uid)
    }

    /**
     * Collapses consecutive empty (blank/whitespace-only) PARAGRAPH blocks into a
     * single PARAGRAPH block, preserving the first block of each run so focus keys
     * pointing to a newly inserted paragraph remain valid.
     */
    fun mergeAdjacentEmptyParagraphs(blocks: List<MdBlock>): List<MdBlock> {
        if (blocks.size <= 1) return blocks
        val out = ArrayList<MdBlock>(blocks.size)
        for (block in blocks) {
            val prev = out.lastOrNull()
            val isEmptyParagraph = block.kind == BlockKind.PARAGRAPH && block.text.isBlank()
            val prevIsEmptyParagraph = prev != null && prev.kind == BlockKind.PARAGRAPH && prev.text.isBlank()
            if (isEmptyParagraph && prevIsEmptyParagraph) {
                continue
            }
            out.add(block)
        }
        return out
    }

    /**
     * Ensures an editable PARAGRAPH block exists before and after every block:
     * - If the list is empty, returns a single empty PARAGRAPH.
     * - The first block is always a PARAGRAPH (prepends an empty one if needed).
     * - An empty PARAGRAPH is inserted between any two adjacent blocks
     *   (including adjacent lists or adjacent non-empty paragraphs).
     * - The last block is always a PARAGRAPH (appends an empty one if needed).
     * - Consecutive empty PARAGRAPH blocks are collapsed into one.
     * Empty paragraphs serialize to nothing, leaving the stored Markdown unchanged.
     */
    fun ensureTextBlocks(blocks: List<MdBlock>): List<MdBlock> {
        fun isEmptyField(block: MdBlock): Boolean =
            block.kind == BlockKind.PARAGRAPH && block.text.isBlank()
        if (blocks.isEmpty()) return listOf(MdBlock(BlockKind.PARAGRAPH))
        val out = ArrayList<MdBlock>(blocks.size * 2 + 1)
        for (block in blocks) {
            if (out.isEmpty()) {
                if (block.kind != BlockKind.PARAGRAPH) {
                    out.add(MdBlock(BlockKind.PARAGRAPH))
                }
            } else if (!isEmptyField(out.last()) && !isEmptyField(block)) {
                out.add(MdBlock(BlockKind.PARAGRAPH))
            }
            out.add(block)
        }
        if (out.isEmpty() || out.last().kind != BlockKind.PARAGRAPH) {
            out.add(MdBlock(BlockKind.PARAGRAPH))
        }
        return mergeAdjacentEmptyParagraphs(out)
    }

    /**
     * Removes an empty list item when Backspace is pressed inside it.
     * The first item and the only item of a list are never removed.
     */
    fun removeEmptyListItem(
        blocks: List<MdBlock>,
        blockIndex: Int,
        itemIndex: Int
    ): EnterSplitResult? {
        val block = blocks.getOrNull(blockIndex) ?: return null
        if (!block.isList) return null
        val items = block.listItems()
        if (itemIndex <= 0 || itemIndex >= items.size) return null
        if (items[itemIndex].text.isNotEmpty()) return null
        if (items.size <= 1) return null
        val updatedItems = items.toMutableList().apply { removeAt(itemIndex) }
        val updated = blocks.toMutableList()
        updated[blockIndex] = block.withListItems(updatedItems)
        return EnterSplitResult(blocks = updated, focusItemId = updatedItems[itemIndex - 1].id)
    }

    /**
     * Convenience wrapper for single-item or index-0 Enter splits.
     */
    fun splitOnEnter(blocks: List<MdBlock>, index: Int, newText: String): List<MdBlock>? =
        splitListItemOnEnter(blocks, index, 0, newText)?.blocks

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
