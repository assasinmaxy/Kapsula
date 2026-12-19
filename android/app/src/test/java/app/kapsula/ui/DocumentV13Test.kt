package app.kapsula.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeMetricsTest {

    @Test
    fun shortLeftSwipeResolvesToFavorite() {
        val width = 1000f
        // 20% of the row is within the favorite threshold but below delete.
        assertEquals(SwipeAction.FAVORITE, SwipeMetrics.resolveAction(-200f, width, allowFavorite = true))
    }

    @Test
    fun longLeftSwipeResolvesToDelete() {
        val width = 1000f
        assertEquals(SwipeAction.DELETE, SwipeMetrics.resolveAction(-450f, width, allowFavorite = true))
    }

    @Test
    fun tinyOrRightSwipeDoesNothing() {
        val width = 1000f
        assertEquals(SwipeAction.NONE, SwipeMetrics.resolveAction(-40f, width, allowFavorite = true))
        assertEquals(SwipeAction.NONE, SwipeMetrics.resolveAction(300f, width, allowFavorite = true))
        assertEquals(SwipeAction.NONE, SwipeMetrics.resolveAction(0f, width, allowFavorite = true))
    }

    @Test
    fun foldersUseSingleDeleteZone() {
        val width = 1000f
        assertEquals(SwipeAction.DELETE, SwipeMetrics.resolveAction(-450f, width, allowFavorite = false))
        assertEquals(SwipeAction.NONE, SwipeMetrics.resolveAction(-200f, width, allowFavorite = false))
    }

    @Test
    fun maxSwipeWidthMatchesRevealedZones() {
        assertEquals(500f, SwipeMetrics.maxSwipePx(1000f, allowFavorite = true), 0.01f)
        assertTrue(SwipeMetrics.maxSwipePx(1000f, allowFavorite = false) > 400f)
    }

    @Test
    fun squareActionButtonsMatchRowHeight() {
        assertEquals(175, computeButtonSidePx(rowWidthPx = 2400, rowHeightPx = 175, allowFavorite = true))
        assertEquals(175, computeButtonSidePx(rowWidthPx = 2400, rowHeightPx = 175, allowFavorite = false))
        assertEquals(350f, computeRevealWidthPx(rowWidthPx = 2400, rowHeightPx = 175, allowFavorite = true), 0.01f)
        assertEquals(175f, computeRevealWidthPx(rowWidthPx = 2400, rowHeightPx = 175, allowFavorite = false), 0.01f)
    }

    @Test
    fun deleteButtonRoundsLeftCornersAndKeepsRightEdgeStraightWhenNextToFavorite() {
        val density = Density(density = 2f)
        val size = Size(175f, 175f)
        val expectedRadiusPx = with(density) { KapsulaDimens.cornerMedium.toPx() }

        val noteShape = deleteButtonShape(allowFavorite = true)
        assertEquals(expectedRadiusPx, noteShape.topStart.toPx(size, density), 0.01f)
        assertEquals(expectedRadiusPx, noteShape.bottomStart.toPx(size, density), 0.01f)
        assertEquals(0f, noteShape.topEnd.toPx(size, density), 0.01f)
        assertEquals(0f, noteShape.bottomEnd.toPx(size, density), 0.01f)

        val folderShape = deleteButtonShape(allowFavorite = false)
        assertEquals(expectedRadiusPx, folderShape.topStart.toPx(size, density), 0.01f)
        assertEquals(expectedRadiusPx, folderShape.bottomStart.toPx(size, density), 0.01f)
        assertEquals(expectedRadiusPx, folderShape.topEnd.toPx(size, density), 0.01f)
        assertEquals(expectedRadiusPx, folderShape.bottomEnd.toPx(size, density), 0.01f)
    }

    @Test
    fun favoriteButtonRoundsRightCornersAndKeepsLeftEdgeStraight() {
        val density = Density(density = 2f)
        val size = Size(175f, 175f)
        val expectedRadiusPx = with(density) { KapsulaDimens.cornerMedium.toPx() }

        val favShape = favoriteButtonShape()
        assertEquals(0f, favShape.topStart.toPx(size, density), 0.01f)
        assertEquals(0f, favShape.bottomStart.toPx(size, density), 0.01f)
        assertEquals(expectedRadiusPx, favShape.topEnd.toPx(size, density), 0.01f)
        assertEquals(expectedRadiusPx, favShape.bottomEnd.toPx(size, density), 0.01f)
    }
}

