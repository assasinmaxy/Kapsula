package app.kapsula.security

/**
 * Bounded handoff between Kapsula and a system picker/viewer, plus a grace
 * period so brief app switches do not immediately demand biometrics. The vault
 * also locks immediately when the device screen turns off / locks.
 */
object SecureSession {
    const val DEFAULT_HANDOFF_MS = 120_000L
    /** Returning within this window (5 minutes) does not re-lock the vault. */
    const val IDLE_GRACE_MS = 5 * 60_000L

    @Volatile
    private var handoffUntilMs: Long = 0L

    @Volatile
    private var backgroundedAtMs: Long = 0L

    @Volatile
    var lockRequested: Boolean = false
        private set

    fun beginHandoff(durationMs: Long = DEFAULT_HANDOFF_MS) {
        handoffUntilMs = System.currentTimeMillis() + durationMs.coerceIn(1_000L, 300_000L)
        backgroundedAtMs = 0L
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

    /** Called when the app goes to background; records the moment of leaving. */
    fun onAppBackgrounded(nowMs: Long = System.currentTimeMillis()) {
        if (isHandoffActive(nowMs)) return
        backgroundedAtMs = nowMs
    }

    /**
     * Called when the device screen turns off or the keyguard locks.
     * Immediately arms a lock request so returning requires fresh authentication.
     */
    fun onScreenLocked() {
        handoffUntilMs = 0L
        backgroundedAtMs = 0L
        lockRequested = true
    }

    /**
     * Called when the app returns to the foreground. Requests a lock only if the
     * user was away longer than [IDLE_GRACE_MS] and no system-picker handoff is active.
     */
    fun onAppForegrounded(nowMs: Long = System.currentTimeMillis()) {
        if (isHandoffActive(nowMs)) {
            backgroundedAtMs = 0L
            return
        }
        val leftAt = backgroundedAtMs
        backgroundedAtMs = 0L
        if (leftAt == 0L) return
        if (nowMs - leftAt >= IDLE_GRACE_MS) {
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
        backgroundedAtMs = 0L
        lockRequested = false
    }
}
