package app.kapsula.ui

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.BuildConfig
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.CloudAccountInfo
import app.kapsula.data.repo.CloudBillingPeriod
import app.kapsula.data.repo.CloudDeviceInfo
import app.kapsula.data.repo.CloudPlanInfo
import app.kapsula.data.repo.CloudPlanPricing
import app.kapsula.data.repo.CloudPlansResponse
import app.kapsula.data.repo.VaultRepository
import app.kapsula.data.repo.FallbackPlanLimits
import app.kapsula.data.repo.plansAreStaleForPricing
import app.kapsula.data.repo.resolvePlanLimits
import app.kapsula.data.repo.yearlySavingsPercent
import app.kapsula.export.ImportExportManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class CloudSyncUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun syncTogglesEnableSelfHostedAndCloudIndependently() {
        var self by mutableStateOf(false)
        var cloud by mutableStateOf(false)
        composeRule.setContent {
            MaterialTheme {
                androidx.compose.foundation.layout.Column {
                    SyncSourceToggle(
                        title = "Sync with my server",
                        checked = self,
                        testTag = SYNC_SELF_TOGGLE_TAG,
                        onCheckedChange = { self = it }
                    )
                    SyncSourceToggle(
                        title = "Sync with Kapsula Cloud",
                        checked = cloud,
                        testTag = SYNC_CLOUD_TOGGLE_TAG,
                        onCheckedChange = { cloud = it }
                    )
                }
            }
        }

        composeRule.onNodeWithText("Sync with my server").assertIsDisplayed()
        composeRule.onNodeWithText("Sync with Kapsula Cloud").assertIsDisplayed()
        composeRule.onNodeWithTag(SYNC_SELF_TOGGLE_TAG).performClick()
        assertEquals(true, self)
        assertEquals(false, cloud)
        composeRule.onNodeWithTag(SYNC_CLOUD_TOGGLE_TAG).performClick()
        assertEquals(true, self)
        assertEquals(true, cloud)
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
            trafficUsedBytes = 12L * 1024L * 1024L,
            trafficLimitBytes = 50L * 1024L * 1024L,
            trafficWindowDays = 30,
            devices = listOf(
                CloudDeviceInfo("d1", "Pixel 8", 1000L, 2000L, current = true),
                CloudDeviceInfo("d2", "Galaxy Tab", 1000L, 2000L, current = false)
            )
        )

        composeRule.setContent {
            MaterialTheme {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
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
        }

        composeRule.onNodeWithText("cloud@kapsula.app").assertIsDisplayed()
        composeRule.onNodeWithText("Sync now").assertIsDisplayed()
        composeRule.onNodeWithText("Log out").assertIsDisplayed()

        // Technical info starts collapsed
        composeRule.onNodeWithTag(CLOUD_TECH_SPOILER_HEADER_TAG).assertExists()
        composeRule.onAllNodesWithTag(CLOUD_TECH_SPOILER_CONTENT_TAG).assertCountEquals(0)
        composeRule.onNodeWithTag(CLOUD_TECH_SPOILER_HEADER_TAG).performClick()
        composeRule.onNodeWithTag(CLOUD_TECH_SPOILER_CONTENT_TAG).assertExists()

        composeRule.onNodeWithText("Used 10 MB of 250 MB").assertExists()
        composeRule.onNodeWithText("Traffic (30 days): 12 MB of 50 MB").assertExists()
        composeRule.onNodeWithText("Pixel 8").assertExists()
        composeRule.onNodeWithText("This phone").assertExists()
        composeRule.onNodeWithText("Galaxy Tab").assertExists()

        composeRule.onNodeWithText("Revoke").performScrollTo().performClick()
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
    fun cloudSyncPanelHidesCloudServerUrlAndUsesBuildConfigConstant() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("kapsula_secure_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().putString("cloud_server_url", "http://stale.example.local:9999").commit()
        val db = Room.inMemoryDatabaseBuilder(context, KapsulaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val expectedUrl = BuildConfig.CLOUD_SERVER_URL.trim().trimEnd('/')
            val crypto = CryptoManager(context, useKeyStore = false)
            assertEquals(expectedUrl, CryptoManager.DEFAULT_CLOUD_SERVER_URL)
            assertEquals(expectedUrl, crypto.cloudServerUrl)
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

            // Sign-in screen must not show the cloud server URL input field
            assertEquals(0, composeRule.onAllNodesWithText("Cloud server URL").fetchSemanticsNodes().size)
            assertEquals(0, composeRule.onAllNodesWithText("http://stale.example.local:9999").fetchSemanticsNodes().size)

            // Register screen must not show the cloud server URL input field either
            composeRule.onNodeWithText("Register").assertIsDisplayed().performClick()
            assertEquals(0, composeRule.onAllNodesWithText("Cloud server URL").fetchSemanticsNodes().size)
            assertEquals(0, composeRule.onAllNodesWithText("http://stale.example.local:9999").fetchSemanticsNodes().size)
        } finally {
            // Do not close the in-memory DB: Compose collectAsState Room flows are
            // disposed asynchronously after the test and would hit a closed pool.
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

        composeRule.onNodeWithTag(CLOUD_TECH_SPOILER_HEADER_TAG).performClick()
        composeRule.onNodeWithText("Never synced").assertExists()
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

        composeRule.onNodeWithTag(CLOUD_TECH_SPOILER_HEADER_TAG).performClick()
        composeRule.onNodeWithText("Last sync: $expectedFormatted").assertExists()
    }

    @Test
    fun syncSettingsListsCloudAboveSelfHostedAndInvokesNavigationCallbacks() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("kapsula_secure_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val db = Room.inMemoryDatabaseBuilder(context, KapsulaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val crypto = CryptoManager(context, useKeyStore = false)
            val repo = VaultRepository(context, crypto, db)
            var selfHostedEnabled by mutableStateOf(false)
            var cloudEnabled by mutableStateOf(false)
            var syncEnabled by mutableStateOf(false)
            var serverHost by mutableStateOf("")
            var serverPort by mutableStateOf("")
            var serverToken by mutableStateOf("")
            var status by mutableStateOf<String?>(null)
            var busy by mutableStateOf(false)
            var openedCloud = false
            var openedSelfHosted = false

            composeRule.setContent {
                MaterialTheme {
                    val scope = rememberCoroutineScope()
                    SyncSettingsSection(
                        crypto = crypto,
                        repo = repo,
                        scope = scope,
                        selfHostedSyncEnabled = selfHostedEnabled,
                        onSelfHostedSyncEnabledChange = { selfHostedEnabled = it },
                        cloudSyncEnabled = cloudEnabled,
                        onCloudSyncEnabledChange = { cloudEnabled = it },
                        syncEnabled = syncEnabled,
                        onSyncEnabledChange = { syncEnabled = it },
                        serverHost = serverHost,
                        onServerHostChange = { serverHost = it },
                        serverPort = serverPort,
                        onServerPortChange = { serverPort = it },
                        serverToken = serverToken,
                        onServerTokenChange = { serverToken = it },
                        connectionStatus = status,
                        onConnectionStatusChange = { status = it },
                        busy = busy,
                        onBusyChange = { busy = it },
                        onLaunchSaveEncryptedDb = {},
                        onLaunchImportEncryptedDb = {},
                        isIgnoringBatteryOptimizationsOverride = true,
                        onOpenCloudSettings = { openedCloud = true },
                        onOpenSelfHostedSettings = { openedSelfHosted = true }
                    )
                }
            }

            val cloudTop = composeRule.onNodeWithTag(SYNC_CLOUD_ROW_TAG).getUnclippedBoundsInRoot().top
            val selfTop = composeRule.onNodeWithTag(SYNC_SELF_ROW_TAG).getUnclippedBoundsInRoot().top
            assertTrue("Expected Cloud row ($cloudTop) above My server row ($selfTop)", cloudTop < selfTop)

            composeRule.onNodeWithTag(SYNC_CLOUD_ROW_TAG).performClick()
            assertTrue(openedCloud)

            composeRule.onNodeWithTag(SYNC_SELF_ROW_TAG).performClick()
            assertTrue(openedSelfHosted)
        } finally {
            // Do not close the in-memory DB: Compose collectAsState Room flows are
            // disposed asynchronously after the test and would hit a closed pool.
        }
    }

    @Test
    fun settingsScreenNavigatesToCloudAndSelfHostedSubmenus() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("kapsula_secure_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val db = Room.inMemoryDatabaseBuilder(context, KapsulaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val crypto = CryptoManager(context, useKeyStore = false)
            crypto.generateAndSaveNewMasterKey()
            val repo = VaultRepository(context, crypto, db)
            val importExport = ImportExportManager(context, repo)

            composeRule.setContent {
                MaterialTheme {
                    SettingsScreen(
                        crypto = crypto,
                        repo = repo,
                        importExport = importExport,
                        onBack = {}
                    )
                }
            }

            composeRule.onNodeWithText("Sync").performClick()

            // Enable Cloud toggle, open Cloud submenu, verify Email field, go back to Sync
            composeRule.onNodeWithTag(SYNC_CLOUD_TOGGLE_TAG).performScrollTo().performClick()
            composeRule.onNodeWithTag(SYNC_CLOUD_ROW_TAG).performScrollTo().performClick()
            composeRule.onNodeWithText("Email").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithContentDescription("Back").performClick()
            composeRule.onNodeWithText("Encrypted database sync").assertIsDisplayed()

            // While Cloud is still enabled, open My server submenu, verify host/token fields, go back to Sync
            composeRule.onNodeWithTag(SYNC_SELF_ROW_TAG).performScrollTo().performClick()
            composeRule.onNodeWithTag(SERVER_HOST_FIELD_TAG).performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag(SERVER_TOKEN_FIELD_TAG).performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithContentDescription("Back").performClick()
            composeRule.onNodeWithText("Encrypted database sync").assertIsDisplayed()
        } finally {
            // Do not close the in-memory DB: Compose collectAsState Room flows are
            // disposed asynchronously after the test and would hit a closed pool.
        }
    }

    @Test
    fun cloudAccountCardRequiresConfirmationBeforeDeletingAccount() {
        var deleteCalls = 0
        composeRule.setContent {
            MaterialTheme {
                CloudAccountCard(
                    account = null,
                    emailFallback = "user@kapsula-notes.ru",
                    busy = false,
                    onSyncNow = {},
                    onRevokeDevice = {},
                    onLogout = {},
                    onDeleteAccount = { deleteCalls += 1 }
                )
            }
        }

        composeRule.onNodeWithTag(CLOUD_DELETE_ACCOUNT_BUTTON_TAG)
            .assertIsDisplayed()
            .performClick()
        assertEquals(0, deleteCalls)

        composeRule.onNodeWithText("Delete cloud account?").assertIsDisplayed()
        composeRule.onNodeWithText("Delete permanently").performClick()
        assertEquals(1, deleteCalls)
    }

    @Test
    fun cloudPlanCardRendersPlanExpiryPricesForBothPeriodsAndSubscribeRenewLabels() {
        val futureExpiry = System.currentTimeMillis() + 30L * 24L * 3600L * 1000L
        val expectedDate = DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault())
            .format(Date(futureExpiry))
        val plans = CloudPlansResponse(
            plans = mapOf(
                "free" to CloudPlanInfo("free", 5L * 1024 * 1024, 50L * 1024 * 1024, null),
                "basic" to CloudPlanInfo("basic", 100L * 1024 * 1024, 500L * 1024 * 1024, CloudPlanPricing(10000L, 100000L)),
                "pro" to CloudPlanInfo("pro", 250L * 1024 * 1024, 1024L * 1024 * 1024, CloudPlanPricing(25000L, 250000L))
            )
        )
        var currentPlan by mutableStateOf("free")
        var currentExpiry by mutableStateOf<Long?>(null)
        var purchasedPlan: String? = null
        var purchasedPeriod: CloudBillingPeriod? = null

        composeRule.setContent {
            MaterialTheme {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    CloudAccountCard(
                        account = CloudAccountInfo(
                            email = "user@kapsula-notes.ru",
                            plan = currentPlan,
                            subscriptionExpiresAt = currentExpiry,
                            subscriptionActive = true,
                            storageUsedBytes = 2L * 1024 * 1024,
                            storageLimitBytes = 100L * 1024 * 1024
                        ),
                        emailFallback = "user@kapsula-notes.ru",
                        busy = false,
                        plans = plans,
                        onSyncNow = {},
                        onRevokeDevice = {},
                        onLogout = {},
                        onPurchasePlan = { p, per ->
                            purchasedPlan = p
                            purchasedPeriod = per
                        }
                    )
                }
            }
        }

        composeRule.onNodeWithText("Current plan: Free").assertIsDisplayed()
        // Feature bullet lines for both plans (limits resolved from plans or fallback).
        composeRule.onNodeWithText("100 MB for notes and attachments").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("500 MB traffic per month").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("250 MB for notes and attachments").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("1024 MB traffic per month").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("100 ₽/mo").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("250 ₽/mo").performScrollTo().assertIsDisplayed()
        // Both periods are always visible on each plan card.
        composeRule.onAllNodesWithText("1000 ₽/yr").assertCountEquals(1)
        composeRule.onNodeWithText("2500 ₽/yr").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Subscribe Basic — 100 ₽/mo").performScrollTo().assertIsDisplayed()
        // Basic is the default selection and is not the current plan yet.
        composeRule.onNodeWithText("Selected").performScrollTo().assertIsDisplayed()

        // Switch to Year period
        composeRule.onNodeWithTag(CLOUD_PLAN_PERIOD_YEAR_TAG).performScrollTo().performClick()
        composeRule.onAllNodesWithText("1000 ₽/yr").assertCountEquals(1)
        composeRule.onAllNodesWithText("2500 ₽/yr").assertCountEquals(1)
        composeRule.onNodeWithText("Subscribe Basic — 1000 ₽/yr").performScrollTo().assertIsDisplayed()

        // Select Pro and click Subscribe
        composeRule.onNodeWithTag(CLOUD_PLAN_OPTION_PRO_TAG).performScrollTo().performClick()
        composeRule.onNodeWithText("Subscribe Pro — 2500 ₽/yr").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(CLOUD_PLAN_SUBSCRIBE_BUTTON_TAG).performScrollTo().performClick()
        assertEquals("pro", purchasedPlan)
        assertEquals(CloudBillingPeriod.YEAR, purchasedPeriod)

        // Update to active Basic plan with expiry -> shows Renew and formatted expiry date
        currentPlan = "basic"
        currentExpiry = futureExpiry
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Current plan: Basic").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Expires: $expectedDate").performScrollTo().assertIsDisplayed()
        // The current plan badge replaces the selected badge on that plan card.
        composeRule.onAllNodesWithText("Current").assertCountEquals(1)
        composeRule.onNodeWithText("Renew Basic — 1000 ₽/yr").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun cloudPlanCardShowsExpiredStateWhenSubscriptionIsExpired() {
        val pastExpiry = System.currentTimeMillis() - 5L * 24L * 3600L * 1000L
        val plans = CloudPlansResponse(
            plans = mapOf(
                "basic" to CloudPlanInfo("basic", 100L * 1024 * 1024, 500L * 1024 * 1024, CloudPlanPricing(10000L, 100000L)),
                "pro" to CloudPlanInfo("pro", 250L * 1024 * 1024, 1024L * 1024 * 1024, CloudPlanPricing(25000L, 250000L))
            )
        )

        composeRule.setContent {
            MaterialTheme {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    CloudAccountCard(
                        account = CloudAccountInfo(
                            email = "expired@kapsula-notes.ru",
                            plan = "basic",
                            subscriptionExpiresAt = pastExpiry,
                            subscriptionActive = false,
                            storageUsedBytes = 10L * 1024 * 1024,
                            storageLimitBytes = 100L * 1024 * 1024
                        ),
                        emailFallback = "expired@kapsula-notes.ru",
                        busy = false,
                        plans = plans,
                        onSyncNow = {},
                        onRevokeDevice = {},
                        onLogout = {},
                        onPurchasePlan = { _, _ -> }
                    )
                }
            }
        }

        composeRule.onAllNodesWithText("Subscription expired").assertCountEquals(2)
        composeRule.onNodeWithText("Subscribe Basic — 100 ₽/mo").performScrollTo().assertIsDisplayed()
        // The expired current plan must not be advertised as the active plan badge.
        composeRule.onAllNodesWithText("Current").assertCountEquals(0)
    }

    @Test
    fun cloudPlanCardHidesPurchaseUiWhenBillingDisabled() {
        val plans = CloudPlansResponse(
            plans = mapOf(
                "basic" to CloudPlanInfo("basic", 100L * 1024 * 1024, 500L * 1024 * 1024, CloudPlanPricing(10000L, 100000L)),
                "pro" to CloudPlanInfo("pro", 250L * 1024 * 1024, 1024L * 1024 * 1024, CloudPlanPricing(25000L, 250000L))
            )
        )

        composeRule.setContent {
            MaterialTheme {
                CloudAccountCard(
                    account = CloudAccountInfo(
                        email = "user@kapsula-notes.ru",
                        plan = "free",
                        subscriptionExpiresAt = null,
                        storageUsedBytes = 0L,
                        storageLimitBytes = 5L * 1024 * 1024
                    ),
                    emailFallback = "user@kapsula-notes.ru",
                    busy = false,
                    plans = plans,
                    billingDisabled = true,
                    onSyncNow = {},
                    onRevokeDevice = {},
                    onLogout = {},
                    onPurchasePlan = { _, _ -> }
                )
            }
        }

        composeRule.onNodeWithText("Current plan: Free").assertIsDisplayed()
        composeRule.onAllNodesWithTag(CLOUD_PLAN_SUBSCRIBE_BUTTON_TAG).assertCountEquals(0)
        composeRule.onAllNodesWithTag(CLOUD_PLAN_PERIOD_MONTH_TAG).assertCountEquals(0)
    }

    @Test
    fun cloudPlanCardShowsProLimitsWhenCachedPlansAreStaleAndAccountPricesPro() {
        // Regression: the in-memory plan cache may still hold the pre-upgrade
        // /api/v2/plans response (free + basic only) while account.pricing already
        // contains pro. The Pro card must never render price-only.
        val stalePlans = CloudPlansResponse(
            plans = mapOf(
                "free" to CloudPlanInfo("free", 5L * 1024 * 1024, 50L * 1024 * 1024, null),
                "basic" to CloudPlanInfo("basic", 100L * 1024 * 1024, 500L * 1024 * 1024, CloudPlanPricing(10000L, 100000L))
            )
        )
        val pricing = mapOf(
            "basic" to CloudPlanPricing(10000L, 100000L),
            "pro" to CloudPlanPricing(25000L, 250000L)
        )

        // Pure helpers: stale cache detected and fallback limits available.
        assertTrue(plansAreStaleForPricing(stalePlans, pricing))
        assertFalse(plansAreStaleForPricing(stalePlans, mapOf("basic" to CloudPlanPricing(10000L, 100000L))))
        assertEquals(FallbackPlanLimits.PRO_STORAGE_LIMIT_BYTES, resolvePlanLimits(stalePlans, "pro")?.storageLimitBytes)
        assertEquals(FallbackPlanLimits.PRO_TRAFFIC_LIMIT_BYTES, resolvePlanLimits(stalePlans, "pro")?.trafficLimitBytes)
        assertEquals(FallbackPlanLimits.BASIC_STORAGE_LIMIT_BYTES, resolvePlanLimits(stalePlans, "basic")?.storageLimitBytes)
        assertEquals(FallbackPlanLimits.FREE_STORAGE_LIMIT_BYTES, resolvePlanLimits(null, "free")?.storageLimitBytes)
        assertEquals(17, yearlySavingsPercent(CloudPlanPricing(10000L, 100000L)))
        assertEquals(17, yearlySavingsPercent(CloudPlanPricing(25000L, 250000L)))
        assertEquals(0, yearlySavingsPercent(CloudPlanPricing(10000L, 120000L)))

        composeRule.setContent {
            MaterialTheme {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    CloudAccountCard(
                        account = CloudAccountInfo(
                            email = "user@kapsula-notes.ru",
                            plan = "free",
                            subscriptionExpiresAt = null,
                            storageUsedBytes = 1L * 1024 * 1024,
                            storageLimitBytes = 5L * 1024 * 1024,
                            pricing = pricing
                        ),
                        emailFallback = "user@kapsula-notes.ru",
                        busy = false,
                        plans = stalePlans,
                        onSyncNow = {},
                        onRevokeDevice = {},
                        onLogout = {},
                        onPurchasePlan = { _, _ -> }
                    )
                }
            }
        }

        // Pro limits fall back to the known defaults; Pro prices come from account.pricing.
        composeRule.onNodeWithText("300 MB for notes and attachments").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("3000 MB traffic per month").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("250 ₽/mo").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("2500 ₽/yr").performScrollTo().assertIsDisplayed()
        // Both Basic and Pro have a 17% yearly saving; the year chip shows it.
        composeRule.onAllNodesWithText("−17%").assertCountEquals(1)
        composeRule.onNodeWithText("Subscribe Basic — 100 ₽/mo").performScrollTo().assertIsDisplayed()
    }
}
