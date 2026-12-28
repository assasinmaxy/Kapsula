package app.kapsula.data.repo

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CloudSyncErrorMappingTest {

    @Test
    fun maps413StorageLimitExceededWithBytes() {
        val body = """{"detail":{"code":"storage_limit_exceeded","used_bytes":262144000,"limit_bytes":262144000}}"""
        val err = parseCloudError(413, body)
        assertEquals(CloudErrorCode.STORAGE_LIMIT_EXCEEDED, err.code)
        assertEquals(413, err.httpCode)
        assertEquals(262144000L, err.usedBytes)
        assertEquals(262144000L, err.limitBytes)
    }

    @Test
    fun maps402SubscriptionExpired() {
        val body = """{"detail":{"code":"subscription_expired"}}"""
        val err = parseCloudError(402, body)
        assertEquals(CloudErrorCode.SUBSCRIPTION_EXPIRED, err.code)
        assertEquals(402, err.httpCode)
    }

    @Test
    fun maps401InvalidCredentialsAnd403Variants() {
        assertEquals(
            CloudErrorCode.INVALID_CREDENTIALS,
            parseCloudError(401, """{"detail":"invalid_credentials"}""").code
        )
        assertEquals(
            CloudErrorCode.EMAIL_NOT_VERIFIED,
            parseCloudError(403, """{"detail":"email_not_verified"}""").code
        )
        assertEquals(
            CloudErrorCode.ACCOUNT_BLOCKED,
            parseCloudError(403, """{"detail":"blocked"}""").code
        )
    }

    @Test
    fun buildsSyncV2UrlWithAndWithoutCursor() {
        assertEquals(
            "https://cloud.kapsula.app/api/v2/sync?limit=500",
            buildSyncV2Url("https://cloud.kapsula.app/", "", 500)
        )
        assertEquals(
            "https://cloud.kapsula.app/api/v2/sync?since=cur%3A123&limit=500",
            buildSyncV2Url("https://cloud.kapsula.app", "cur:123", 500)
        )
        assertEquals(
            "https://cloud.kapsula.app/api/v2/sync?since=42&limit=500",
            buildSyncV2Url("https://cloud.kapsula.app", "42", 500)
        )
    }

    @Test
    fun mapsAuthValidationRateLimitSmtpAndDeviceErrors() {
        val weak = parseCloudError(400, """{"detail":{"code":"weak_password","message":"Too short"}}""")
        assertEquals(CloudErrorCode.WEAK_PASSWORD, weak.code)
        assertEquals("Too short", weak.serverMessage)

        assertEquals(
            CloudErrorCode.INVALID_EMAIL,
            parseCloudError(400, """{"detail":{"code":"invalid_email"}}""").code
        )
        assertEquals(
            CloudErrorCode.INVALID_OR_EXPIRED_CODE,
            parseCloudError(400, """{"detail":{"code":"invalid_or_expired_code"}}""").code
        )
        assertEquals(
            CloudErrorCode.ALREADY_VERIFIED,
            parseCloudError(400, """{"detail":{"code":"already_verified"}}""").code
        )
        assertEquals(
            CloudErrorCode.EMAIL_ALREADY_REGISTERED,
            parseCloudError(409, """{"detail":{"code":"email_already_registered"}}""").code
        )
        assertEquals(
            CloudErrorCode.TOO_MANY_REQUESTS,
            parseCloudError(429, """{"detail":{"code":"code_cooldown"}}""").code
        )
        assertEquals(
            CloudErrorCode.TOO_MANY_REQUESTS,
            parseCloudError(429, """{"detail":{"code":"rate_limit_exceeded"}}""").code
        )
        assertEquals(
            CloudErrorCode.EMAIL_NOT_CONFIGURED,
            parseCloudError(503, """{"detail":{"code":"smtp_not_configured"}}""").code
        )
        assertEquals(
            CloudErrorCode.EMAIL_NOT_CONFIGURED,
            parseCloudError(503, """{"detail":{"code":"smtp_delivery_failed"}}""").code
        )
        assertEquals(
            CloudErrorCode.DEVICE_NOT_FOUND,
            parseCloudError(404, """{"detail":{"code":"device_not_found"}}""").code
        )
    }

    @Test
    fun parsesAccountAndDevicesJson() {
        val json = JSONObject(
            """
            {
              "email": "user@example.com",
              "plan": "pro",
              "subscription_expires_at": 1800000000000,
              "storage_used_bytes": 10485760,
              "storage_limit_bytes": 262144000,
              "devices": [
                {"id": "d1", "name": "Pixel", "created_at": 1000, "last_seen_at": 2000, "current": true},
                {"id": "d2", "name": "Tablet", "created_at": 1500, "last_seen_at": 1800, "current": false}
              ]
            }
            """.trimIndent()
        )
        val info = parseAccountInfoJson(json, json)
        assertEquals("user@example.com", info.email)
        assertEquals("pro", info.plan)
        assertEquals(1800000000000L, info.subscriptionExpiresAt)
        assertEquals(10485760L, info.storageUsedBytes)
        assertEquals(262144000L, info.storageLimitBytes)
        assertEquals(2, info.devices.size)
        assertTrue(info.devices[0].current)
        assertFalse(info.devices[1].current)
        val defaults = parseAccountInfoJson(JSONObject("""{"email":"a@b.c","subscription_expires_at":null}"""))
        assertNull(defaults.subscriptionExpiresAt)
        assertEquals(5L * 1024L * 1024L, defaults.storageLimitBytes)
        assertEquals(50L * 1024L * 1024L, defaults.trafficLimitBytes)
        assertEquals(30, defaults.trafficWindowDays)
    }

    @Test
    fun maps429TrafficLimitExceededWithWindowDays() {
        val body = """{"detail":{"code":"traffic_limit_exceeded","used_bytes":52428800,"limit_bytes":52428800,"window_days":30}}"""
        val err = parseCloudError(429, body)
        assertEquals(CloudErrorCode.TRAFFIC_LIMIT_EXCEEDED, err.code)
        assertEquals(429, err.httpCode)
        assertEquals(52428800L, err.usedBytes)
        assertEquals(52428800L, err.limitBytes)
        assertEquals(30, err.windowDays)
    }

    @Test
    fun parsesTrafficFieldsFromAccountJson() {
        val json = JSONObject(
            """
            {
              "email": "user@example.com",
              "plan": "basic",
              "storage_used_bytes": 1048576,
              "storage_limit_bytes": 104857600,
              "traffic_used_bytes": 12582912,
              "traffic_limit_bytes": 1073741824,
              "traffic_window_days": 30
            }
            """.trimIndent()
        )
        val info = parseAccountInfoJson(json)
        assertEquals(12582912L, info.trafficUsedBytes)
        assertEquals(1073741824L, info.trafficLimitBytes)
        assertEquals(30, info.trafficWindowDays)
    }

    @Test
    fun maps400ConsentRequired() {
        val body = """{"detail":{"code":"consent_required","message":"You must accept the Privacy Policy and Terms of Use"}}"""
        val err = parseCloudError(400, body)
        assertEquals(CloudErrorCode.CONSENT_REQUIRED, err.code)
        assertEquals(400, err.httpCode)
    }
}
