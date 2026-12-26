package app.kapsula.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString

/**
 * Visual state of the per-source sync indicator shown in the "Kapsula" title.
 */
internal enum class SyncIndicatorState {
    /** Source disabled or not configured: keep the regular text color. */
    DEFAULT,
    /** Source enabled and last sync succeeded. */
    OK,
    /** Sync likely failing, stale, or unsynced for too long: needs attention. */
    ATTENTION
}

internal const val SYNC_ATTENTION_FAILURE_STREAK = 2
internal const val SYNC_ATTENTION_ERROR_AGE_MS = 15L * 60L * 1000L
internal const val SYNC_ATTENTION_STALE_MS = 24L * 60L * 60L * 1000L

internal data class SyncIndicatorInput(
    val enabledAndConfigured: Boolean,
    val lastSuccessAt: Long,
    val lastErrorAt: Long,
    val consecutiveFailures: Int,
    val enabledAt: Long,
    val hasUnsyncedChanges: Boolean
)

/**
 * Pure resolver for a single sync source indicator.
 *
 * DEFAULT when the source is off / not configured.
 * ATTENTION when:
 *  - the last attempt failed (error newer than last success), or
 *  - 2+ consecutive failures, or
 *  - the last success is older than 24 hours, or
 *  - unsynced changes exist and no success for over 24 hours, or
 *  - the source was enabled over 24 hours ago and never synced successfully.
 * OK otherwise.
 */
internal fun resolveSyncIndicatorState(
    input: SyncIndicatorInput,
    nowMs: Long
): SyncIndicatorState {
    if (!input.enabledAndConfigured) return SyncIndicatorState.DEFAULT

    val lastAttemptFailed = input.lastErrorAt > 0L &&
        (input.lastSuccessAt == 0L || input.lastErrorAt >= input.lastSuccessAt)
    if (lastAttemptFailed) return SyncIndicatorState.ATTENTION
    if (input.consecutiveFailures >= SYNC_ATTENTION_FAILURE_STREAK) {
        return SyncIndicatorState.ATTENTION
    }

    if (input.lastSuccessAt <= 0L) {
        val neverSyncedTooLong = input.enabledAt > 0L &&
            nowMs - input.enabledAt > SYNC_ATTENTION_STALE_MS
        return if (neverSyncedTooLong) SyncIndicatorState.ATTENTION else SyncIndicatorState.OK
    }

    val age = nowMs - input.lastSuccessAt
    if (age > SYNC_ATTENTION_STALE_MS) {
        return SyncIndicatorState.ATTENTION
    }
    return SyncIndicatorState.OK
}

/** Light-theme dark green for a healthy source letter. */
internal val SyncOkColorLight = Color(0xFF1B5E20)

/** Dark-theme dark green for a healthy source letter. */
internal val SyncOkColorDark = Color(0xFF2E7D32)

/** Light-theme dark red for a source needing attention. */
internal val SyncAttentionColorLight = Color(0xFFB71C1C)

/** Dark-theme dark red for a source needing attention. */
internal val SyncAttentionColorDark = Color(0xFFD32F2F)

internal fun syncIndicatorColor(
    state: SyncIndicatorState,
    darkTheme: Boolean,
    defaultColor: Color
): Color = when (state) {
    SyncIndicatorState.DEFAULT -> defaultColor
    SyncIndicatorState.OK -> if (darkTheme) SyncOkColorDark else SyncOkColorLight
    SyncIndicatorState.ATTENTION -> if (darkTheme) SyncAttentionColorDark else SyncAttentionColorLight
}


/**
 * Builds the "Kapsula" title with the `K` letter colored for the cloud source
 * and the `s` letter colored for the self-hosted source. Letters stay in the
 * default color when their source is off / not configured.
 */
internal fun buildKapsulaTitle(
    title: String,
    cloudState: SyncIndicatorState,
    selfHostedState: SyncIndicatorState,
    darkTheme: Boolean,
    defaultColor: Color
): AnnotatedString {
    val cloudColor = syncIndicatorColor(cloudState, darkTheme, defaultColor)
    val selfColor = syncIndicatorColor(selfHostedState, darkTheme, defaultColor)
    return buildAnnotatedString {
        append(title)
        if (title.length > 0) {
            addStyle(SpanStyle(color = cloudColor), 0, 1)
        }
        if (title.length > 3) {
            addStyle(SpanStyle(color = selfColor), 3, 4)
        }
    }
}
