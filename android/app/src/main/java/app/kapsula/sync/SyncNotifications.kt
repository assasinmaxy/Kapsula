package app.kapsula.sync

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.kapsula.MainActivity
import app.kapsula.R
import app.kapsula.crypto.CryptoManager

/**
 * Notification channels for Kapsula. Each user-facing category gets its own
 * stable channel id so users can disable a category independently in system
 * settings, and future categories can be added without touching existing ones.
 */
object SyncNotifications {
    const val CHANNEL_SYNC_STALE = "sync_stale_alerts"
    private const val NOTIFICATION_ID_SYNC_STALE = 4201
    private const val PREFS = "kapsula_notification_prefs"
    private const val KEY_LAST_NOTIFIED_AT = "sync_stale_last_notified_at"
    private const val STALE_SYNC_THRESHOLD_MS = 24L * 60L * 60L * 1000L
    private const val RENOTIFY_INTERVAL_MS = 24L * 60L * 60L * 1000L

    /** Registers all notification channels. Safe to call repeatedly. */
    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val existing = manager.getNotificationChannel(CHANNEL_SYNC_STALE)
        if (existing == null) {
            val channel = NotificationChannel(
                CHANNEL_SYNC_STALE,
                context.getString(R.string.notification_channel_sync_stale_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.notification_channel_sync_stale_desc)
            }
            manager.createNotificationChannel(channel)
        }
    }

    /**
     * Pure decision helper for the stale-sync reminder.
     * Returns true when at least one enabled + configured source has not synced
     * successfully for more than 24 hours and no reminder was sent recently.
     */
    internal fun shouldNotifyStaleSync(
        nowMs: Long,
        selfHostedConfigured: Boolean,
        selfHostedLastSuccessAt: Long,
        cloudConfigured: Boolean,
        cloudLastSuccessAt: Long,
        lastNotifiedAt: Long,
        hasUnsyncedChanges: Boolean
    ): Boolean {
        val selfStale = selfHostedConfigured &&
            isStale(nowMs, selfHostedLastSuccessAt)
        val cloudStale = cloudConfigured &&
            isStale(nowMs, cloudLastSuccessAt)
        if (!selfStale && !cloudStale && !(hasUnsyncedChanges && (selfHostedConfigured || cloudConfigured))) {
            return false
        }
        val notifyTooSoon = lastNotifiedAt > 0L && nowMs - lastNotifiedAt < RENOTIFY_INTERVAL_MS
        if (notifyTooSoon) return false
        val anyConfigured = selfHostedConfigured || cloudConfigured
        if (!anyConfigured) return false
        return selfStale || cloudStale
    }

    private fun isStale(nowMs: Long, lastSuccessAt: Long): Boolean {
        if (lastSuccessAt <= 0L) return true
        return nowMs - lastSuccessAt > STALE_SYNC_THRESHOLD_MS
    }

    /** Checks stale sync sources and posts or clears the reminder notification. */
    fun checkAndNotify(context: Context, crypto: CryptoManager, nowMs: Long = System.currentTimeMillis()) {
        ensureChannels(context)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val lastNotifiedAt = prefs.getLong(KEY_LAST_NOTIFIED_AT, 0L)
        val selfConfigured = crypto.isSelfHostedSyncConfigured()
        val cloudConfigured = crypto.isCloudSyncConfigured()

        val selfStale = selfConfigured && isStale(nowMs, crypto.selfHostedLastSuccessAt)
        val cloudStale = cloudConfigured && isStale(nowMs, crypto.cloudLastSuccessAt)
        val anyConfigured = selfConfigured || cloudConfigured

        if (!anyConfigured || (!selfStale && !cloudStale)) {
            clearNotification(context)
            // Reset throttle so a future failure can notify immediately.
            prefs.edit().remove(KEY_LAST_NOTIFIED_AT).apply()
            return
        }

        if (!shouldNotifyStaleSync(
                nowMs = nowMs,
                selfHostedConfigured = selfConfigured,
                selfHostedLastSuccessAt = crypto.selfHostedLastSuccessAt,
                cloudConfigured = cloudConfigured,
                cloudLastSuccessAt = crypto.cloudLastSuccessAt,
                lastNotifiedAt = lastNotifiedAt,
                hasUnsyncedChanges = false
            )
        ) {
            return
        }

        if (!canPostNotifications(context)) return

        val sources = buildList {
            if (selfStale) add("self")
            if (cloudStale) add("cloud")
        }.joinToString("+")
        val body = when {
            selfStale && cloudStale -> context.getString(R.string.notification_sync_stale_both)
            selfStale -> context.getString(R.string.notification_sync_stale_self)
            else -> context.getString(R.string.notification_sync_stale_cloud)
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_SYNC_STALE)
            .setSmallIcon(R.drawable.ic_sync_alert)
            .setContentTitle(context.getString(R.string.notification_sync_stale_title))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_SYNC_STALE, notification)
        }
        prefs.edit().putLong(KEY_LAST_NOTIFIED_AT, nowMs).apply()
    }

    fun clearNotification(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID_SYNC_STALE)
        }
    }

    internal fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (manager != null && !manager.areNotificationsEnabled()) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
}
