package app.kapsula.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Serialized, debounced note autosaver.
 *
 * Typing immediately updates in-memory state; persisting to the encrypted
 * database happens after [debounceMs] of quiet. New input cancels only the
 * pending delay and never interrupts an already running write transaction.
 * [flush] forces an immediate write (used on back navigation and onStop).
 */
class DebouncedAutosaver(
    private val debounceMs: Long = 400L,
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val writer: suspend (String) -> Unit
) {
    private val mutex = Mutex()
    @Volatile
    private var pendingValue: String? = null
    @Volatile
    private var pendingToken: Long = 0L
    private var debounceJob: Job? = null

    /** Marks [value] as the latest snapshot to persist. */
    fun schedule(value: String) {
        pendingValue = value
        pendingToken += 1
        val myToken = pendingToken
        debounceJob?.cancel()
        debounceJob = scope.launch(dispatcher) {
            delay(debounceMs)
            // Only write if no newer value arrived while we were waiting.
            if (myToken == pendingToken) {
                persistPending(myToken)
            }
        }
    }

    private suspend fun persistPending(expectedToken: Long?) {
        mutex.withLock {
            val value = pendingValue ?: return
            if (expectedToken != null && expectedToken != pendingToken) return
            pendingValue = null
            writer(value)
        }
    }

    /** Writes the latest snapshot immediately; waits for any in-flight write first. */
    suspend fun flush() {
        debounceJob?.cancel()
        debounceJob = null
        if (pendingValue == null) {
            // Still wait for a write that may be in flight.
            mutex.withLock { }
            return
        }
        persistPending(null)
    }

    /** True when there is an unsaved snapshot waiting. */
    fun hasPending(): Boolean = pendingValue != null
}
