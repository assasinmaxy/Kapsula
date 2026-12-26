package app.kapsula.security

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import app.kapsula.ui.MAX_IMAGE_ZOOM
import app.kapsula.ui.MIN_IMAGE_ZOOM
import app.kapsula.ui.clampPan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecureSessionTest {

    @Test
    fun handoffPreventsLockWhileSystemDialogIsOpen() {
        SecureSession.reset()
        SecureSession.beginHandoff(120_000L)
        val now = System.currentTimeMillis()
        assertTrue(SecureSession.isHandoffActive(now))
        SecureSession.onAppBackgrounded(now)
        assertFalse(SecureSession.consumeLockRequest())
        SecureSession.endHandoff()
        assertFalse(SecureSession.isHandoffActive(now))
    }

    @Test
    fun backgroundingWithoutHandoffRequestsLockAfterGracePeriod() {
        SecureSession.reset()
        val now = System.currentTimeMillis()
        SecureSession.onAppBackgrounded(now)
        // Brief app switch within the grace period keeps the vault unlocked.
        SecureSession.onAppForegrounded(now + 10_000L)
        assertFalse(SecureSession.consumeLockRequest())

        // Staying away longer than the grace period locks the vault.
        SecureSession.onAppBackgrounded(now)
        SecureSession.onAppForegrounded(now + SecureSession.IDLE_GRACE_MS + 1L)
        assertTrue(SecureSession.consumeLockRequest())
        // Signal is consumed once.
        assertFalse(SecureSession.consumeLockRequest())
    }

    @Test
    fun quickAppSwitchWithinGracePeriodDoesNotRequestBiometrics() {
        SecureSession.reset()
        val now = System.currentTimeMillis()
        assertEquals(15_000L, SecureSession.IDLE_GRACE_MS)
        SecureSession.onAppBackgrounded(now)
        SecureSession.onAppForegrounded(now + 5_000L)
        assertFalse(SecureSession.consumeLockRequest())
        // Leaving again later for longer than the grace period still re-locks.
        SecureSession.onAppBackgrounded(now + 100_000L)
        SecureSession.onAppForegrounded(now + 100_000L + SecureSession.IDLE_GRACE_MS + 1L)
        assertTrue(SecureSession.consumeLockRequest())
    }

    @Test
    fun activeHandoffStillProtectsSystemPickerFlow() {
        SecureSession.reset()
        val now = System.currentTimeMillis()
        SecureSession.beginHandoff(120_000L)
        SecureSession.onAppBackgrounded(now)
        // Browsing the system picker longer than the grace period must not lock
        // while the handoff window is still open.
        SecureSession.onAppForegrounded(now + SecureSession.IDLE_GRACE_MS + 1L)
        assertFalse(SecureSession.consumeLockRequest())
    }

    @Test
    fun backgroundingDuringHandoffRecordsLeaveTimeAndLocksAfterHandoffExpires() {
        SecureSession.reset()
        val now = System.currentTimeMillis()
        SecureSession.beginHandoff(120_000L)
        SecureSession.onAppBackgrounded(now)
        // Minimizing from the picker and returning after the handoff window
        // expired must still lock (the leave time was recorded, not lost).
        SecureSession.onAppForegrounded(now + 300_000L)
        assertTrue(SecureSession.consumeLockRequest())
    }

    @Test
    fun beginHandoffDoesNotEraseBackgroundedAt() {
        SecureSession.reset()
        val now = System.currentTimeMillis()
        SecureSession.onAppBackgrounded(now)
        SecureSession.beginHandoff(120_000L)
        SecureSession.onAppForegrounded(now + 300_000L)
        assertTrue(SecureSession.consumeLockRequest())
    }

    @Test
    fun minimizedAppWithoutHandoffLocksAfterFifteenSeconds() {
        SecureSession.reset()
        val now = System.currentTimeMillis()
        SecureSession.onAppBackgrounded(now)
        SecureSession.onAppForegrounded(now + 14_999L)
        assertFalse(SecureSession.consumeLockRequest())
        SecureSession.onAppBackgrounded(now)
        SecureSession.onAppForegrounded(now + 15_000L)
        assertTrue(SecureSession.consumeLockRequest())
    }

    @Test
    fun screenLockImmediatelyRequiresBiometrics() {
        SecureSession.reset()
        val now = System.currentTimeMillis()
        SecureSession.beginHandoff(120_000L)
        SecureSession.onAppBackgrounded(now)
        SecureSession.onScreenLocked()
        SecureSession.onAppForegrounded(now + 1_000L)
        assertTrue(SecureSession.consumeLockRequest())
    }

    @Test
    fun expiredHandoffDoesNotKeepVaultUnlocked() {
        SecureSession.reset()
        SecureSession.beginHandoff(1_000L)
        val now = System.currentTimeMillis()
        assertTrue(SecureSession.isHandoffActive(now + 10))
        assertFalse(SecureSession.isHandoffActive(now + 2_000L))
        SecureSession.onAppBackgrounded(now + 2_000L)
        SecureSession.onAppForegrounded(now + 2_000L + SecureSession.IDLE_GRACE_MS + 1L)
        assertTrue(SecureSession.consumeLockRequest())
    }

    @Test
    fun handoffDurationIsBounded() {
        SecureSession.reset()
        SecureSession.beginHandoff(Long.MAX_VALUE)
        val now = System.currentTimeMillis()
        assertTrue(SecureSession.isHandoffActive(now))
        assertFalse(SecureSession.isHandoffActive(now + 300_001L))
        SecureSession.reset()
    }
}

class SharedMediaTokensTest {

    @Test
    fun tokenResolvesOnceAndExpires() {
        SharedMediaTokens.revokeAll()
        val token = SharedMediaTokens.issue("att-1", "image/jpeg", "photo.jpg")
        val entry = SharedMediaTokens.resolve(token)
        assertNotNull(entry)
        assertEquals("att-1", entry!!.attachmentId)
        assertEquals("image/jpeg", entry.mimeType)
        assertEquals("photo.jpg", entry.fileName)

        SharedMediaTokens.revoke(token)
        assertNull(SharedMediaTokens.resolve(token))
    }

    @Test
    fun purgeExpiredDropsOnlyExpiredTokens() {
        SharedMediaTokens.revokeAll()
        val tokenA = SharedMediaTokens.issue("a", "image/png", "a.png")
        val tokenB = SharedMediaTokens.issue("b", "image/png", "b.png")
        val removed = SharedMediaTokens.purgeExpired(System.currentTimeMillis() + SharedMediaTokens.TTL_MS + 1_000L)
        assertEquals(2, removed)
        assertNull(SharedMediaTokens.resolve(tokenA))
        assertNull(SharedMediaTokens.resolve(tokenB))
    }
}

class ImageZoomTest {

    @Test
    fun zoomRangeIsOneToSix() {
        assertEquals(1f, MIN_IMAGE_ZOOM)
        assertEquals(6f, MAX_IMAGE_ZOOM)
    }

    @Test
    fun panIsDisabledAtOneXAndClampedWhenZoomed() {
        val viewport = IntSize(1080, 1920)
        assertEquals(Offset.Zero, clampPan(Offset(500f, 500f), 1f, viewport))

        val at2x = clampPan(Offset(5000f, -5000f), 2f, viewport)
        assertEquals(540f, at2x.x, 0.01f)
        assertEquals(-960f, at2x.y, 0.01f)

        val center = clampPan(Offset(100f, -50f), 2f, viewport)
        assertEquals(Offset(100f, -50f), center)
    }
}
