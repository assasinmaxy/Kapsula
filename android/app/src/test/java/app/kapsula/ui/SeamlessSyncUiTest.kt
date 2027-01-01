package app.kapsula.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.SyncStatus
import app.kapsula.data.repo.VaultRepository
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class SeamlessSyncUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun syncStatusSummaryShowsSyncing() {
        composeRule.setContent {
            MaterialTheme {
                SyncStatusSummary(
                    syncStatus = SyncStatus.Syncing,
                    unsyncedCount = 0
                )
            }
        }
        composeRule.onNodeWithText("Syncing…").assertIsDisplayed()
    }

    @Test
    fun syncStatusSummaryShowsErrorAndUnsyncedCount() {
        composeRule.setContent {
            MaterialTheme {
                SyncStatusSummary(
                    syncStatus = SyncStatus.Error("timeout"),
                    unsyncedCount = 3
                )
            }
        }
        composeRule.onNodeWithText("Sync failed, retrying later").assertIsDisplayed()
        composeRule.onNodeWithText("Unsynced changes: 3").assertIsDisplayed()
    }

    @Test
    fun syncStatusSummaryHidesEverythingWhenIdleAndClean() {
        composeRule.setContent {
            MaterialTheme {
                SyncStatusSummary(
                    syncStatus = SyncStatus.Idle,
                    unsyncedCount = 0
                )
            }
        }
        composeRule.onNodeWithText("Syncing…").assertDoesNotExist()
        composeRule.onNodeWithText("Sync failed — will retry").assertDoesNotExist()
        composeRule.onNodeWithText("Unsynced changes: 0").assertDoesNotExist()
    }

    @Test
    fun batteryOptimizationCardShownWhenSyncConfiguredAndNotIgnoring() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val crypto = CryptoManager(context)
        crypto.selfHostedSyncEnabled = true
        crypto.cloudSyncEnabled = false
        crypto.syncEnabled = true
        crypto.serverUrl = "https://example.com"
        val db = Room.inMemoryDatabaseBuilder(context, KapsulaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = VaultRepository(context, crypto, db)
        var openedSettings = false

        try {
            composeRule.setContent {
                MaterialTheme {
                    val scope = rememberCoroutineScope()
                    SyncSettingsSection(
                        crypto = crypto,
                        repo = repo,
                        scope = scope,
                        selfHostedSyncEnabled = true,
                        onSelfHostedSyncEnabledChange = {},
                        cloudSyncEnabled = false,
                        onCloudSyncEnabledChange = {},
                        syncEnabled = true,
                        onSyncEnabledChange = {},
                        serverHost = "example.com",
                        onServerHostChange = {},
                        serverPort = "",
                        onServerPortChange = {},
                        serverToken = "",
                        onServerTokenChange = {},
                        connectionStatus = null,
                        onConnectionStatusChange = {},
                        busy = false,
                        onBusyChange = {},
                        onLaunchSaveEncryptedDb = {},
                        onLaunchImportEncryptedDb = {},
                        isIgnoringBatteryOptimizationsOverride = false,
                        onOpenBatteryOptimizationSettings = { openedSettings = true }
                    )
                }
            }

            composeRule.onNodeWithText("Background sync reliability")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithText("Battery optimization settings")
                .performScrollTo()
                .performClick()
            assertTrue(openedSettings)
        } finally {
            // Do not close the in-memory DB: Compose collectAsState Room flows are
            // disposed asynchronously after the test and would hit a closed pool.
        }
    }

    @Test
    fun batteryOptimizationCardHiddenWhenAlreadyIgnoring() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val crypto = CryptoManager(context)
        crypto.selfHostedSyncEnabled = true
        crypto.cloudSyncEnabled = false
        crypto.syncEnabled = true
        crypto.serverUrl = "https://example.com"
        val db = Room.inMemoryDatabaseBuilder(context, KapsulaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = VaultRepository(context, crypto, db)

        try {
            composeRule.setContent {
                MaterialTheme {
                    val scope = rememberCoroutineScope()
                    SyncSettingsSection(
                        crypto = crypto,
                        repo = repo,
                        scope = scope,
                        selfHostedSyncEnabled = true,
                        onSelfHostedSyncEnabledChange = {},
                        cloudSyncEnabled = false,
                        onCloudSyncEnabledChange = {},
                        syncEnabled = true,
                        onSyncEnabledChange = {},
                        serverHost = "example.com",
                        onServerHostChange = {},
                        serverPort = "",
                        onServerPortChange = {},
                        serverToken = "",
                        onServerTokenChange = {},
                        connectionStatus = null,
                        onConnectionStatusChange = {},
                        busy = false,
                        onBusyChange = {},
                        onLaunchSaveEncryptedDb = {},
                        onLaunchImportEncryptedDb = {},
                        isIgnoringBatteryOptimizationsOverride = true
                    )
                }
            }

            composeRule.onNodeWithText("Background sync reliability").assertDoesNotExist()
        } finally {
            // Do not close the in-memory DB: Compose collectAsState Room flows are
            // disposed asynchronously after the test and would hit a closed pool.
        }
    }

    @Test
    fun batteryOptimizationCardHiddenWhenSyncOff() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val crypto = CryptoManager(context)
        crypto.selfHostedSyncEnabled = false
        crypto.cloudSyncEnabled = false
        crypto.syncEnabled = false
        crypto.serverUrl = ""
        val db = Room.inMemoryDatabaseBuilder(context, KapsulaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = VaultRepository(context, crypto, db)

        try {
            composeRule.setContent {
                MaterialTheme {
                    val scope = rememberCoroutineScope()
                    SyncSettingsSection(
                        crypto = crypto,
                        repo = repo,
                        scope = scope,
                        selfHostedSyncEnabled = false,
                        onSelfHostedSyncEnabledChange = {},
                        cloudSyncEnabled = false,
                        onCloudSyncEnabledChange = {},
                        syncEnabled = false,
                        onSyncEnabledChange = {},
                        serverHost = "",
                        onServerHostChange = {},
                        serverPort = "",
                        onServerPortChange = {},
                        serverToken = "",
                        onServerTokenChange = {},
                        connectionStatus = null,
                        onConnectionStatusChange = {},
                        busy = false,
                        onBusyChange = {},
                        onLaunchSaveEncryptedDb = {},
                        onLaunchImportEncryptedDb = {},
                        isIgnoringBatteryOptimizationsOverride = false
                    )
                }
            }

            composeRule.onNodeWithText("Background sync reliability").assertDoesNotExist()
        } finally {
            // Do not close the in-memory DB: Compose collectAsState Room flows are
            // disposed asynchronously after the test and would hit a closed pool.
        }
    }
}
