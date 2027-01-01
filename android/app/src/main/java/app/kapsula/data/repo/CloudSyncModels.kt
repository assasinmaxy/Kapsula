package app.kapsula.data.repo

import org.json.JSONObject
import java.net.URLEncoder

enum class CloudErrorCode {
    INVALID_CREDENTIALS,
    EMAIL_NOT_VERIFIED,
    ACCOUNT_BLOCKED,
    STORAGE_LIMIT_EXCEEDED,
    TRAFFIC_LIMIT_EXCEEDED,
    SUBSCRIPTION_EXPIRED,
    CANNOT_REVOKE_CURRENT_DEVICE,
    WEAK_PASSWORD,
    INVALID_EMAIL,
    CONSENT_REQUIRED,
    INVALID_OR_EXPIRED_CODE,
    ALREADY_VERIFIED,
    EMAIL_ALREADY_REGISTERED,
    TOO_MANY_REQUESTS,
    EMAIL_NOT_CONFIGURED,
    BILLING_DISABLED,
    DEVICE_NOT_FOUND,
    SERVER_UNREACHABLE,
    HTTP_ERROR
}

class CloudSyncException(
    val code: CloudErrorCode,
    val httpCode: Int = 0,
    val usedBytes: Long? = null,
    val limitBytes: Long? = null,
    val windowDays: Int? = null,
    val serverMessage: String? = null,
    message: String = serverMessage?.takeIf { it.isNotBlank() } ?: code.name,
    cause: Throwable? = null
) : RuntimeException(message, cause)

data class CloudDeviceInfo(
    val id: String,
    val name: String,
    val createdAt: Long,
    val lastSeenAt: Long,
    val current: Boolean
)

data class CloudPlanPricing(
    val monthKop: Long,
    val yearKop: Long
)

data class CloudPlanInfo(
    val id: String,
    val storageLimitBytes: Long,
    val trafficLimitBytes: Long,
    val pricing: CloudPlanPricing? = null
)

data class CloudPlansResponse(
    val plans: Map<String, CloudPlanInfo>
)

/**
 * Known plan limits used as a hard fallback when the cached plan list is older
 * than the server's pricing (e.g. the old /api/v2/plans response that only
 * described free+basic while account.pricing already contains pro). The UI must
 * never show a price without the corresponding limits.
 */
object FallbackPlanLimits {
    const val BASIC_STORAGE_LIMIT_BYTES: Long = 100L * 1024L * 1024L
    const val BASIC_TRAFFIC_LIMIT_BYTES: Long = 1000L * 1024L * 1024L
    const val PRO_STORAGE_LIMIT_BYTES: Long = 300L * 1024L * 1024L
    const val PRO_TRAFFIC_LIMIT_BYTES: Long = 3000L * 1024L * 1024L
    const val FREE_STORAGE_LIMIT_BYTES: Long = 5L * 1024L * 1024L
    const val FREE_TRAFFIC_LIMIT_BYTES: Long = 50L * 1024L * 1024L

    /** Returns the known limits for [planId], or null for unknown plan ids. */
    fun limitsFor(planId: String): CloudPlanInfo? = when (planId.trim().lowercase()) {
        "free" -> CloudPlanInfo(
            id = "free",
            storageLimitBytes = FREE_STORAGE_LIMIT_BYTES,
            trafficLimitBytes = FREE_TRAFFIC_LIMIT_BYTES
        )
        "basic" -> CloudPlanInfo(
            id = "basic",
            storageLimitBytes = BASIC_STORAGE_LIMIT_BYTES,
            trafficLimitBytes = BASIC_TRAFFIC_LIMIT_BYTES
        )
        "pro" -> CloudPlanInfo(
            id = "pro",
            storageLimitBytes = PRO_STORAGE_LIMIT_BYTES,
            trafficLimitBytes = PRO_TRAFFIC_LIMIT_BYTES
        )
        else -> null
    }
}

/**
 * Resolves plan limits from the fetched plan list, falling back to the known
 * defaults for plan ids the plan list does not describe (stale cached plans).
 */
