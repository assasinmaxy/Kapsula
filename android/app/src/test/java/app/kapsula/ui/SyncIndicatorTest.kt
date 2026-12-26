package app.kapsula.ui

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class SyncIndicatorTest {

    private val hour = 60L * 60L * 1000L
    private val minute = 60L * 1000L

    @Test
    fun disabledOrUnconfiguredSourceStaysDefault() {
        val state = resolveSyncIndicatorState(
            SyncIndicatorInput(
                enabledAndConfigured = false,
                lastSuccessAt = 0L,
                lastErrorAt = 0L,
                consecutiveFailures = 0,
                enabledAt = 0L,
                hasUnsyncedChanges = false
            ),
            nowMs = 10_000L
        )
        assertEquals(SyncIndicatorState.DEFAULT, state)
    }

    @Test
    fun recentSuccessIsOk() {
        val now = 100 * hour
        val state = resolveSyncIndicatorState(
            SyncIndicatorInput(
                enabledAndConfigured = true,
                lastSuccessAt = now - 5 * minute,
                lastErrorAt = now - 2 * hour,
                consecutiveFailures = 0,
                enabledAt = now - 10 * hour,
                hasUnsyncedChanges = false
            ),
            nowMs = now
        )
        assertEquals(SyncIndicatorState.OK, state)
    }

    @Test
    fun failureAfterSuccessIsAttention() {
        val now = 100 * hour
        val state = resolveSyncIndicatorState(
            SyncIndicatorInput(
                enabledAndConfigured = true,
                lastSuccessAt = now - 2 * hour,
                lastErrorAt = now - 1 * minute,
                consecutiveFailures = 1,
                enabledAt = now - 10 * hour,
                hasUnsyncedChanges = false
            ),
            nowMs = now
        )
        assertEquals(SyncIndicatorState.ATTENTION, state)
    }

    @Test
    fun twoConsecutiveFailuresAreAttention() {
        val now = 100 * hour
        val state = resolveSyncIndicatorState(
            SyncIndicatorInput(
                enabledAndConfigured = true,
                lastSuccessAt = now - 2 * minute,
                lastErrorAt = now - 2 * minute,
                consecutiveFailures = 2,
                enabledAt = now - 10 * hour,
                hasUnsyncedChanges = false
            ),
            nowMs = now
        )
        assertEquals(SyncIndicatorState.ATTENTION, state)
    }

    @Test
    fun staleSuccessOver24HoursIsAttention() {
        val now = 100 * hour
        val state = resolveSyncIndicatorState(
            SyncIndicatorInput(
                enabledAndConfigured = true,
                lastSuccessAt = now - 25 * hour,
                lastErrorAt = 0L,
                consecutiveFailures = 0,
                enabledAt = now - 30 * hour,
                hasUnsyncedChanges = false
            ),
            nowMs = now
        )
        assertEquals(SyncIndicatorState.ATTENTION, state)
    }

    @Test
    fun unsyncedChangesWithStaleSuccessIsAttention() {
        val now = 100 * hour
        val state = resolveSyncIndicatorState(
            SyncIndicatorInput(
                enabledAndConfigured = true,
                lastSuccessAt = now - 25 * hour,
                lastErrorAt = 0L,
                consecutiveFailures = 0,
                enabledAt = now - 30 * hour,
                hasUnsyncedChanges = true
            ),
            nowMs = now
        )
        assertEquals(SyncIndicatorState.ATTENTION, state)
    }

    @Test
    fun neverSyncedLongAfterEnableIsAttention() {
        val now = 100 * hour
        val state = resolveSyncIndicatorState(
            SyncIndicatorInput(
                enabledAndConfigured = true,
                lastSuccessAt = 0L,
                lastErrorAt = 0L,
                consecutiveFailures = 0,
                enabledAt = now - 25 * hour,
                hasUnsyncedChanges = false
            ),
            nowMs = now
        )
        assertEquals(SyncIndicatorState.ATTENTION, state)
    }

    @Test
    fun neverSyncedJustEnabledIsOk() {
        val now = 100 * hour
        val state = resolveSyncIndicatorState(
            SyncIndicatorInput(
                enabledAndConfigured = true,
                lastSuccessAt = 0L,
                lastErrorAt = 0L,
                consecutiveFailures = 0,
                enabledAt = now - 1 * hour,
                hasUnsyncedChanges = false
            ),
            nowMs = now
        )
        assertEquals(SyncIndicatorState.OK, state)
    }

    @Test
    fun buildKapsulaTitleColorsKAndSLetters() {
        val default = Color.Gray
        val title = buildKapsulaTitle(
            title = "Kapsula",
            cloudState = SyncIndicatorState.OK,
            selfHostedState = SyncIndicatorState.ATTENTION,
            darkTheme = false,
            defaultColor = default
        )
        assertEquals("Kapsula", title.text)
        assertEquals(SyncOkColorLight, title.spanStyles.first { it.start == 0 && it.end == 1 }.item.color)
        assertEquals(SyncAttentionColorLight, title.spanStyles.first { it.start == 3 && it.end == 4 }.item.color)
    }

    @Test
    fun buildKapsulaTitleKeepsDefaultColorWhenSourcesOff() {
        val default = Color.Gray
        val title = buildKapsulaTitle(
            title = "Kapsula",
            cloudState = SyncIndicatorState.DEFAULT,
            selfHostedState = SyncIndicatorState.DEFAULT,
            darkTheme = true,
            defaultColor = default
        )
        assertEquals(default, title.spanStyles.first { it.start == 0 && it.end == 1 }.item.color)
        assertEquals(default, title.spanStyles.first { it.start == 3 && it.end == 4 }.item.color)
    }

    @Test
    fun syncIndicatorColorUsesDarkThemeVariants() {
        assertEquals(SyncOkColorDark, syncIndicatorColor(SyncIndicatorState.OK, true, Color.Gray))
        assertEquals(SyncAttentionColorDark, syncIndicatorColor(SyncIndicatorState.ATTENTION, true, Color.Gray))
        assertEquals(SyncOkColorLight, syncIndicatorColor(SyncIndicatorState.OK, false, Color.Gray))
        assertEquals(SyncAttentionColorLight, syncIndicatorColor(SyncIndicatorState.ATTENTION, false, Color.Gray))
    }
}
