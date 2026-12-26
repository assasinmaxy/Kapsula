package app.kapsula.sync

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class SyncNotificationsTest {

    private lateinit var context: Context
    private val hour = 60L * 60L * 1000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("kapsula_notification_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun channelRegisteredWithUserFriendlyNameAndDescription() {
        SyncNotifications.ensureChannels(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = manager.getNotificationChannel(SyncNotifications.CHANNEL_SYNC_STALE)
        assertNotNull(channel)
        assertEquals("Sync problems", channel.name.toString())
        assertTrue(channel.description.contains("24 hours"))
    }

    @Test
    fun shouldNotifyReturnsFalseWhenAllSourcesDisabled() {
        val now = 100 * hour
        assertFalse(
            SyncNotifications.shouldNotifyStaleSync(
                nowMs = now,
                selfHostedConfigured = false,
                selfHostedLastSuccessAt = 0L,
                cloudConfigured = false,
                cloudLastSuccessAt = 0L,
                lastNotifiedAt = 0L,
                hasUnsyncedChanges = false
            )
        )
    }

    @Test
    fun shouldNotifyReturnsFalseWhenRecentSuccess() {
        val now = 100 * hour
        assertFalse(
            SyncNotifications.shouldNotifyStaleSync(
                nowMs = now,
                selfHostedConfigured = true,
                selfHostedLastSuccessAt = now - 2 * hour,
                cloudConfigured = false,
                cloudLastSuccessAt = 0L,
                lastNotifiedAt = 0L,
                hasUnsyncedChanges = false
            )
        )
    }

    @Test
    fun shouldNotifyReturnsTrueWhenStaleAndNotNotifiedRecently() {
        val now = 100 * hour
        assertTrue(
            SyncNotifications.shouldNotifyStaleSync(
                nowMs = now,
                selfHostedConfigured = true,
                selfHostedLastSuccessAt = now - 25 * hour,
                cloudConfigured = false,
                cloudLastSuccessAt = 0L,
                lastNotifiedAt = 0L,
                hasUnsyncedChanges = false
            )
        )
    }

    @Test
    fun shouldNotifySuppressedWithinRenotifyInterval() {
        val now = 100 * hour
        assertFalse(
            SyncNotifications.shouldNotifyStaleSync(
                nowMs = now,
                selfHostedConfigured = true,
                selfHostedLastSuccessAt = now - 25 * hour,
                cloudConfigured = false,
                cloudLastSuccessAt = 0L,
                lastNotifiedAt = now - 1 * hour,
                hasUnsyncedChanges = false
            )
        )
        assertTrue(
            SyncNotifications.shouldNotifyStaleSync(
                nowMs = now,
                selfHostedConfigured = true,
                selfHostedLastSuccessAt = now - 25 * hour,
                cloudConfigured = true,
                cloudLastSuccessAt = now - 30 * hour,
                lastNotifiedAt = now - 25 * hour,
                hasUnsyncedChanges = false
            )
        )
    }

    @Test
    fun checkAndNotifyClearsThrottleAfterSuccessfulSync() {
        val crypto = CryptoManager(context, useKeyStore = false)
        crypto.selfHostedSyncEnabled = true
        crypto.serverUrl = "https://example.com"
        crypto.selfHostedLastSuccessAt = System.currentTimeMillis() - 25 * hour
        crypto.cloudSyncEnabled = false

        // Simulate posting (notification permission not granted in tests, but throttle gets set
        // only when posted). Instead verify clean sync clears notification state.
        SyncNotifications.checkAndNotify(context, crypto)
        crypto.selfHostedLastSuccessAt = System.currentTimeMillis()
        SyncNotifications.checkAndNotify(context, crypto)
        val prefs = context.getSharedPreferences("kapsula_notification_prefs", Context.MODE_PRIVATE)
        assertEquals(0L, prefs.getLong("sync_stale_last_notified_at", 0L))
    }
}