class DocumentV13Test {

    @Test
    fun checklistRoundTripsWithoutBecomingNumberedList() {
        val md = "- [ ] First task\n- [x] Done task\n- [ ] Third"
        val blocks = MarkdownDocument.parse(md)
        assertEquals(1, blocks.size)
        assertEquals(BlockKind.CHECKLIST, blocks[0].kind)
        val items = blocks[0].listItems()
        assertEquals(3, items.size)
        assertTrue(items[1].checked)
        val out = MarkdownDocument.serialize(blocks)
        assertEquals(md, out)

        // Re-parsing the serialized output yields a single checklist block with the same items.
        val reparsed = MarkdownDocument.parse(out)
        assertEquals(1, reparsed.size)
        assertEquals(BlockKind.CHECKLIST, reparsed[0].kind)
        assertEquals(listOf(false, true, false), reparsed[0].listItems().map { it.checked })
        assertTrue(reparsed[0].listItems().none { it.text.contains("[ ]") || it.text.contains("[x]") })
    }

    @Test
    fun legacyCorruptedNumberedChecklistIsRecoveredAsChecklist() {
        val corrupted = "1. [] Task A\n2. [x] Task B"
        val blocks = MarkdownDocument.parse(corrupted)
        assertEquals(1, blocks.size)
        assertEquals(BlockKind.CHECKLIST, blocks[0].kind)
        val items = blocks[0].listItems()
        assertEquals(2, items.size)
        assertEquals("Task A", items[0].text)
        assertFalse(items[0].checked)
        assertEquals("Task B", items[1].text)
        assertTrue(items[1].checked)
        assertEquals("- [ ] Task A\n- [x] Task B", MarkdownDocument.serialize(blocks))
    }

    @Test
    fun enterSplitsNumberedItemInsideSameListBlock() {
        val blocks = listOf(
            MdBlock(
                kind = BlockKind.NUMBERED,
                number = 1,
                items = listOf(MdListItem(text = "First"), MdListItem(text = "Second"))
            )
        )
        val res = MarkdownDocument.splitListItemOnEnter(blocks, 0, 0, "First\ncontinued")!!
        assertEquals(1, res.blocks.size)
        val items = res.blocks[0].listItems()
        assertEquals(3, items.size)
        assertEquals(listOf("First", "continued", "Second"), items.map { it.text })
        assertEquals(items[1].id, res.focusItemId)
        assertEquals("1. First\n2. continued\n3. Second", MarkdownDocument.serialize(res.blocks))
    }

    @Test
    fun enterSplitsChecklistAndAddsUncheckedItem() {
        val blocks = listOf(MdBlock(BlockKind.CHECKLIST, text = "Done", checked = true))
        val res = MarkdownDocument.splitListItemOnEnter(blocks, 0, 0, "Done\nnext")!!
        assertEquals(1, res.blocks.size)
        val items = res.blocks[0].listItems()
        assertEquals(2, items.size)
        assertEquals("Done", items[0].text)
        assertTrue(items[0].checked)
        assertEquals("next", items[1].text)
        assertFalse(items[1].checked)
        assertEquals(items[1].id, res.focusItemId)
    }

    @Test
    fun enterOnEmptyListItemConvertsToParagraph() {
        val blocks = listOf(MdBlock(BlockKind.BULLET, text = ""))
        val res = MarkdownDocument.splitListItemOnEnter(blocks, 0, 0, "\n")!!
        assertEquals(1, res.blocks.size)
        assertEquals(BlockKind.PARAGRAPH, res.blocks[0].kind)
        assertEquals("", res.blocks[0].text)
        assertEquals(res.blocks[0].uid, res.focusBlockUid)
    }