fun resolvePlanLimits(plans: CloudPlansResponse?, planId: String): CloudPlanInfo? {
    val normalized = planId.trim().lowercase()
    val fromPlans = plans?.plans?.get(normalized)
        ?: plans?.plans?.entries?.firstOrNull { it.key.lowercase() == normalized }?.value
    return fromPlans ?: FallbackPlanLimits.limitsFor(normalized)
}

/**
 * Returns true when the cached plan list is stale relative to the account
 * pricing map: every plan priced by the server must be described by the plan
 * list. A missing plan id means the cache predates a server plan addition.
 */
fun plansAreStaleForPricing(plans: CloudPlansResponse?, pricing: Map<String, CloudPlanPricing>): Boolean {
    if (pricing.isEmpty()) return false
    val knownIds = plans?.plans?.keys?.map { it.lowercase() }?.toSet() ?: emptySet()
    if (knownIds.isEmpty()) return true
    return pricing.keys.any { it.lowercase() !in knownIds }
}

/**
 * Merges pricing from the account with pricing found in the plan list; the plan
 * list wins because it is the authoritative source for a plan's own prices.
 */
fun resolvePlanPricingMap(
    plans: CloudPlansResponse?,
    accountPricing: Map<String, CloudPlanPricing>
): Map<String, CloudPlanPricing> = buildMap {
    accountPricing.forEach { (id, pricing) -> put(id.lowercase(), pricing) }
    plans?.plans?.forEach { (id, info) ->
        if (info.pricing != null) put(id.lowercase(), info.pricing)
    }
}

/**
 * Yearly savings percentage relative to paying 12 monthly prices, e.g.
 * 12 * 10000 = 120000 vs 100000 -> 17. Returns 0 when there is no real saving.
 */
fun yearlySavingsPercent(pricing: CloudPlanPricing?): Int {
    if (pricing == null) return 0
    val monthKop = pricing.monthKop
    val yearKop = pricing.yearKop
    if (monthKop <= 0L || yearKop <= 0L) return 0
    val fullYear = monthKop * 12L
    if (yearKop >= fullYear) return 0
    val saved = fullYear - yearKop
    val percent = kotlin.math.round(saved * 100.0 / fullYear.toDouble()).toInt()
    return percent.coerceAtLeast(1)
}

enum class CloudBillingPeriod(val apiValue: String) {
    MONTH("month"),
    YEAR("year")
}

data class CloudBillingPaymentResult(
    val paymentId: String,
    val amountKop: Long,
    val plan: String,
    val period: String,
    val confirmationUrl: String
)

data class CloudAccountInfo(
    val email: String,
    val plan: String,
    val subscriptionExpiresAt: Long?,
    val subscriptionActive: Boolean = subscriptionExpiresAt == null || subscriptionExpiresAt > System.currentTimeMillis(),
    val storageUsedBytes: Long,
    val storageLimitBytes: Long,
    val trafficUsedBytes: Long = 0L,
    val trafficLimitBytes: Long = DEFAULT_FREE_TRAFFIC_LIMIT_BYTES,
    val trafficWindowDays: Int = DEFAULT_TRAFFIC_WINDOW_DAYS,
    val devices: List<CloudDeviceInfo> = emptyList(),
    val pricing: Map<String, CloudPlanPricing> = emptyMap()
)

const val DEFAULT_FREE_STORAGE_LIMIT_BYTES = 5L * 1024L * 1024L
const val DEFAULT_FREE_TRAFFIC_LIMIT_BYTES = 50L * 1024L * 1024L
const val DEFAULT_TRAFFIC_WINDOW_DAYS = 30

