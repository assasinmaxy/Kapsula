package app.kapsula.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListBlockSpacingTest {

    @Test
    fun areSeparateListBlocksDetectsAllConsecutiveListPairsAndRejectsNonLists() {
        val bullet = MdBlock(BlockKind.BULLET, items = listOf(MdListItem(text = "a")))
        val numbered = MdBlock(BlockKind.NUMBERED, items = listOf(MdListItem(text = "1")))
        val checklist = MdBlock(BlockKind.CHECKLIST, items = listOf(MdListItem(text = "todo")))
        val paragraph = MdBlock(BlockKind.PARAGRAPH, text = "text")
        val heading = MdBlock(BlockKind.HEADING_1, text = "title")
        val quote = MdBlock(BlockKind.QUOTE, text = "quote")
        val code = MdBlock(BlockKind.CODE, code = "code")
        val divider = MdBlock(BlockKind.DIVIDER)

        assertFalse(areSeparateListBlocks(null, bullet))
        assertFalse(areSeparateListBlocks(paragraph, bullet))
        assertFalse(areSeparateListBlocks(bullet, paragraph))
        assertFalse(areSeparateListBlocks(heading, numbered))
        assertFalse(areSeparateListBlocks(checklist, quote))
        assertFalse(areSeparateListBlocks(code, bullet))
        assertFalse(areSeparateListBlocks(divider, checklist))

        assertTrue(areSeparateListBlocks(bullet, numbered))
        assertTrue(areSeparateListBlocks(numbered, bullet))
        assertTrue(areSeparateListBlocks(bullet, checklist))
        assertTrue(areSeparateListBlocks(numbered, checklist))
        assertTrue(areSeparateListBlocks(bullet, bullet))
        assertTrue(areSeparateListBlocks(numbered, numbered))
        assertTrue(areSeparateListBlocks(checklist, checklist))
    }

    @Test
    fun previewBlockSpacingIncreasesOnlyBetweenSeparateLists() {
        val paragraph = MdBlock(BlockKind.PARAGRAPH, text = "Intro")
        val bullet = MdBlock(BlockKind.BULLET, items = listOf(MdListItem(text = "One")))
        val numbered = MdBlock(BlockKind.NUMBERED, items = listOf(MdListItem(text = "Two")))

        assertEquals(0.dp, computePreviewBlockSpacing(null, paragraph))
        assertEquals(0.dp, computePreviewBlockSpacing(null, bullet))
        assertEquals(ListBlockDefaults.DefaultBlockSpacing, computePreviewBlockSpacing(paragraph, bullet))
        assertEquals(ListBlockDefaults.DefaultBlockSpacing, computePreviewBlockSpacing(bullet, paragraph))
        assertEquals(ListBlockDefaults.SeparateListSpacing, computePreviewBlockSpacing(bullet, numbered))
        assertTrue(ListBlockDefaults.SeparateListSpacing > ListBlockDefaults.DefaultBlockSpacing)
        assertTrue(ListBlockDefaults.ItemSpacing < ListBlockDefaults.DefaultBlockSpacing)
    }

    @Test
    fun extraTopPaddingForEditBlocksAppliesOnlyBetweenSeparateLists() {
        val paragraph = MdBlock(BlockKind.PARAGRAPH, text = "Intro")
        val bullet = MdBlock(BlockKind.BULLET, items = listOf(MdListItem(text = "One")))
        val checklist = MdBlock(BlockKind.CHECKLIST, items = listOf(MdListItem(text = "Task")))

        assertEquals(0.dp, computeExtraSeparateListTopPadding(null, bullet))
        assertEquals(0.dp, computeExtraSeparateListTopPadding(paragraph, bullet))
        assertEquals(0.dp, computeExtraSeparateListTopPadding(bullet, paragraph))
        assertEquals(
            ListBlockDefaults.ExtraSeparateListSpacing,
            computeExtraSeparateListTopPadding(bullet, checklist)
        )
        assertTrue(ListBlockDefaults.ExtraSeparateListSpacing > 0.dp)
    }

    @Test
    fun parsedSeparateListsTriggerIncreasedSpacingWhileSingleListRemainsOneBlock() {
        val mixed = MarkdownDocument.parse("- Bullet 1\n- Bullet 2\n1. Number 1\n2. Number 2")
        assertEquals(listOf(BlockKind.BULLET, BlockKind.NUMBERED), mixed.map { it.kind })
        assertEquals(
            ListBlockDefaults.SeparateListSpacing,
            computePreviewBlockSpacing(mixed[0], mixed[1])
        )

        val sameKindSeparated = MarkdownDocument.parse("- A\n- B\n\n- C\n- D")
        assertEquals(listOf(BlockKind.BULLET, BlockKind.BULLET), sameKindSeparated.map { it.kind })
        assertEquals(
            ListBlockDefaults.SeparateListSpacing,
            computePreviewBlockSpacing(sameKindSeparated[0], sameKindSeparated[1])
        )

        val singleList = MarkdownDocument.parse("- A\n- B\n- C")
        assertEquals(1, singleList.size)
        assertEquals(3, singleList[0].listItems().size)
    }
}