    @Test
    fun enterOnEmptyTrailingItemExitsMultiItemListIntoParagraph() {
        val blocks = listOf(
            MdBlock(
                kind = BlockKind.NUMBERED,
                number = 1,
                items = listOf(MdListItem(text = "First"), MdListItem(text = ""))
            )
        )
        val res = MarkdownDocument.splitListItemOnEnter(blocks, 0, 1, "\n")!!
        assertEquals(2, res.blocks.size)
        assertEquals(BlockKind.NUMBERED, res.blocks[0].kind)
        assertEquals(listOf("First"), res.blocks[0].listItems().map { it.text })
        assertEquals(BlockKind.PARAGRAPH, res.blocks[1].kind)
        assertEquals(res.blocks[1].uid, res.focusBlockUid)
        assertEquals("1. First", MarkdownDocument.serialize(res.blocks))
    }

    @Test
    fun enterOnParagraphIsNotHandledByListSplitter() {
        val blocks = listOf(MdBlock(BlockKind.PARAGRAPH, text = "Hello"))
        assertNull(MarkdownDocument.splitOnEnter(blocks, 0, "Hello\nworld"))
    }

    @Test
    fun creatingListBlocksProducesSerializableKinds() {
        val bullet = MdBlock(BlockKind.BULLET, items = listOf(MdListItem(text = "")))
        val numbered = MdBlock(BlockKind.NUMBERED, number = 1, items = listOf(MdListItem(text = "")))
        val checklist = MdBlock(BlockKind.CHECKLIST, items = listOf(MdListItem(text = "")))
        assertEquals(BlockKind.BULLET, bullet.kind)
        assertEquals(1, numbered.number)
        assertFalse(checklist.listItems().first().checked)
        // Each list kind must survive serialize/parse unchanged.
        for (block in listOf(bullet, numbered, checklist)) {
            val parsed = MarkdownDocument.parse(MarkdownDocument.serialize(listOf(block)))
            assertEquals(1, parsed.size)
            assertEquals(block.kind, parsed[0].kind)
        }
    }

    @Test
    fun enterSplitsBulletItemAndKeepsCursorTextPlacement() {
        val blocks = listOf(MdBlock(BlockKind.BULLET, text = "First"))
        val res = MarkdownDocument.splitListItemOnEnter(blocks, 0, 0, "First\nsecond")!!
        assertEquals(1, res.blocks.size)
        assertEquals(listOf("First", "second"), res.blocks[0].listItems().map { it.text })
        assertEquals("- First\n- second", MarkdownDocument.serialize(res.blocks))
    }

    @Test
    fun enterSplitChecklistKeepsOriginalCheckedState() {
        val blocks = listOf(MdBlock(BlockKind.CHECKLIST, text = "Done item", checked = true))
        val res = MarkdownDocument.splitListItemOnEnter(blocks, 0, 0, "Done item\n")!!
        assertEquals(1, res.blocks.size)
        val items = res.blocks[0].listItems()
        assertEquals(2, items.size)
        assertTrue(items[0].checked)
        assertFalse(items[1].checked)
        assertEquals("", items[1].text)
    }

    @Test
    fun separateBlocksAndListsAreSeparatedByBlankLineAndStayDistinct() {
        val listA = MdBlock(BlockKind.NUMBERED, number = 1, items = listOf(MdListItem(text = "A1"), MdListItem(text = "A2")))
        val listB = MdBlock(BlockKind.NUMBERED, number = 1, items = listOf(MdListItem(text = "B1")))
        val serialized = MarkdownDocument.serialize(listOf(listA, listB))
        assertEquals("1. A1\n2. A2\n\n1. B1", serialized)
        val reparsed = MarkdownDocument.parse(serialized)
        assertEquals(2, reparsed.size)
        assertEquals(listOf("A1", "A2"), reparsed[0].listItems().map { it.text })
        assertEquals(listOf("B1"), reparsed[1].listItems().map { it.text })
    }

