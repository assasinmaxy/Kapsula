package app.kapsula.sync

/**
 * Lightweight in-memory rate limiter used to avoid redundant sync pulls
 * when the user switches quickly between screens or resumes the app.
 */
class SyncThrottle(
    private val minIntervalMs: Long = DEFAULT_INTERVAL_MS,
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    @Volatile
    private var lastAttemptAtMs: Long = Long.MIN_VALUE

    @Synchronized
    fun shouldRun(): Boolean {
        val now = nowMs()
        val last = lastAttemptAtMs
        if (last != Long.MIN_VALUE && now - last < minIntervalMs) {
            return false
        }
        lastAttemptAtMs = now
        return true
    }

    @Synchronized
    fun reset() {
        lastAttemptAtMs = Long.MIN_VALUE
    }

    companion object {
        const val DEFAULT_INTERVAL_MS = 20_000L
    }
}
