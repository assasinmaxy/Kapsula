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
            listOf(
                BlockKind.PARAGRAPH,
                BlockKind.PARAGRAPH,
                BlockKind.TABLE,
                BlockKind.PARAGRAPH,
                BlockKind.PARAGRAPH
            ),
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
            listOf(
                BlockKind.PARAGRAPH,
                BlockKind.PARAGRAPH,
                BlockKind.BULLET,
                BlockKind.PARAGRAPH,
                BlockKind.PARAGRAPH,
                BlockKind.PARAGRAPH,
                BlockKind.TABLE,
                BlockKind.PARAGRAPH
            ),
            res1.blocks.map { it.kind }
        )
        assertEquals("Hello ", res1.blocks[0].text)
        assertEquals("world", res1.blocks[4].text)
        assertEquals(listAtCaret.uid, res1.blocks[2].uid)

        // Cursor inside the table -> inserts the new block after the table, separated by an editable paragraph.
        val listAfterTable = MdBlock(BlockKind.CHECKLIST, items = listOf(MdListItem(text = "")))
        val res2 = MarkdownDocument.insertBlockAtCaret(blocks, focusedBlockIndex = 1, caretOffset = null, newBlock = listAfterTable)
        assertEquals(
            listOf(
                BlockKind.PARAGRAPH,
                BlockKind.PARAGRAPH,
                BlockKind.TABLE,
                BlockKind.PARAGRAPH,
                BlockKind.CHECKLIST,
                BlockKind.PARAGRAPH
            ),
            res2.blocks.map { it.kind }
        )
        assertEquals(listAfterTable.uid, res2.blocks[4].uid)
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
            listOf(BlockKind.PARAGRAPH, BlockKind.PARAGRAPH, BlockKind.CODE, BlockKind.PARAGRAPH),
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

    @Test
    fun ensureTextBlocksInsertsEmptyParagraphBetweenImageAndQuote() {
        val image = MdBlock(BlockKind.IMAGE, imageAlt = "pic.png", imageId = "img-1")
        val quote = MdBlock(BlockKind.QUOTE, text = "Some quote")
        val normalized = MarkdownDocument.ensureTextBlocks(listOf(image, quote))

        assertEquals(
            listOf(
                BlockKind.PARAGRAPH,
                BlockKind.IMAGE,
                BlockKind.PARAGRAPH,
                BlockKind.QUOTE,
                BlockKind.PARAGRAPH
            ),
            normalized.map { it.kind }
        )
        assertEquals("", normalized[0].text)
        assertEquals("", normalized[2].text)
        assertEquals("", normalized[4].text)
        assertEquals(image.uid, normalized[1].uid)
        assertEquals(quote.uid, normalized[3].uid)
    }

    @Test
    fun ensureTextBlocksInsertsEmptyParagraphsBetweenMultipleAdjacentBlocks() {
        val image = MdBlock(BlockKind.IMAGE, imageAlt = "pic.png", imageId = "img-1")
        val quote = MdBlock(BlockKind.QUOTE, text = "Quote")
        val table = MdBlock(BlockKind.TABLE, table = MdTable(listOf("A", "B"), listOf(listOf("1", "2"))))
        val normalized = MarkdownDocument.ensureTextBlocks(listOf(image, quote, table))

        assertEquals(
            listOf(
                BlockKind.PARAGRAPH,
                BlockKind.IMAGE,
                BlockKind.PARAGRAPH,
                BlockKind.QUOTE,
                BlockKind.PARAGRAPH,
                BlockKind.TABLE,
                BlockKind.PARAGRAPH
            ),
            normalized.map { it.kind }
        )
        assertTrue(normalized.filter { it.kind == BlockKind.PARAGRAPH }.all { it.text.isEmpty() })

        // Verify separation across all non-paragraph block kinds (including list-list).
        val allKinds = listOf(
            MdBlock(BlockKind.HEADING_1, text = "H1"),
            MdBlock(BlockKind.HEADING_2, text = "H2"),
            MdBlock(BlockKind.HEADING_3, text = "H3"),
            MdBlock(BlockKind.BULLET, items = listOf(MdListItem(text = "b"))),
            MdBlock(BlockKind.NUMBERED, items = listOf(MdListItem(text = "n"))),
            MdBlock(BlockKind.CHECKLIST, items = listOf(MdListItem(text = "c"))),
            MdBlock(BlockKind.QUOTE, text = "q"),
            MdBlock(BlockKind.CODE, code = "x"),
            MdBlock(BlockKind.DIVIDER),
            MdBlock(BlockKind.AUDIO, imageAlt = "a.m4a", imageId = "aud-1"),
            MdBlock(BlockKind.IMAGE, imageAlt = "i.png", imageId = "img-2"),
            MdBlock(BlockKind.TABLE, table = MdTable(listOf("C"), emptyList()))
        )
        val separated = MarkdownDocument.ensureTextBlocks(allKinds)
        assertEquals(BlockKind.PARAGRAPH, separated.first().kind)
        assertEquals(BlockKind.PARAGRAPH, separated.last().kind)
        for (idx in 0 until separated.lastIndex) {
            assertFalse(
                "Adjacent non-paragraph blocks at $idx: ${separated[idx].kind} -> ${separated[idx + 1].kind}",
                separated[idx].kind != BlockKind.PARAGRAPH && separated[idx + 1].kind != BlockKind.PARAGRAPH
            )
        }

        // Adjacent lists also receive an empty paragraph field between them and around them.
        val lists = listOf(
            MdBlock(BlockKind.BULLET, items = listOf(MdListItem(text = "b"))),
            MdBlock(BlockKind.NUMBERED, items = listOf(MdListItem(text = "n"))),
            MdBlock(BlockKind.CHECKLIST, items = listOf(MdListItem(text = "c")))
        )
        assertEquals(
            listOf(
                BlockKind.PARAGRAPH,
                BlockKind.BULLET,
                BlockKind.PARAGRAPH,
                BlockKind.NUMBERED,
                BlockKind.PARAGRAPH,
                BlockKind.CHECKLIST,
                BlockKind.PARAGRAPH
            ),
            MarkdownDocument.ensureTextBlocks(lists).map { it.kind }
        )
    }

    @Test
    fun ensureTextBlocksSurroundsParagraphAndTableAndSerializeSkipsEmptyFields() {
        val pA = MdBlock(BlockKind.PARAGRAPH, text = "a")
        val pB = MdBlock(BlockKind.PARAGRAPH, text = "b")
        val table = MdBlock(BlockKind.TABLE, table = MdTable(listOf("A", "B"), listOf(listOf("1", "2"))))

        val pAndTable = MarkdownDocument.ensureTextBlocks(listOf(pA, table))
        assertEquals(
            listOf(BlockKind.PARAGRAPH, BlockKind.PARAGRAPH, BlockKind.TABLE, BlockKind.PARAGRAPH),
            pAndTable.map { it.kind }
        )
        assertEquals("a", pAndTable[0].text)
        assertEquals("", pAndTable[1].text)
        assertEquals("", pAndTable[3].text)
        assertEquals(MarkdownDocument.serialize(listOf(pA, table)), MarkdownDocument.serialize(pAndTable))

        val twoParagraphs = MarkdownDocument.ensureTextBlocks(listOf(pA, pB))
        assertEquals(
            listOf(BlockKind.PARAGRAPH, BlockKind.PARAGRAPH, BlockKind.PARAGRAPH),
            twoParagraphs.map { it.kind }
        )
        assertEquals("a", twoParagraphs[0].text)
        assertEquals("", twoParagraphs[1].text)
        assertEquals("b", twoParagraphs[2].text)
        assertEquals(MarkdownDocument.serialize(listOf(pA, pB)), MarkdownDocument.serialize(twoParagraphs))
    }

    @Test
    fun ensureTextBlocksIsIdempotent() {
        val samples = listOf(
            emptyList(),
            listOf(MdBlock(BlockKind.PARAGRAPH, text = "a"), MdBlock(BlockKind.TABLE, table = MdTable(listOf("H"), emptyList()))),
            listOf(MdBlock(BlockKind.PARAGRAPH, text = "a"), MdBlock(BlockKind.PARAGRAPH, text = "b")),
            listOf(MdBlock(BlockKind.IMAGE, imageAlt = "a.png", imageId = "1"), MdBlock(BlockKind.QUOTE, text = "q")),
            listOf(
                MdBlock(BlockKind.IMAGE, imageAlt = "a.png", imageId = "1"),
                MdBlock(BlockKind.QUOTE, text = "q"),
                MdBlock(BlockKind.TABLE, table = MdTable(listOf("H"), listOf(listOf("v"))))
            ),
            listOf(
                MdBlock(BlockKind.HEADING_1, text = "Title"),
                MdBlock(BlockKind.PARAGRAPH, text = "Body"),
                MdBlock(BlockKind.BULLET, items = listOf(MdListItem(text = "Item"))),
                MdBlock(BlockKind.CHECKLIST, items = listOf(MdListItem(text = "Todo")))
            )
        )
        samples.forEach { sample ->
            val once = MarkdownDocument.ensureTextBlocks(sample)
            val twice = MarkdownDocument.ensureTextBlocks(once)
            assertEquals(once, twice)
        }
    }

    @Test
    fun ensureTextBlocksSerializesAndReparsesWithoutLosingElementsOrGaps() {
        val image = MdBlock(BlockKind.IMAGE, imageAlt = "photo.jpg", imageId = "img-1")
        val quote = MdBlock(BlockKind.QUOTE, text = "Quoted text")
        val table = MdBlock(BlockKind.TABLE, table = MdTable(listOf("Col1", "Col2"), listOf(listOf("a", "b"))))

        val normalized = MarkdownDocument.ensureTextBlocks(listOf(image, quote, table))
        val markdown = MarkdownDocument.serialize(normalized)

        assertTrue(markdown.contains("![photo.jpg](kapsula-attachment://img-1)\n\n> Quoted text"))
        assertTrue(markdown.contains("> Quoted text\n\n| Col1 | Col2 |"))

        val reparsed = MarkdownDocument.ensureTextBlocks(MarkdownDocument.parse(markdown))
        assertEquals(normalized.map { it.kind }, reparsed.map { it.kind })
        assertEquals(markdown, MarkdownDocument.serialize(reparsed))
    }

    @Test
    fun insertBlockAtCaretKeepsEmptyParagraphBetweenAdjacentInsertedBlocks() {
        val start = MarkdownDocument.ensureTextBlocks(emptyList())
        val image = MdBlock(BlockKind.IMAGE, imageAlt = "pic.jpg", imageId = "img-9")
        val afterImage = MarkdownDocument.insertBlockAtCaret(
            blocks = start,
            focusedBlockIndex = 0,
            caretOffset = 0,
            newBlock = image
        )
        // Focus moves to the empty paragraph after the image; inserting a quote there must still keep an empty paragraph between image and quote.
        val imageIdx = afterImage.blocks.indexOfFirst { it.uid == image.uid }
        val quote = MdBlock(BlockKind.QUOTE, text = "")
        val afterQuote = MarkdownDocument.insertBlockAtCaret(
            blocks = afterImage.blocks,
            focusedBlockIndex = imageIdx + 1,
            caretOffset = 0,
            newBlock = quote
        )
        assertEquals(
            listOf(
                BlockKind.PARAGRAPH,
                BlockKind.IMAGE,
                BlockKind.PARAGRAPH,
                BlockKind.QUOTE,
                BlockKind.PARAGRAPH
            ),
            afterQuote.blocks.map { it.kind }
        )
    }
}