    @Test
    fun enterSplitInsertsNewItemRightAfterOriginalWithinSameList() {
        val blocks = listOf(
            MdBlock(BlockKind.BULLET, text = "one"),
            MdBlock(BlockKind.PARAGRAPH, text = "after")
        )
        val res = MarkdownDocument.splitListItemOnEnter(blocks, 0, 0, "one\ntwo")!!
        assertEquals(2, res.blocks.size)
        assertEquals(BlockKind.BULLET, res.blocks[0].kind)
        assertEquals(listOf("one", "two"), res.blocks[0].listItems().map { it.text })
        assertEquals(BlockKind.PARAGRAPH, res.blocks[1].kind)
        assertEquals("after", res.blocks[1].text)
        assertEquals("- one\n- two\n\nafter", MarkdownDocument.serialize(res.blocks))
    }

    @Test
    fun numberedSplitRenumbersItemsInMarkdown() {
        val blocks = listOf(
            MdBlock(
                BlockKind.NUMBERED,
                number = 1,
                items = listOf(MdListItem(text = "one"), MdListItem(text = "two"))
            )
        )
        val res = MarkdownDocument.splitListItemOnEnter(blocks, 0, 0, "one\nmiddle")!!
        assertEquals(1, res.blocks.size)
        assertEquals(listOf("one", "middle", "two"), res.blocks[0].listItems().map { it.text })
        assertEquals("1. one\n2. middle\n3. two", MarkdownDocument.serialize(res.blocks))
    }

    @Test
    fun backspaceRemovesEmptyNonFirstListItem() {
        val blocks = listOf(
            MdBlock(
                kind = BlockKind.NUMBERED,
                number = 1,
                items = listOf(
                    MdListItem(text = "First"),
                    MdListItem(text = ""),
                    MdListItem(text = "Third")
                )
            )
        )
        val res = MarkdownDocument.removeEmptyListItem(blocks, 0, 1)!!
        assertEquals(1, res.blocks.size)
        val items = res.blocks[0].listItems()
        assertEquals(listOf("First", "Third"), items.map { it.text })
        assertEquals(items[0].id, res.focusItemId)
        assertEquals("1. First\n2. Third", MarkdownDocument.serialize(res.blocks))
    }

    @Test
    fun backspaceDoesNotRemoveFirstOrOnlyEmptyItem() {
        val single = listOf(MdBlock(BlockKind.BULLET, items = listOf(MdListItem(text = ""))))
        assertNull(MarkdownDocument.removeEmptyListItem(single, 0, 0))

        val multi = listOf(
            MdBlock(
                kind = BlockKind.BULLET,
                items = listOf(MdListItem(text = ""), MdListItem(text = "second"))
            )
        )
        // First item is protected even when empty.
        assertNull(MarkdownDocument.removeEmptyListItem(multi, 0, 0))
        // Non-empty item is never removed by Backspace.
        assertNull(MarkdownDocument.removeEmptyListItem(multi, 0, 1))
    }

    @Test
    fun emptyNoteHasNoBlocksAndSerializesToEmpty() {
        assertTrue(MarkdownDocument.parse("").isEmpty())
        val uiBlocks = MarkdownDocument.ensureTextBlocks(emptyList())
        assertEquals(1, uiBlocks.size)
        assertEquals(BlockKind.PARAGRAPH, uiBlocks[0].kind)
        assertTrue(uiBlocks[0].text.isEmpty())
        assertEquals("", MarkdownDocument.serialize(uiBlocks))
    }

    @Test
    fun structuredBlocksAlwaysGetSurroundingTextBlocks() {
        val table = MdBlock(BlockKind.TABLE, table = MdTable(listOf("A", "B"), emptyList()))
        val image = MdBlock(BlockKind.IMAGE, imageAlt = "photo.jpg", imageId = "att-1")
        val normalized = MarkdownDocument.ensureTextBlocks(listOf(table, image))
        assertEquals(5, normalized.size)
        assertEquals(
            listOf(BlockKind.PARAGRAPH, BlockKind.TABLE, BlockKind.PARAGRAPH, BlockKind.IMAGE, BlockKind.PARAGRAPH),
            normalized.map { it.kind }
        )
        // Text typed before the table stays between blocks and round-trips.
        val typed = listOf(
            MdBlock(BlockKind.PARAGRAPH, text = "Before"),
            table.copy(uid = normalized[1].uid),
            MdBlock(BlockKind.PARAGRAPH, text = "After")
        )
        val markdown = MarkdownDocument.serialize(MarkdownDocument.ensureTextBlocks(typed))
        assertTrue(markdown.startsWith("Before\n\n| "))
        assertTrue(markdown.endsWith("\n\nAfter"))
        val reparsed = MarkdownDocument.ensureTextBlocks(MarkdownDocument.parse(markdown))
        assertEquals(
            listOf(BlockKind.PARAGRAPH, BlockKind.TABLE, BlockKind.PARAGRAPH),
            reparsed.map { it.kind }
        )
    }

