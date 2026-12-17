package app.kapsula.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}

class DocumentV13Test {

    @Test
    fun checklistRoundTripsWithoutBecomingNumberedList() {
        val md = "- [ ] First task\n- [x] Done task\n- [ ] Third"
        val blocks = MarkdownDocument.parse(md)
        assertEquals(3, blocks.size)
        assertTrue(blocks.all { it.kind == BlockKind.CHECKLIST })
        assertTrue(blocks[1].checked)
        val out = MarkdownDocument.serialize(blocks)
        assertEquals(md, out)

        // Re-parsing the serialized output yields the same checklist blocks.
        val reparsed = MarkdownDocument.parse(out)
        assertTrue(reparsed.all { it.kind == BlockKind.CHECKLIST })
        assertEquals(listOf(false, true, false), reparsed.map { it.checked })
        assertTrue(reparsed.none { it.text.contains("[ ]") || it.text.contains("[x]") })
    }

    @Test
    fun legacyCorruptedNumberedChecklistIsRecoveredAsChecklist() {
        val corrupted = "1. [] Task A\n2. [x] Task B"
        val blocks = MarkdownDocument.parse(corrupted)
        assertEquals(2, blocks.size)
        assertTrue(blocks.all { it.kind == BlockKind.CHECKLIST })
        assertEquals("Task A", blocks[0].text)
        assertFalse(blocks[0].checked)
        assertEquals("Task B", blocks[1].text)
        assertTrue(blocks[1].checked)
        assertEquals("- [ ] Task A\n- [x] Task B", MarkdownDocument.serialize(blocks))
    }

    @Test
    fun enterSplitsNumberedItemAndIncrementsNumber() {
        val blocks = listOf(
            MdBlock(BlockKind.NUMBERED, number = 1, text = "First"),
            MdBlock(BlockKind.NUMBERED, number = 2, text = "Second")
        )
        val split = MarkdownDocument.splitOnEnter(blocks, 0, "First\ncontinued")!!
        assertEquals(3, split.size)
        assertEquals("First", split[0].text)
        assertEquals(BlockKind.NUMBERED, split[1].kind)
        assertEquals(2, split[1].number)
        assertEquals("continued", split[1].text)
        // Existing following item is preserved.
        assertEquals("Second", split[2].text)
    }

    @Test
    fun enterSplitsChecklistAndAddsUncheckedItem() {
        val blocks = listOf(MdBlock(BlockKind.CHECKLIST, text = "Done", checked = true))
        val split = MarkdownDocument.splitOnEnter(blocks, 0, "Done\nnext")!!
        assertEquals(2, split.size)
        assertEquals("Done", split[0].text)
        assertTrue(split[0].checked)
        assertEquals(BlockKind.CHECKLIST, split[1].kind)
        assertEquals("next", split[1].text)
        assertFalse(split[1].checked)
    }

    @Test
    fun enterOnEmptyListItemConvertsToParagraph() {
        val blocks = listOf(MdBlock(BlockKind.BULLET, text = ""))
        val split = MarkdownDocument.splitOnEnter(blocks, 0, "\n")!!
        assertEquals(1, split.size)
        assertEquals(BlockKind.PARAGRAPH, split[0].kind)
        assertEquals("", split[0].text)
    }

    @Test
    fun enterOnParagraphIsNotHandledByListSplitter() {
        val blocks = listOf(MdBlock(BlockKind.PARAGRAPH, text = "Hello"))
        assertNull(MarkdownDocument.splitOnEnter(blocks, 0, "Hello\nworld"))
    }

    @Test
    fun creatingListBlocksProducesSerializableKinds() {
        val bullet = MdBlock(BlockKind.BULLET, text = "")
        val numbered = MdBlock(BlockKind.NUMBERED, number = 1, text = "")
        val checklist = MdBlock(BlockKind.CHECKLIST, text = "")
        assertEquals(BlockKind.BULLET, bullet.kind)
        assertEquals(1, numbered.number)
        assertFalse(checklist.checked)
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
        val split = MarkdownDocument.splitOnEnter(blocks, 0, "First\nsecond")!!
        assertEquals(2, split.size)
        assertEquals("First", split[0].text)
        assertEquals(BlockKind.BULLET, split[1].kind)
        assertEquals("second", split[1].text)
    }

    @Test
    fun enterSplitChecklistKeepsOriginalCheckedState() {
        val blocks = listOf(MdBlock(BlockKind.CHECKLIST, text = "Done item", checked = true))
        val split = MarkdownDocument.splitOnEnter(blocks, 0, "Done item\n")!!
        assertEquals(2, split.size)
        assertTrue(split[0].checked)
        assertFalse(split[1].checked)
        assertEquals("", split[1].text)
    }

    @Test
    fun enterSplitInsertsNewItemRightAfterOriginal() {
        val blocks = listOf(
            MdBlock(BlockKind.BULLET, text = "one"),
            MdBlock(BlockKind.PARAGRAPH, text = "after")
        )
        val split = MarkdownDocument.splitOnEnter(blocks, 0, "one\ntwo")!!
        assertEquals(3, split.size)
        assertEquals(BlockKind.BULLET, split[1].kind)
        assertEquals("two", split[1].text)
        assertEquals(BlockKind.PARAGRAPH, split[2].kind)
        assertEquals("after", split[2].text)
    }

    @Test
    fun numberedSplitRenumbersFollowingSiblings() {
        val blocks = listOf(
            MdBlock(BlockKind.NUMBERED, number = 1, text = "one"),
            MdBlock(BlockKind.NUMBERED, number = 2, text = "two")
        )
        val split = MarkdownDocument.splitOnEnter(blocks, 0, "one\nmiddle")!!
        assertEquals(3, split.size)
        assertEquals(1, split[0].number)
        assertEquals(2, split[1].number)
        assertEquals("middle", split[1].text)
        assertEquals(3, split[2].number)
        assertEquals("two", split[2].text)
    }

    @Test
    fun audioBlocksParseAndSerializeRoundTrip() {
        val md = "Intro\n!audio[voice.m4a](kapsula-attachment://aud-42)"
        val blocks = MarkdownDocument.parse(md)
        assertEquals(2, blocks.size)
        val audio = blocks[1]
        assertEquals(BlockKind.AUDIO, audio.kind)
        assertEquals("aud-42", audio.imageId)
        assertEquals("voice.m4a", audio.imageAlt)
        assertEquals(md, MarkdownDocument.serialize(blocks))
    }
}