fun buildSyncV2Url(baseUrl: String, sinceCursor: String, limit: Int = 500): String {
    val cleanBase = baseUrl.trim().trimEnd('/')
    val clampedLimit = limit.coerceIn(1, 500)
    val cleanCursor = sinceCursor.trim()
    return if (cleanCursor.isBlank()) {
        "$cleanBase/api/v2/sync?limit=$clampedLimit"
    } else {
        val sinceParam = cleanCursor.toLongOrNull()?.toString()
            ?: URLEncoder.encode(cleanCursor, "UTF-8")
        "$cleanBase/api/v2/sync?since=$sinceParam&limit=$clampedLimit"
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
    var serverMessage: String? = null
    var usedBytes: Long? = null
    var limitBytes: Long? = null
    var windowDays: Int? = null

    if (!responseBody.isNullOrBlank()) {
        runCatching {
            val root = JSONObject(responseBody)
            val detailObj = root.optJSONObject("detail")
            if (detailObj != null) {
                detailCode = detailObj.optString("code", "").lowercase()
                serverMessage = detailObj.optString("message", "").takeIf { it.isNotBlank() }
                if (detailObj.has("used_bytes")) usedBytes = detailObj.optLong("used_bytes")
                if (detailObj.has("limit_bytes")) limitBytes = detailObj.optLong("limit_bytes")
                if (detailObj.has("window_days")) windowDays = detailObj.optInt("window_days")
            } else {
                detailCode = root.optString("detail", root.optString("code", "")).lowercase()
            }
            if (serverMessage == null) {
                serverMessage = root.optString("message", "").takeIf { it.isNotBlank() }
            }
        }
    }

    val errorCode = when {
        httpCode == 413 || detailCode == "storage_limit_exceeded" -> CloudErrorCode.STORAGE_LIMIT_EXCEEDED
        detailCode == "traffic_limit_exceeded" -> CloudErrorCode.TRAFFIC_LIMIT_EXCEEDED
        httpCode == 402 || detailCode == "subscription_expired" -> CloudErrorCode.SUBSCRIPTION_EXPIRED
        httpCode == 401 || detailCode == "invalid_credentials" -> CloudErrorCode.INVALID_CREDENTIALS
        detailCode == "email_not_verified" -> CloudErrorCode.EMAIL_NOT_VERIFIED
        detailCode == "blocked" || detailCode == "account_blocked" -> CloudErrorCode.ACCOUNT_BLOCKED
        httpCode == 403 -> CloudErrorCode.ACCOUNT_BLOCKED
        detailCode == "weak_password" -> CloudErrorCode.WEAK_PASSWORD
        detailCode == "consent_required" -> CloudErrorCode.CONSENT_REQUIRED
        detailCode == "invalid_email" -> CloudErrorCode.INVALID_EMAIL
        detailCode == "invalid_or_expired_code" -> CloudErrorCode.INVALID_OR_EXPIRED_CODE
        detailCode == "already_verified" -> CloudErrorCode.ALREADY_VERIFIED
        httpCode == 409 || detailCode == "email_already_registered" -> CloudErrorCode.EMAIL_ALREADY_REGISTERED
        httpCode == 429 || detailCode == "code_cooldown" || detailCode == "rate_limit_exceeded" ->
            CloudErrorCode.TOO_MANY_REQUESTS
        detailCode == "billing_disabled" -> CloudErrorCode.BILLING_DISABLED
        httpCode == 503 || detailCode == "smtp_not_configured" || detailCode == "smtp_delivery_failed" ->
            CloudErrorCode.EMAIL_NOT_CONFIGURED
        detailCode == "device_not_found" -> CloudErrorCode.DEVICE_NOT_FOUND
        httpCode == 400 && (detailCode.contains("current") || detailCode.contains("revoke")) ->
            CloudErrorCode.CANNOT_REVOKE_CURRENT_DEVICE
        else -> CloudErrorCode.HTTP_ERROR
    }

    return CloudSyncException(
        code = errorCode,
        httpCode = httpCode,
        usedBytes = usedBytes,
        limitBytes = limitBytes,
        windowDays = windowDays,
        serverMessage = serverMessage,
        message = serverMessage ?: "HTTP $httpCode ($errorCode)"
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
    val subscriptionActive = if (accountJson.has("subscription_active") && !accountJson.isNull("subscription_active")) {
        accountJson.optBoolean("subscription_active", true)
    } else {
        expiresAt == null || expiresAt > System.currentTimeMillis()
    }
    val pricing = parsePricingMapJson(accountJson.optJSONObject("pricing"))
    return CloudAccountInfo(
        email = accountJson.optString("email", ""),
        plan = accountJson.optString("plan", "free").ifBlank { "free" }.lowercase(),
        subscriptionExpiresAt = expiresAt,
        subscriptionActive = subscriptionActive,
        storageUsedBytes = accountJson.optLong("storage_used_bytes", 0L),
        storageLimitBytes = accountJson.optLong("storage_limit_bytes", DEFAULT_FREE_STORAGE_LIMIT_BYTES),
        trafficUsedBytes = accountJson.optLong("traffic_used_bytes", 0L),
        trafficLimitBytes = accountJson.optLong("traffic_limit_bytes", DEFAULT_FREE_TRAFFIC_LIMIT_BYTES),
        trafficWindowDays = accountJson.optInt("traffic_window_days", DEFAULT_TRAFFIC_WINDOW_DAYS).coerceAtLeast(1),
        devices = devices,
        pricing = pricing
    )
}

fun parsePlanPricingJson(pricingJson: JSONObject?): CloudPlanPricing? {
    if (pricingJson == null) return null
    val monthKop = pricingJson.optLong("month", -1L)
    val yearKop = pricingJson.optLong("year", -1L)
    if (monthKop < 0L || yearKop < 0L) return null
    return CloudPlanPricing(monthKop = monthKop, yearKop = yearKop)
}

fun parsePricingMapJson(pricingRoot: JSONObject?): Map<String, CloudPlanPricing> {
    if (pricingRoot == null) return emptyMap()
    val result = linkedMapOf<String, CloudPlanPricing>()
    val keys = pricingRoot.keys()
    while (keys.hasNext()) {
        val planId = keys.next()
        val pricing = parsePlanPricingJson(pricingRoot.optJSONObject(planId)) ?: continue
        result[planId.lowercase()] = pricing
    }
    return result
}

fun parsePlansResponseJson(root: JSONObject): CloudPlansResponse {
    val plansObj = root.optJSONObject("plans") ?: return CloudPlansResponse(emptyMap())
    val plans = linkedMapOf<String, CloudPlanInfo>()
    val keys = plansObj.keys()
    while (keys.hasNext()) {
        val planId = keys.next()
        val obj = plansObj.optJSONObject(planId) ?: continue
        val normalizedId = planId.lowercase()
        plans[normalizedId] = CloudPlanInfo(
            id = normalizedId,
            storageLimitBytes = obj.optLong("storage_limit_bytes", DEFAULT_FREE_STORAGE_LIMIT_BYTES),
            trafficLimitBytes = obj.optLong("traffic_limit_bytes", DEFAULT_FREE_TRAFFIC_LIMIT_BYTES),
            pricing = parsePlanPricingJson(obj.optJSONObject("pricing"))
        )
    }
    return CloudPlansResponse(plans = plans)
}

fun parseBillingPaymentJson(root: JSONObject): CloudBillingPaymentResult {
    return CloudBillingPaymentResult(
        paymentId = root.getString("payment_id"),
        amountKop = root.getLong("amount_kop"),
        plan = root.getString("plan").lowercase(),
        period = root.getString("period").lowercase(),
        confirmationUrl = root.getString("confirmation_url")
    )
}

/** Formats kopecks as rubles for display, e.g. 10000 -> "100 ₽", 10050 -> "100.50 ₽". */
fun formatRubPrice(kopecks: Long): String {
    val safeKop = kopecks.coerceAtLeast(0L)
    val rubles = safeKop / 100L
    val remKop = safeKop % 100L
    return if (remKop == 0L) {
        "$rubles ₽"
    } else {
        "$rubles.${remKop.toString().padStart(2, '0')} ₽"
    }
}

/** Formats kopecks with an optional period suffix, e.g. 100000 + "/год" -> "1000 ₽/год". */
fun formatRubPeriodPrice(kopecks: Long, periodSuffix: String? = null): String {
    val base = formatRubPrice(kopecks)
    return if (periodSuffix.isNullOrBlank()) base else "$base$periodSuffix"
}