    @Test
    fun insertBlockAtCaretSplitsTextAndFollowsTableBlock() {
        val blocks = listOf(
            MdBlock(BlockKind.PARAGRAPH, text = "Hello world"),
            MdBlock(BlockKind.TABLE, table = MdTable(listOf("A", "B"), listOf(listOf("1", "2"))))
        )
        // Caret in the middle of the paragraph ("Hello " | "world") -> inserts list right at caret.
        val listAtCaret = MdBlock(BlockKind.BULLET, items = listOf(MdListItem(text = "")))
        val res1 = MarkdownDocument.insertBlockAtCaret(blocks, focusedBlockIndex = 0, caretOffset = 6, newBlock = listAtCaret)
        assertEquals(
            listOf(BlockKind.PARAGRAPH, BlockKind.BULLET, BlockKind.PARAGRAPH, BlockKind.TABLE, BlockKind.PARAGRAPH),
            res1.blocks.map { it.kind }
        )
        assertEquals("Hello ", res1.blocks[0].text)
        assertEquals("world", res1.blocks[2].text)
        assertEquals(listAtCaret.uid, res1.blocks[1].uid)

        // Cursor inside the table -> inserts the new block immediately after the table.
        val listAfterTable = MdBlock(BlockKind.CHECKLIST, items = listOf(MdListItem(text = "")))
        val res2 = MarkdownDocument.insertBlockAtCaret(blocks, focusedBlockIndex = 1, caretOffset = null, newBlock = listAfterTable)
        assertEquals(
            listOf(BlockKind.PARAGRAPH, BlockKind.TABLE, BlockKind.CHECKLIST),
            res2.blocks.map { it.kind }
        )
        assertEquals(listAfterTable.uid, res2.blocks[2].uid)
    }

    @Test
    fun audioBlocksParseAndSerializeRoundTrip() {
        val md = "Intro\n\n!audio[voice.m4a](kapsula-attachment://aud-42)"
        val blocks = MarkdownDocument.parse(md)
        assertEquals(2, blocks.size)
        val audio = blocks[1]
        assertEquals(BlockKind.AUDIO, audio.kind)
        assertEquals("aud-42", audio.imageId)
        assertEquals("voice.m4a", audio.imageAlt)
        assertEquals(md, MarkdownDocument.serialize(blocks))
    }

    @Test
    fun codeBlockAlwaysGetsTrailingParagraphToExitCodeBlock() {
        // Inserting a code block into an empty document keeps an editable paragraph below it.
        val emptyDoc = listOf(MdBlock(BlockKind.PARAGRAPH, text = ""))
        val codeBlock = MdBlock(BlockKind.CODE, code = "")
        val inserted = MarkdownDocument.insertBlockAtCaret(emptyDoc, focusedBlockIndex = 0, caretOffset = 0, newBlock = codeBlock)
        assertEquals(
            listOf(BlockKind.PARAGRAPH, BlockKind.CODE, BlockKind.PARAGRAPH),
            inserted.blocks.map { it.kind }
        )
        assertEquals(codeBlock.uid, inserted.focusBlockUid)

        // Parsing a document ending with a code block ensures a trailing paragraph exists.
        val parsed = MarkdownDocument.ensureTextBlocks(MarkdownDocument.parse("Intro\n\n```\nval x = 1\n```"))
        assertEquals(
            listOf(BlockKind.PARAGRAPH, BlockKind.CODE, BlockKind.PARAGRAPH),
            parsed.map { it.kind }
        )

        // Empty trailing paragraph does not alter canonical serialized Markdown.
        assertEquals("Intro\n\n```\nval x = 1\n```", MarkdownDocument.serialize(parsed))
    }

