package app.kapsula.data.repo

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CloudBillingTest {

    @Test
    fun parsesPlansResponse() {
        val json = JSONObject("""
            {
              "plans": {
                "basic": {
                  "storage_limit_bytes": 1000,
                  "traffic_limit_bytes": 2000,
                  "pricing": {"month": 10000, "year": 100000}
                }
              }
            }
        """.trimIndent())
        val response = parsePlansResponseJson(json)
        assertEquals(1, response.plans.size)
        val basic = response.plans["basic"]!!
        assertEquals(1000L, basic.storageLimitBytes)
        assertEquals(2000L, basic.trafficLimitBytes)
        assertEquals(10000L, basic.pricing!!.monthKop)
        assertEquals(100000L, basic.pricing!!.yearKop)
    }

    @Test
    fun parsesBillingPaymentResponse() {
        val json = JSONObject("""
            {
              "payment_id": "pay_1",
              "amount_kop": 25000,
              "plan": "pro",
              "period": "month",
              "confirmation_url": "https://yookassa.ru/checkout"
            }
        """.trimIndent())
        val payment = parseBillingPaymentJson(json)
        assertEquals("pay_1", payment.paymentId)
        assertEquals(25000L, payment.amountKop)
        assertEquals("pro", payment.plan)
        assertEquals("month", payment.period)
        assertEquals("https://yookassa.ru/checkout", payment.confirmationUrl)
    }

    @Test
    fun formatsPrices() {
        assertEquals("100 ₽", formatRubPrice(10000))
        assertEquals("2500 ₽", formatRubPrice(250000))
        assertEquals("100.50 ₽", formatRubPrice(10050))
    }

    @Test
    fun formatsPeriodPrices() {
        assertEquals("100 ₽/мес", formatRubPeriodPrice(10000, "/мес"))
        assertEquals("2500 ₽/год", formatRubPeriodPrice(250000, "/год"))
    }

    @Test
    fun parsesAccountWithSubscriptionActiveAndPricing() {
        val json = JSONObject(
            """
            {
              "email": "user@example.com",
              "plan": "basic",
              "subscription_expires_at": 1900000000000,
              "subscription_active": false,
              "storage_used_bytes": 1000,
              "storage_limit_bytes": 10000,
              "pricing": {
                "basic": {"month": 10000, "year": 100000},
                "pro": {"month": 25000, "year": 250000}
              }
            }
            """.trimIndent()
        )
        val info = parseAccountInfoJson(json)
        assertEquals("basic", info.plan)
        assertEquals(1900000000000L, info.subscriptionExpiresAt)
        assertEquals(false, info.subscriptionActive)
        assertEquals(10000L, info.pricing["basic"]?.monthKop)
        assertEquals(250000L, info.pricing["pro"]?.yearKop)
    }

    @Test
    fun maps503BillingDisabled() {
        val err = parseCloudError(503, """{"detail":{"code":"billing_disabled"}}""")
        assertEquals(CloudErrorCode.BILLING_DISABLED, err.code)
        assertEquals(503, err.httpCode)
    }
}
