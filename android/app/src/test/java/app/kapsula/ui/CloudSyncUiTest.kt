package app.kapsula.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.repo.CloudAccountInfo
import app.kapsula.data.repo.CloudDeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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
}
