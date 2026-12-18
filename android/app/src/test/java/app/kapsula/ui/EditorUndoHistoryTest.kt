package app.kapsula.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorUndoHistoryTest {

    private fun doc(title: String = "Note", vararg lines: String): EditorSnapshot =
        EditorSnapshot(
            title = title,
            blocks = lines.map { MdBlock(kind = BlockKind.PARAGRAPH, text = it) }
        )

    @Test
    fun emptyHistoryCannotUndoAndReturnsNull() {
        val history = EditorUndoHistory()
        assertFalse(history.canUndo)
        assertEquals(0, history.size)
        assertNull(history.undo())

        history.reset(doc("Title", "Initial"))
        assertFalse(history.canUndo)
        assertEquals(0, history.size)
        assertNull(history.undo())
    }

    @Test
    fun ignoresNoOpSnapshotsWithDifferentEphemeralBlockUids() {
        val history = EditorUndoHistory()
        history.reset(
            EditorSnapshot(
                title = "Title",
                blocks = listOf(
                    MdBlock(kind = BlockKind.PARAGRAPH, text = "Hello"),
                    MdBlock(kind = BlockKind.BULLET, items = listOf(MdListItem(text = "Item")))
                )
            )
        )

        // Fresh MdBlock and MdListItem generate new random UUIDs, but content is identical.
        history.record(
            EditorSnapshot(
                title = "Title",
                blocks = listOf(
                    MdBlock(kind = BlockKind.PARAGRAPH, text = "Hello"),
                    MdBlock(kind = BlockKind.BULLET, items = listOf(MdListItem(text = "Item")))
                )
            ),
            groupKey = null,
            nowMs = 100L
        )

        assertFalse(history.canUndo)
        assertEquals(0, history.size)
    }

    @Test
    fun discreteEditsUndoInLifoOrderBackToBaseline() {
        val history = EditorUndoHistory()
        val s0 = doc("Title", "Start")
        val s1 = doc("Title", "Start", "Second")
        val s2 = doc("Renamed", "Start", "Second")

        history.reset(s0)
        history.record(s1, groupKey = null, nowMs = 100L)
        history.record(s2, groupKey = null, nowMs = 200L)

        assertTrue(history.canUndo)
        assertEquals(2, history.size)

        val undo1 = history.undo()
        assertTrue(undo1!!.hasSameContent(s1))
        assertTrue(history.canUndo)

        val undo2 = history.undo()
        assertTrue(undo2!!.hasSameContent(s0))
        assertFalse(history.canUndo)
        assertNull(history.undo())
    }

    @Test
    fun capsHistoryAtTenActionsAndDropsOldest() {
        val history = EditorUndoHistory()
        assertEquals(10, EditorUndoHistory.DEFAULT_MAX_ENTRIES)

        val states = (0..12).map { i -> doc("Title", "Step $i") }
        history.reset(states[0])
        for (i in 1..12) {
            history.record(states[i], groupKey = null, nowMs = i * 100L)
        }

        // Only the last 10 transitions (12->11, ..., 3->2) remain.
        assertEquals(10, history.size)

        for (expectedIdx in 11 downTo 2) {
            val restored = history.undo()!!
            assertEquals("Step $expectedIdx", restored.blocks.single().text)
        }

        assertFalse(history.canUndo)
        assertEquals(0, history.size)
        assertNull(history.undo())
    }

    @Test
    fun coalescesRapidTypingInSameFieldAndSplitsOnTimeoutOrFieldChange() {
        val history = EditorUndoHistory(maxEntries = 10, coalesceWindowMs = 1000L)
        history.reset(doc("Title", ""))

        // Rapid typing in block 0 within 1000ms coalesces into 1 undo step.
        history.record(doc("Title", "H"), groupKey = "block_0", nowMs = 1000L)
        history.record(doc("Title", "He"), groupKey = "block_0", nowMs = 1100L)
        history.record(doc("Title", "Hello"), groupKey = "block_0", nowMs = 1400L)
        assertEquals(1, history.size)

        // Pause longer than coalesceWindowMs starts a second undo step.
        history.record(doc("Title", "Hello world"), groupKey = "block_0", nowMs = 2600L)
        assertEquals(2, history.size)

        // Editing a different group (e.g. title or another block) starts a third step.
        history.record(doc("New Title", "Hello world"), groupKey = "title", nowMs = 2700L)
        assertEquals(3, history.size)

        assertEquals("Hello world", history.undo()!!.blocks.single().text)
        assertEquals("Hello", history.undo()!!.blocks.single().text)
        assertEquals("", history.undo()!!.blocks.single().text)
        assertFalse(history.canUndo)
    }

    @Test
    fun undoBreaksActiveCoalescingGroupForSubsequentEdits() {
        val history = EditorUndoHistory(maxEntries = 10, coalesceWindowMs = 1000L)
        history.reset(doc("Title", "A"))

        history.record(doc("Title", "AB"), groupKey = "block_0", nowMs = 1000L)
        val undone = history.undo()!!
        assertEquals("A", undone.blocks.single().text)

        // Even within 1000ms with the same groupKey, post-undo edit pushes a new step.
        history.record(doc("Title", "AC"), groupKey = "block_0", nowMs = 1100L)
        assertEquals(1, history.size)
        assertEquals("A", history.undo()!!.blocks.single().text)
    }

    @Test
    fun resetClearsAllHistoryWhenLeavingNote() {
        val history = EditorUndoHistory()
        history.reset(doc("Title", "Initial"))
        history.record(doc("Title", "Edited 1"), groupKey = null, nowMs = 100L)
        history.record(doc("Title", "Edited 2"), groupKey = null, nowMs = 200L)
        assertTrue(history.canUndo)

        history.reset()
        assertFalse(history.canUndo)
        assertEquals(0, history.size)
        assertNull(history.undo())
    }
}
