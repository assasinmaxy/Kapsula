package app.kapsula.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DebouncedAutosaverTest {

    @Test
    fun debouncesRapidInputIntoSingleWrite() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val writes = mutableListOf<String>()
        val saver = DebouncedAutosaver(
            debounceMs = 400L,
            scope = this,
            dispatcher = dispatcher,
            writer = { writes.add(it) }
        )
        saver.schedule("a")
        advanceTimeBy(100); runCurrent()
        saver.schedule("ab")
        advanceTimeBy(100); runCurrent()
        saver.schedule("abc")
        runCurrent()
        assertTrue(writes.isEmpty())
        advanceTimeBy(399); runCurrent()
        assertTrue(writes.isEmpty())
        advanceTimeBy(2); runCurrent()
        assertEquals(listOf("abc"), writes)
        assertFalse(saver.hasPending())
    }

    @Test
    fun newInputDoesNotInterruptAnInFlightWrite() {
        runBlocking {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            try {
                val writes = mutableListOf<String>()
                val firstStarted = CompletableDeferred<Unit>()
                val allowFirstToFinish = CompletableDeferred<Unit>()
                val saver = DebouncedAutosaver(
                    debounceMs = 200L,
                    scope = scope,
                    dispatcher = Dispatchers.Default,
                    writer = { value ->
                        writes.add(value)
                        if (value == "first") {
                            firstStarted.complete(Unit)
                            allowFirstToFinish.await()
                        }
                    }
                )
                saver.schedule("first")
                firstStarted.await()

                // Typing again while the first write is in flight: the second write
                // must wait for the first transaction instead of interrupting it.
                val writesBeforeSecondSchedule = writes.size
                saver.schedule("second")
                allowFirstToFinish.complete(Unit)
                delay(500)
                assertEquals(listOf("first", "second"), writes)
                assertEquals(1, writesBeforeSecondSchedule)
                // Every value was persisted exactly once, in order.
                assertEquals(2, writes.size)
            } finally {
                scope.cancel()
            }
        }
    }

    @Test
    fun flushWritesPendingSnapshotImmediately() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val writes = mutableListOf<String>()
        val saver = DebouncedAutosaver(
            debounceMs = 400L,
            scope = this,
            dispatcher = dispatcher,
            writer = { writes.add(it) }
        )
        saver.schedule("draft")
        runCurrent()
        assertTrue(writes.isEmpty())
        saver.flush()
        assertEquals(listOf("draft"), writes)
        assertFalse(saver.hasPending())
    }

    @Test
    fun flushWithoutPendingIsNoOp() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val writes = mutableListOf<String>()
        val saver = DebouncedAutosaver(
            debounceMs = 400L,
            scope = this,
            dispatcher = dispatcher,
            writer = { writes.add(it) }
        )
        saver.flush()
        assertTrue(writes.isEmpty())
    }
}
