package app.kapsula.security

/**
 * Bounded handoff between Kapsula and a system picker/viewer, plus a grace
 * period so brief app switches do not immediately demand biometrics. The vault
 * also locks immediately when the device screen turns off / locks.
 */
object SecureSession {
    const val DEFAULT_HANDOFF_MS = 120_000L
    /** Returning within this window (3 minutes) does not re-lock the vault. */
    const val IDLE_GRACE_MS = 180_000L

    @Volatile
    private var handoffUntilMs: Long = 0L

    @Volatile
    private var backgroundedAtMs: Long = 0L

    @Volatile
    var lockRequested: Boolean = false
        private set

    /**
     * Arms a handoff window for a system picker/viewer flow. Does not reset
     * [backgroundedAtMs]: the moment the app actually left the foreground must
     * survive, so returning later can still be measured against the grace
     * period and re-lock the vault.
     */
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

    /**
     * Called when the app goes to background. Always records the moment of
     * leaving — even while a handoff window is active — so minimizing the app
     * from a picker/share state is still measured against the grace period on
     * return.
     */
    fun onAppBackgrounded(nowMs: Long = System.currentTimeMillis()) {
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
     * Called when the app returns to the foreground. An active handoff window
     * keeps the vault open for the system picker/viewer flow (up to
     * [DEFAULT_HANDOFF_MS]). Once that window has expired the app is treated
     * like a normal background return: if the user was away longer than
     * [IDLE_GRACE_MS] the vault locks. Because [onAppBackgrounded] always
     * records the leave time, minimizing the app from a picker/share state can
     * no longer suppress the lock forever.
     */
    fun onAppForegrounded(nowMs: Long = System.currentTimeMillis()) {
        val leftAt = backgroundedAtMs
        backgroundedAtMs = 0L
        if (leftAt == 0L) return
        if (isHandoffActive(nowMs)) return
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
