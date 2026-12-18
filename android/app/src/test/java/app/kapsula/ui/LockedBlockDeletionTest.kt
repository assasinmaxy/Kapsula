package app.kapsula.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockedBlockDeletionTest {

    @Test
    fun unlockedBlockCanBeDeletedWhenNoteIsEditable() {
        val blocks = listOf(
            MdBlock(kind = BlockKind.PARAGRAPH, text = "First"),
            MdBlock(kind = BlockKind.PARAGRAPH, text = "Second")
        )

        assertTrue(canDeleteBlock(blocks, index = 0, readOnly = false, lockedBlockKeys = emptySet()))
        val after = deleteBlockIfUnlocked(blocks, index = 0, readOnly = false, lockedBlockKeys = emptySet())
        assertEquals(1, after.size)
        assertEquals("Second", after.single().text)
    }

    @Test
    fun blockInLockedBlockKeysCannotBeDeleted() {
        val lockedBlock = MdBlock(kind = BlockKind.PARAGRAPH, text = "Protected")
        val otherBlock = MdBlock(kind = BlockKind.PARAGRAPH, text = "Editable")
        val blocks = listOf(lockedBlock, otherBlock)
        val lockedKeys = setOf(MarkdownDocument.blockKey(lockedBlock))

        assertTrue(isBlockLocked(lockedBlock, readOnly = false, lockedBlockKeys = lockedKeys))
        assertFalse(canDeleteBlock(blocks, index = 0, readOnly = false, lockedBlockKeys = lockedKeys))
        assertTrue(canDeleteBlock(blocks, index = 1, readOnly = false, lockedBlockKeys = lockedKeys))

        val afterAttempt = deleteBlockIfUnlocked(blocks, index = 0, readOnly = false, lockedBlockKeys = lockedKeys)
        assertEquals(2, afterAttempt.size)
        assertEquals("Protected", afterAttempt[0].text)
        assertEquals("Editable", afterAttempt[1].text)
    }

    @Test
    fun anyBlockInReadOnlyNoteCannotBeDeleted() {
        val blocks = listOf(
            MdBlock(kind = BlockKind.PARAGRAPH, text = "Alpha"),
            MdBlock(kind = BlockKind.QUOTE, text = "Beta")
        )

        assertFalse(canDeleteBlock(blocks, index = 0, readOnly = true, lockedBlockKeys = emptySet()))
        assertFalse(canDeleteBlock(blocks, index = 1, readOnly = true, lockedBlockKeys = emptySet()))

        val afterAttempt = deleteBlockIfUnlocked(blocks, index = 0, readOnly = true, lockedBlockKeys = emptySet())
        assertEquals(2, afterAttempt.size)
    }

    @Test
    fun outOfBoundsIndexCannotBeDeleted() {
        val blocks = listOf(MdBlock(kind = BlockKind.PARAGRAPH, text = "Only"))

        assertFalse(canDeleteBlock(blocks, index = -1, readOnly = false, lockedBlockKeys = emptySet()))
        assertFalse(canDeleteBlock(blocks, index = 1, readOnly = false, lockedBlockKeys = emptySet()))
        assertEquals(blocks, deleteBlockIfUnlocked(blocks, index = 5, readOnly = false, lockedBlockKeys = emptySet()))
    }
}
