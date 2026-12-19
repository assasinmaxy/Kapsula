package app.kapsula.data.repo

import org.json.JSONObject
import java.net.URLEncoder

enum class CloudErrorCode {
    INVALID_CREDENTIALS,
    EMAIL_NOT_VERIFIED,
    ACCOUNT_BLOCKED,
    STORAGE_LIMIT_EXCEEDED,
    SUBSCRIPTION_EXPIRED,
    CANNOT_REVOKE_CURRENT_DEVICE,
    SERVER_UNREACHABLE,
    HTTP_ERROR
}

class CloudSyncException(
    val code: CloudErrorCode,
    val httpCode: Int = 0,
    val usedBytes: Long? = null,
    val limitBytes: Long? = null,
    message: String = code.name,
    cause: Throwable? = null
) : RuntimeException(message, cause)

data class CloudDeviceInfo(
    val id: String,
    val name: String,
    val createdAt: Long,
    val lastSeenAt: Long,
    val current: Boolean
)

data class CloudAccountInfo(
    val email: String,
    val plan: String,
    val subscriptionExpiresAt: Long?,
    val storageUsedBytes: Long,
    val storageLimitBytes: Long,
    val devices: List<CloudDeviceInfo> = emptyList()
)

fun buildSyncV2Url(baseUrl: String, sinceCursor: String, limit: Int = 500): String {
    val cleanBase = baseUrl.trim().trimEnd('/')
    val clampedLimit = limit.coerceIn(1, 500)
    return if (sinceCursor.isBlank()) {
        "$cleanBase/api/v2/sync?limit=$clampedLimit"
    } else {
        val encoded = URLEncoder.encode(sinceCursor, "UTF-8")
        "$cleanBase/api/v2/sync?since=$encoded&limit=$clampedLimit"
    }
}

/**
 * Pure parser for API v2 HTTP error responses:
 * - 401 -> INVALID_CREDENTIALS
 * - 402 -> SUBSCRIPTION_EXPIRED
 * - 403 -> EMAIL_NOT_VERIFIED / ACCOUNT_BLOCKED (from detail.code or detail string)
 * - 413 -> STORAGE_LIMIT_EXCEEDED (with optional used_bytes, limit_bytes)
 * - 400 -> CANNOT_REVOKE_CURRENT_DEVICE (if applicable) or HTTP_ERROR
 */
fun parseCloudError(httpCode: Int, responseBody: String?): CloudSyncException {
    var detailCode = ""
    var usedBytes: Long? = null
    var limitBytes: Long? = null

    if (!responseBody.isNullOrBlank()) {
        runCatching {
            val root = JSONObject(responseBody)
            val detailObj = root.optJSONObject("detail")
            if (detailObj != null) {
                detailCode = detailObj.optString("code", "").lowercase()
                if (detailObj.has("used_bytes")) usedBytes = detailObj.optLong("used_bytes")
                if (detailObj.has("limit_bytes")) limitBytes = detailObj.optLong("limit_bytes")
            } else {
                detailCode = root.optString("detail", root.optString("code", "")).lowercase()
            }
        }
    }

    val errorCode = when {
        httpCode == 413 || detailCode == "storage_limit_exceeded" -> CloudErrorCode.STORAGE_LIMIT_EXCEEDED
        httpCode == 402 || detailCode == "subscription_expired" -> CloudErrorCode.SUBSCRIPTION_EXPIRED
        httpCode == 401 || detailCode == "invalid_credentials" -> CloudErrorCode.INVALID_CREDENTIALS
        detailCode == "email_not_verified" -> CloudErrorCode.EMAIL_NOT_VERIFIED
        detailCode == "blocked" -> CloudErrorCode.ACCOUNT_BLOCKED
        httpCode == 403 -> CloudErrorCode.ACCOUNT_BLOCKED
        httpCode == 400 && (detailCode.contains("current") || detailCode.contains("revoke")) ->
            CloudErrorCode.CANNOT_REVOKE_CURRENT_DEVICE
        else -> CloudErrorCode.HTTP_ERROR
    }

    return CloudSyncException(
        code = errorCode,
        httpCode = httpCode,
        usedBytes = usedBytes,
        limitBytes = limitBytes,
        message = "HTTP $httpCode ($errorCode)"
    )
}

fun parseAccountInfoJson(accountJson: JSONObject, devicesRoot: JSONObject? = null): CloudAccountInfo {
    val devicesArr = (devicesRoot ?: accountJson).optJSONArray("devices")
    val devices = mutableListOf<CloudDeviceInfo>()
    if (devicesArr != null) {
        for (i in 0 until devicesArr.length()) {
            val d = devicesArr.optJSONObject(i) ?: continue
            devices.add(
                CloudDeviceInfo(
                    id = d.optString("id"),
                    name = d.optString("name"),
                    createdAt = d.optLong("created_at", 0L),
                    lastSeenAt = d.optLong("last_seen_at", 0L),
                    current = d.optBoolean("current", false)
                )
            )
        }
    }
    val expiresAt = if (accountJson.isNull("subscription_expires_at") || !accountJson.has("subscription_expires_at")) {
        null
    } else {
        accountJson.optLong("subscription_expires_at", 0L).takeIf { it > 0L }
    }
    return CloudAccountInfo(
        email = accountJson.optString("email", ""),
        plan = accountJson.optString("plan", "free"),
        subscriptionExpiresAt = expiresAt,
        storageUsedBytes = accountJson.optLong("storage_used_bytes", 0L),
        storageLimitBytes = accountJson.optLong("storage_limit_bytes", 250L * 1024L * 1024L),
        devices = devices
    )
}
