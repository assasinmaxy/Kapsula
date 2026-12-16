package app.kapsula.security

/**
 * Bounded handoff between Kapsula and a system picker/viewer.
 *
 * While the user is inside a system dialog (file save picker, external image
 * viewer) the activity is stopped. Without a handoff the auto-lock would throw
 * the user back to the PIN screen the moment they pick a destination. The
 * handoff is deliberately short-lived so an abandoned flow still re-locks.
 */
object SecureSession {
    const val DEFAULT_HANDOFF_MS = 120_000L

    @Volatile
    private var handoffUntilMs: Long = 0L

    @Volatile
    var lockRequested: Boolean = false
        private set

    fun beginHandoff(durationMs: Long = DEFAULT_HANDOFF_MS) {
        handoffUntilMs = System.currentTimeMillis() + durationMs.coerceIn(1_000L, 300_000L)
        lockRequested = false
    }

    fun endHandoff() {
        handoffUntilMs = 0L
    }

    fun isHandoffActive(nowMs: Long = System.currentTimeMillis()): Boolean {
        val until = handoffUntilMs
        if (until == 0L) return false
        if (nowMs >= until) {
            handoffUntilMs = 0L
            return false
        }
        return true
    }

    /** Called when the app goes to background; requests re-lock unless a handoff is active. */
    fun onAppBackgrounded(nowMs: Long = System.currentTimeMillis()) {
        if (!isHandoffActive(nowMs)) {
            lockRequested = true
        }
    }

    fun consumeLockRequest(): Boolean {
        val requested = lockRequested
        lockRequested = false
        return requested
    }

    fun reset() {
        handoffUntilMs = 0L
        lockRequested = false
    }
}
