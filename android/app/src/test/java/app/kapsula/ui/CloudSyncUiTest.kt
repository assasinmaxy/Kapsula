package app.kapsula.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.CloudAccountInfo
import app.kapsula.data.repo.CloudDeviceInfo
import app.kapsula.data.repo.VaultRepository
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class CloudSyncUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun syncModeSelectorSwitchesBetweenAllThreeModes() {
        var mode by mutableStateOf(CryptoManager.SYNC_MODE_OFF)
        composeRule.setContent {
            MaterialTheme {
                SyncModeSelector(
                    selectedMode = mode,
                    onModeSelected = { mode = it }
                )
            }
        }

        composeRule.onNodeWithText("Do not sync").assertIsDisplayed()
        composeRule.onNodeWithText("My server").assertIsDisplayed().performClick()
        assertEquals(CryptoManager.SYNC_MODE_SELF, mode)

        composeRule.onNodeWithText("Kapsula Cloud").assertIsDisplayed().performClick()
        assertEquals(CryptoManager.SYNC_MODE_CLOUD, mode)
    }

    @Test
    fun cloudAccountCardShowsSubscriptionStorageDevicesAndActions() {
        var revokedId: String? = null
        var synced = false
        var loggedOut = false
        val futureExpiry = System.currentTimeMillis() + 30L * 24L * 3600L * 1000L

        val account = CloudAccountInfo(
            email = "cloud@kapsula.app",
            plan = "pro",
            subscriptionExpiresAt = futureExpiry,
            storageUsedBytes = 10L * 1024L * 1024L,
            storageLimitBytes = 250L * 1024L * 1024L,
            devices = listOf(
                CloudDeviceInfo("d1", "Pixel 8", 1000L, 2000L, current = true),
                CloudDeviceInfo("d2", "Galaxy Tab", 1000L, 2000L, current = false)
            )
        )

        composeRule.setContent {
            MaterialTheme {
                CloudAccountCard(
                    account = account,
                    emailFallback = "cloud@kapsula.app",
                    busy = false,
                    onSyncNow = { synced = true },
                    onRevokeDevice = { revokedId = it },
                    onLogout = { loggedOut = true }
                )
            }
        }

        composeRule.onNodeWithText("cloud@kapsula.app").assertIsDisplayed()
        composeRule.onNodeWithText("Used 10 MB of 250 MB").assertIsDisplayed()
        composeRule.onNodeWithText("Pixel 8").assertIsDisplayed()
        composeRule.onNodeWithText("This phone").assertIsDisplayed()
        composeRule.onNodeWithText("Galaxy Tab").assertIsDisplayed()

        composeRule.onNodeWithText("Revoke").performClick()
        assertEquals("d2", revokedId)

        composeRule.onNodeWithText("Sync now").performClick()
        assertEquals(true, synced)

        composeRule.onNodeWithText("Log out").performClick()
        assertEquals(true, loggedOut)
    }

    @Test
    fun cloudAccountCardShowsNoExpirationWhenSubscriptionExpiresAtIsNull() {
        val account = CloudAccountInfo(
            email = "free@kapsula.app",
            plan = "free",
            subscriptionExpiresAt = null,
            storageUsedBytes = 0L,
            storageLimitBytes = 250L * 1024L * 1024L,
            devices = emptyList()
        )

        composeRule.setContent {
            MaterialTheme {
                CloudAccountCard(
                    account = account,
                    emailFallback = "free@kapsula.app",
                    busy = false,
                    onSyncNow = {},
                    onRevokeDevice = {},
                    onLogout = {}
                )
            }
        }

        composeRule.onNodeWithText("No expiration").assertIsDisplayed()
    }

    @Test
    fun cloudSyncPanelShowsAndEditsCloudServerUrl() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("kapsula_secure_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        val db = Room.inMemoryDatabaseBuilder(context, KapsulaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val crypto = CryptoManager(context, useKeyStore = false)
            assertEquals("http://kiselev.sytes.net:8099", crypto.cloudServerUrl)
            val repo = VaultRepository(context, crypto, db)

            composeRule.setContent {
                MaterialTheme {
                    CloudSyncPanel(
                        crypto = crypto,
                        repo = repo,
                        busy = false,
                        onBusyChange = {},
                        onStatusMessage = {}
                    )
                }
            }

            composeRule.onNodeWithText("Cloud server URL").assertIsDisplayed()
            composeRule.onNodeWithText("http://kiselev.sytes.net:8099").assertIsDisplayed()

            composeRule.onNodeWithText("Cloud server URL")
                .performTextReplacement("http://192.168.1.50:8099")
            composeRule.onNodeWithText("http://192.168.1.50:8099").assertIsDisplayed()
        } finally {
            db.close()
        }
    }

    @Test
    fun cloudAccountCardShowsNeverSyncedWhenLastSyncAtIsZero() {
        val account = CloudAccountInfo(
            email = "free@kapsula.app",
            plan = "free",
            subscriptionExpiresAt = null,
            storageUsedBytes = 0L,
            storageLimitBytes = 250L * 1024L * 1024L,
            devices = emptyList()
        )

        composeRule.setContent {
            MaterialTheme {
                CloudAccountCard(
                    account = account,
                    emailFallback = "free@kapsula.app",
                    lastSyncAt = 0L,
                    busy = false,
                    onSyncNow = {},
                    onRevokeDevice = {},
                    onLogout = {}
                )
            }
        }

        composeRule.onNodeWithText("Never synced").assertIsDisplayed()
    }

    @Test
    fun cloudAccountCardShowsFormattedLastSyncWhenLastSyncAtIsNonZero() {
        val syncTime = 1_700_000_000_000L
        val expectedFormatted = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            .format(Date(syncTime))
        val account = CloudAccountInfo(
            email = "pro@kapsula.app",
            plan = "pro",
            subscriptionExpiresAt = null,
            storageUsedBytes = 0L,
            storageLimitBytes = 250L * 1024L * 1024L,
            devices = emptyList()
        )

        composeRule.setContent {
            MaterialTheme {
                CloudAccountCard(
                    account = account,
                    emailFallback = "pro@kapsula.app",
                    lastSyncAt = syncTime,
                    busy = false,
                    onSyncNow = {},
                    onRevokeDevice = {},
                    onLogout = {}
                )
            }
        }

        composeRule.onNodeWithText("Last sync: $expectedFormatted").assertIsDisplayed()
    }
}