    @Test
    fun splitQuoteOnBlankLineKeepsSingleNewlineAndExitsOnDoubleNewline() {
        val quote = MdBlock(BlockKind.QUOTE, text = "First line")
        val blocks = listOf(quote)

        // Single Enter inside quote must NOT split: stays multi-line inside QUOTE.
        assertNull(MarkdownDocument.splitQuoteOnBlankLine(blocks, 0, "First line\n"))

        // Second consecutive Enter (\n\n) exits QUOTE into a new PARAGRAPH.
        val exited = MarkdownDocument.splitQuoteOnBlankLine(blocks, 0, "First line\n\n")
        assertNotNull(exited)
        assertEquals(2, exited!!.blocks.size)
        assertEquals(BlockKind.QUOTE, exited.blocks[0].kind)
        assertEquals("First line", exited.blocks[0].text)
        assertEquals(BlockKind.PARAGRAPH, exited.blocks[1].kind)
        assertEquals("", exited.blocks[1].text)
        assertEquals(exited.blocks[1].uid, exited.focusBlockUid)

        // Text after \n\n is moved into the new PARAGRAPH.
        val withTrailing = MarkdownDocument.splitQuoteOnBlankLine(blocks, 0, "Line 1\nLine 2\n\nAfter")
        assertNotNull(withTrailing)
        assertEquals("Line 1\nLine 2", withTrailing!!.blocks[0].text)
        assertEquals("After", withTrailing.blocks[1].text)
        assertEquals(withTrailing.blocks[1].uid, withTrailing.focusBlockUid)

        // Empty quote exited via double Enter turns into a PARAGRAPH without leaving an empty quote.
        val emptyQuote = listOf(MdBlock(BlockKind.QUOTE, text = ""))
        val exitedEmpty = MarkdownDocument.splitQuoteOnBlankLine(emptyQuote, 0, "\n\n")
        assertNotNull(exitedEmpty)
        assertEquals(1, exitedEmpty!!.blocks.size)
        assertEquals(BlockKind.PARAGRAPH, exitedEmpty.blocks[0].kind)
    }

    @Test
    fun mergeAdjacentEmptyParagraphsCollapsesConsecutiveBlankParagraphs() {
        val p1 = MdBlock(BlockKind.PARAGRAPH, text = "")
        val p2 = MdBlock(BlockKind.PARAGRAPH, text = "   ")
        val p3 = MdBlock(BlockKind.PARAGRAPH, text = "\t")
        val nonEmpty = MdBlock(BlockKind.PARAGRAPH, text = "Content")
        val p4 = MdBlock(BlockKind.PARAGRAPH, text = "")
        val p5 = MdBlock(BlockKind.PARAGRAPH, text = "")

        val merged = MarkdownDocument.mergeAdjacentEmptyParagraphs(listOf(p1, p2, p3, nonEmpty, p4, p5))
        assertEquals(3, merged.size)
        // Keeps the first empty paragraph of each run (preserving its uid for focus).
        assertEquals(p1.uid, merged[0].uid)
        assertEquals("Content", merged[1].text)
        assertEquals(p4.uid, merged[2].uid)
    }

    @Test
    fun ensureTextBlocksGuaranteesTrailingParagraphAndMergesEmptyOnes() {
        val table = MdBlock(BlockKind.TABLE, table = MdTable(listOf("A", "B"), listOf(listOf("1", "2"))))
        val p1 = MdBlock(BlockKind.PARAGRAPH, text = "")
        val p2 = MdBlock(BlockKind.PARAGRAPH, text = "  ")
        val normalized = MarkdownDocument.ensureTextBlocks(listOf(p1, p2, table))

        assertEquals(
            listOf(BlockKind.PARAGRAPH, BlockKind.TABLE, BlockKind.PARAGRAPH),
            normalized.map { it.kind }
        )
        assertEquals(p1.uid, normalized[0].uid)
        assertEquals("", normalized.last().text)
        assertEquals("| A | B |\n| --- | --- |\n| 1 | 2 |", MarkdownDocument.serialize(normalized))
    }
}
