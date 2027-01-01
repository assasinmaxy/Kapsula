package app.kapsula.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class CloudSyncClientTest {

    private lateinit var context: Context
    private lateinit var db: KapsulaDatabase
    private lateinit var crypto: CryptoManager
    private lateinit var repo: VaultRepository
    private lateinit var server: FakeHttpServer

    @Volatile
    private var nextPushStatus = 200

    @Volatile
    private var nextPushErrorBody = ""

    private val seenAuthHeaders = CopyOnWriteArrayList<String?>()
    private val seenVaultHeaders = CopyOnWriteArrayList<String?>()
    private val uploadedAttachmentIds = CopyOnWriteArrayList<String>()
    private val seenPaths = CopyOnWriteArrayList<String>()
    private val pushedV2Attachments = CopyOnWriteArrayList<JSONObject>()
    private val pushedV1Attachments = CopyOnWriteArrayList<JSONObject>()
    private val v2PullAttachments = CopyOnWriteArrayList<JSONObject>()
    private val v1PullAttachments = CopyOnWriteArrayList<JSONObject>()

    @Volatile
    private var pullZeroCursorFirst = false

    @Volatile
    private var pushHadAttachmentBase64 = false

    /** Simulates the server plan list being upgraded after plans were cached. */
    @Volatile
    private var plansIncludePro = false

    /** Simulates /api/v2/account pricing that already contains the Pro plan. */
    @Volatile
    private var accountPricingIncludesPro = false

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("kapsula_secure_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, KapsulaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        crypto = CryptoManager(context, useKeyStore = false)
        crypto.generateAndSaveNewMasterKey()
        repo = VaultRepository(context, crypto, db)

        server = FakeHttpServer { req ->
            seenPaths.add("${req.method} ${req.path}")
            when {
                req.path == "/api/v2/auth/verify-email" && req.method == "POST" -> {
                    FakeResponse(200, """{"status":"verified","email":"user@example.com"}""".toByteArray())
                }

                req.path == "/api/v2/auth/resend-code" && req.method == "POST" -> {
                    FakeResponse(200, """{"status":"sent","email":"user@example.com"}""".toByteArray())
                }

                req.path == "/api/v2/auth/password-reset/request" && req.method == "POST" -> {
                    FakeResponse(200, """{"status":"ok"}""".toByteArray())
                }

                req.path == "/api/v2/auth/password-reset/confirm" && req.method == "POST" -> {
                    FakeResponse(200, """{"status":"password_updated"}""".toByteArray())
                }

                req.path == "/api/v2/auth/login" && req.method == "POST" -> {
                    val reqJson = runCatching { JSONObject(String(req.body, Charsets.UTF_8)) }.getOrNull()
                    val loginEmail = reqJson?.optString("email")?.takeIf { it.isNotBlank() } ?: "user@example.com"
                    FakeResponse(
                        200,
                        """
                        {
                          "token": "tok_256bit_secret",
                          "device_id": "dev_1",
                          "user_id": "usr_1",
                          "email": "$loginEmail",
                          "plan": "pro",
                          "subscription_expires_at": 1900000000000,
                          "storage_limit_bytes": 262144000
                        }
                        """.trimIndent().toByteArray()
                    )
                }

                req.path == "/api/v2/sync/push" && req.method == "POST" -> {
                    seenAuthHeaders.add(req.headers["authorization"])
                    seenVaultHeaders.add(req.headers["x-vault-id"])
                    if (nextPushStatus != 200) {
                        return@FakeHttpServer FakeResponse(nextPushStatus, nextPushErrorBody.toByteArray())
                    }
                    val reqJson = JSONObject(String(req.body, Charsets.UTF_8))
                    val notes = reqJson.optJSONArray("notes") ?: JSONArray()
                    val appliedNotes = JSONArray()
                    for (i in 0 until notes.length()) {
                        val n = notes.getJSONObject(i)
                        appliedNotes.put(JSONObject().put("id", n.getString("id")).put("version", n.getInt("version")))
                    }
                    val atts = reqJson.optJSONArray("attachments") ?: JSONArray()
                    val appliedAtts = JSONArray()
                    for (i in 0 until atts.length()) {
                        val a = atts.getJSONObject(i)
                        pushedV2Attachments.add(JSONObject(a.toString()))
                        if (a.has("encrypted_data_b64")) {
                            pushHadAttachmentBase64 = true
                        }
                        appliedAtts.put(a.getString("id"))
                    }
                    val resp = JSONObject()
                        .put("applied_folders", JSONArray())
                        .put("applied_notes", appliedNotes)
                        .put("applied_backups", JSONArray())
                        .put("applied_attachments", appliedAtts)
                        .toString()
                        .toByteArray()
                    FakeResponse(200, resp)
                }

                req.path.startsWith("/api/v2/attachments/") -> {
                    val id = req.path.substringAfterLast("/")
                    if (req.method == "PUT") {
                        uploadedAttachmentIds.add(id)
                        FakeResponse(200, """{"status":"ok"}""".toByteArray())
                    } else {
                        FakeResponse(404, ByteArray(0))
                    }
                }

                req.path == "/api/v2/sync" && req.method == "GET" -> {
                    val resp = (if (pullZeroCursorFirst && !req.query.contains("since=0") && !req.query.contains("since=2")) {
                        JSONObject()
                            .put("folders", JSONArray())
                            .put("notes", JSONArray())
                            .put("backups", JSONArray())
                            .put("attachments", JSONArray())
                            .put("next_cursor", 0)
                            .put("has_more", true)
                            .put("server_time", 1500L)
                            .toString()
                    } else if (!req.query.contains("since=2")) {
                        JSONObject()
                            .put("folders", JSONArray())
                            .put(
                                "notes",
                                JSONArray().put(
                                    JSONObject()
                                        .put("id", "remote_note_1")
                                        .put("folder_id", JSONObject.NULL)
                                        .put("encrypted_title", crypto.encrypt("Remote Title"))
                                        .put("encrypted_content", crypto.encrypt("Remote Body"))
                                        .put("created_at", 1000L)
                                        .put("updated_at", 2000L)
                                        .put("deleted", false)
                                        .put("version", 1)
                                )
                            )
                            .put("backups", JSONArray())
                            .put("attachments", JSONArray().apply { v2PullAttachments.forEach { put(it) } })
                            .put("next_cursor", 2)
                            .put("has_more", true)
                            .put("server_time", 2000L)
                            .toString()
                    } else {
                        JSONObject()
                            .put("folders", JSONArray())
                            .put("notes", JSONArray())
                            .put("backups", JSONArray())
                            .put("attachments", JSONArray())
                            .put("next_cursor", 5)
                            .put("has_more", false)
                            .put("server_time", 3000L)
                            .toString()
                    }).toByteArray()
                    FakeResponse(200, resp)
                }

                req.path == "/api/v2/plans" && req.method == "GET" -> {
                    val proEntry = if (plansIncludePro) {
                        ""","pro":{"storage_limit_bytes":300000000,"traffic_limit_bytes":3000000000,"pricing":{"month":25000,"year":250000}}"""
                    } else {
                        ""
                    }
                    FakeResponse(
                        200,
                        """{"plans":{"basic":{"storage_limit_bytes":1000,"traffic_limit_bytes":2000,"pricing":{"month":100,"year":1000}}$proEntry}}""".toByteArray()
                    )
                }

                req.path == "/api/v2/account" && req.method == "GET" -> {
                    val proPricing = if (accountPricingIncludesPro) {
                        ""","pro":{"month":25000,"year":250000}"""
                    } else {
                        ""
                    }
                    FakeResponse(
                        200,
                        """
                        {
                          "email": "user@example.com",
                          "plan": "free",
                          "subscription_expires_at": null,
                          "storage_used_bytes": 0,
                          "storage_limit_bytes": 5242880,
                          "pricing": {"basic":{"month":10000,"year":100000}$proPricing}
                        }
                        """.trimIndent().toByteArray()
                    )
                }

                req.path == "/api/v2/billing/payment" && req.method == "POST" -> {
                    if (nextPushStatus == 503) {
                         FakeResponse(503, """{"detail":{"code":"billing_disabled"}}""".toByteArray())
                    } else {
                         FakeResponse(200, """{"payment_id":"p1","amount_kop":100,"plan":"basic","period":"month","confirmation_url":"https://test.url"}""".toByteArray())
                    }
                }

                req.path == "/api/v1/sync/push" && req.method == "POST" -> {
                    val reqJson = JSONObject(String(req.body, Charsets.UTF_8))
                    val notes = reqJson.optJSONArray("notes") ?: JSONArray()
                    val appliedNotes = JSONArray()
                    for (i in 0 until notes.length()) {
                        val n = notes.getJSONObject(i)
                        appliedNotes.put(JSONObject().put("id", n.getString("id")).put("version", n.getInt("version")))
                    }
                    val atts = reqJson.optJSONArray("attachments") ?: JSONArray()
                    val appliedAtts = JSONArray()
                    for (i in 0 until atts.length()) {
                        val a = atts.getJSONObject(i)
                        pushedV1Attachments.add(JSONObject(a.toString()))
                        appliedAtts.put(a.getString("id"))
                    }
                    val resp = JSONObject()
                        .put("applied_folders", JSONArray())
                        .put("applied_notes", appliedNotes)
                        .put("applied_backups", JSONArray())
                        .put("applied_attachments", appliedAtts)
                        .toString()
                        .toByteArray()
                    FakeResponse(200, resp)
                }

                req.path == "/api/v1/sync" && req.method == "GET" -> {
                    val resp = JSONObject()
                        .put("folders", JSONArray())
                        .put("notes", JSONArray())
                        .put("backups", JSONArray())
                        .put("attachments", JSONArray().apply { v1PullAttachments.forEach { put(it) } })
                        .put("sync_cursor", 10L)
                        .put("server_time", 10L)
                        .toString()
                        .toByteArray()
                    FakeResponse(200, resp)
                }

                else -> FakeResponse(404, ByteArray(0))
            }
        }
        server.start()
        repo.testCloudBaseUrlOverride = "http://127.0.0.1:${server.port}"
    }

    @After
    fun tearDown() {
        server.stop()
        db.close()
    }

    @Test
    fun cloudLoginAndSyncV2PushesMetadataUploadsAttachmentsAndPullsPaginatedCursor() = runBlocking {
        val loginRes = repo.cloudLogin("user@example.com", "secret123")
        assertTrue(loginRes.isSuccess)
        val account = loginRes.getOrThrow()
        assertEquals("user@example.com", account.email)
        assertEquals("pro", account.plan)
        assertEquals(1900000000000L, account.subscriptionExpiresAt)
        assertEquals(262144000L, account.storageLimitBytes)
        assertEquals(true, crypto.cloudSyncEnabled)
        assertTrue(crypto.isCloudSyncConfigured())
        assertEquals("tok_256bit_secret", crypto.cloudDeviceToken)
        assertEquals("dev_1", crypto.cloudDeviceId)

        val note = repo.createNote(null, "Local Note", "Body")
        val att = repo.addAudioAttachment(note.id, byteArrayOf(1, 2, 3, 4), "voice.m4a", "audio/mp4")

        val syncRes = repo.syncNow()
        assertTrue(syncRes.isSuccess)
        assertFalse(pushHadAttachmentBase64)
        assertEquals(listOf(att.id), uploadedAttachmentIds.toList())
        assertTrue(seenAuthHeaders.all { it == "Bearer tok_256bit_secret" })
        assertTrue(seenVaultHeaders.all { it == crypto.getVaultId() })
        assertEquals("5", crypto.cloudCursor)
        assertEquals("Remote Title", repo.getNote("remote_note_1")?.title)
        assertTrue(db.dao().getDirtyNotes().isEmpty())
        assertTrue(db.dao().getDirtyAttachments().isEmpty())
        assertTrue(crypto.cloudLastSyncAt > 0L)
    }

    @Test
    fun cloudSyncUpdatesLastSyncAtAndClearCloudAuthResetsIt() = runBlocking {
        assertEquals(0L, crypto.cloudLastSyncAt)

        val loginRes = repo.cloudLogin("user@example.com", "secret123")
        assertTrue(loginRes.isSuccess)

        val syncRes = repo.syncNow()
        assertTrue(syncRes.isSuccess)
        val recordedSyncAt = crypto.cloudLastSyncAt
        assertTrue(recordedSyncAt > 0L)

        // Changing cloudCursor must not reset cloudLastSyncAt
        crypto.cloudCursor = "42"
        assertEquals(recordedSyncAt, crypto.cloudLastSyncAt)

        // Clearing cloud auth resets cloudLastSyncAt to 0
        crypto.clearCloudAuth()
        assertEquals(0L, crypto.cloudLastSyncAt)
    }

    @Test
    fun cloudVerifyCallsVerifyEmailThenLoginAndParsesFlatAccount() = runBlocking {
        val verifyRes = repo.cloudVerify("user@example.com", "123456", "secret123")
        assertTrue(verifyRes.isSuccess)
        val account = verifyRes.getOrThrow()
        assertEquals("user@example.com", account.email)
        assertEquals("pro", account.plan)
        assertEquals("tok_256bit_secret", crypto.cloudDeviceToken)
        assertEquals(
            listOf("POST /api/v2/auth/verify-email", "POST /api/v2/auth/login"),
            seenPaths.toList()
        )
    }

    @Test
    fun cloudSyncPullContinuesWhenNextCursorIsZeroAndHasMoreIsTrue() = runBlocking {
        repo.cloudLogin("user@example.com", "secret123")
        pullZeroCursorFirst = true
        val syncRes = repo.syncNow()
        assertTrue(syncRes.isSuccess)
        assertEquals("5", crypto.cloudCursor)
        assertEquals("Remote Title", repo.getNote("remote_note_1")?.title)
    }

    @Test
    fun cloudSyncPreservesDirtyFlagsOn413And402() = runBlocking {
        repo.cloudLogin("user@example.com", "secret123")
        repo.createNote(null, "Unsynced", "Keep dirty")

        nextPushStatus = 413
        nextPushErrorBody = """{"detail":{"code":"storage_limit_exceeded","used_bytes":100,"limit_bytes":100}}"""
        val res413 = repo.syncNow()
        assertTrue(res413.isFailure)
        val err413 = res413.exceptionOrNull() as CloudSyncException
        assertEquals(CloudErrorCode.STORAGE_LIMIT_EXCEEDED, err413.code)
        assertEquals(1, db.dao().getDirtyNotes().size)

        nextPushStatus = 402
        nextPushErrorBody = """{"detail":{"code":"subscription_expired"}}"""
        val res402 = repo.syncNow()
        assertTrue(res402.isFailure)
        val err402 = res402.exceptionOrNull() as CloudSyncException
        assertEquals(CloudErrorCode.SUBSCRIPTION_EXPIRED, err402.code)
        assertEquals(1, db.dao().getDirtyNotes().size)
    }

    @Test
    fun cloudLoginToDifferentAccountMarksAllDirtyAndPushesWhileSameAccountReloginDoesNot() = runBlocking {
        // 1. Login to account A, create note + attachment, sync (dirty cleared)
        assertTrue(repo.cloudLogin("accountA@example.com", "secret123").isSuccess)
        val note = repo.createNote(null, "Local Note", "Body")
        val att = repo.addAudioAttachment(note.id, byteArrayOf(1, 2, 3, 4), "voice.m4a", "audio/mp4")
        assertTrue(repo.syncNow().isSuccess)
        assertTrue(db.dao().getDirtyNotes().isEmpty())
        assertTrue(db.dao().getDirtyAttachments().isEmpty())
        assertEquals("5", crypto.cloudCursor)
        val pushCountAfterA = seenPaths.count { it == "POST /api/v2/sync/push" }
        assertEquals(1, pushCountAfterA)

        // 2. Logout and re-login to the SAME account A -> must NOT mark dirty or trigger extra push
        repo.cloudLogout()
        assertTrue(repo.cloudLogin("accountA@example.com", "secret123").isSuccess)
        assertTrue(db.dao().getDirtyNotes().isEmpty())
        assertTrue(db.dao().getDirtyAttachments().isEmpty())
        assertTrue(repo.syncNow().isSuccess)
        assertEquals(pushCountAfterA, seenPaths.count { it == "POST /api/v2/sync/push" })

        // 3. Logout and login to account B -> must mark all local notes/attachments dirty and reset cursor
        repo.cloudLogout()
        assertTrue(repo.cloudLogin("accountB@example.com", "secret123").isSuccess)
        assertEquals("", crypto.cloudCursor)
        val dirtyNoteIds = db.dao().getDirtyNotes().map { it.id }.toSet()
        val dirtyAttIds = db.dao().getDirtyAttachments().map { it.id }.toSet()
        assertTrue(dirtyNoteIds.contains(note.id))
        assertTrue(dirtyNoteIds.contains("remote_note_1"))
        assertTrue(dirtyAttIds.contains(att.id))

        // 4. Sync with account B pushes all local data
        assertTrue(repo.syncNow().isSuccess)
        assertEquals(pushCountAfterA + 1, seenPaths.count { it == "POST /api/v2/sync/push" })
        assertTrue(db.dao().getDirtyNotes().isEmpty())
        assertTrue(db.dao().getDirtyAttachments().isEmpty())
    }

    @Test
    fun cloudServerUrlPolicyRequiresHttpsAndRejectsHttpAndInvalidSchemes() {
        assertNull(repo.cloudServerUrlPolicyError("https://example.com:9443"))
        assertNull(repo.cloudServerUrlPolicyError("https://192.168.1.10:9443"))
        assertNotNull(repo.cloudServerUrlPolicyError("http://example.com:9443"))
        assertNotNull(repo.cloudServerUrlPolicyError("http://127.0.0.1:9443"))
        assertNotNull(repo.cloudServerUrlPolicyError("http://localhost:9443"))
        assertNotNull(repo.cloudServerUrlPolicyError("https://"))
        assertNotNull(repo.cloudServerUrlPolicyError(""))
        assertNotNull(repo.cloudServerUrlPolicyError("   "))
        assertNotNull(repo.cloudServerUrlPolicyError("ftp://example.com:9443"))
        assertNotNull(repo.serverUrlPolicyError("http://example.com:9443"))
        assertNotNull(repo.serverUrlPolicyError("http://127.0.0.1:9443"))
    }

    @Test
    fun httpClientDisablesRedirectsAndSslRedirects() {
        val client = VaultRepository.createHttpClient()
        assertFalse(client.followRedirects)
        assertFalse(client.followSslRedirects)
    }

    @Test
    fun syncV2EncryptsMimeTypeOnPushAndDecryptsEncryptedOrLegacyOnPull() = runBlocking {
        repo.cloudLogin("user@example.com", "secret123")
        val note = repo.createNote(null, "Note", "Body")
        val att = repo.addAudioAttachment(note.id, byteArrayOf(1, 2, 3, 4), "voice.m4a", "audio/mp4")

        // Also insert a dirty legacy attachment with plain mimeType in Room to verify push encrypts it
        db.dao().upsertAttachment(
            app.kapsula.data.db.AttachmentEntity(
                id = "legacy-dirty-v2",
                noteId = note.id,
                mimeType = "image/jpeg",
                encryptedFileName = crypto.encrypt("legacy.jpg"),
                createdAt = 1500L,
                deleted = false,
                dirty = true
            )
        )

        // Configure v2 pull to return one encrypted mime_type and one legacy plain mime_type
        v2PullAttachments.add(
            JSONObject()
                .put("id", "remote-enc-v2")
                .put("note_id", "remote_note_1")
                .put("mime_type", crypto.encrypt("image/png"))
                .put("encrypted_file_name", crypto.encrypt("enc.png"))
                .put("created_at", 1000L)
                .put("deleted", false)
        )
        v2PullAttachments.add(
            JSONObject()
                .put("id", "remote-legacy-v2")
                .put("note_id", "remote_note_1")
                .put("mime_type", "image/jpeg")
                .put("encrypted_file_name", crypto.encrypt("legacy_remote.jpg"))
                .put("created_at", 1100L)
                .put("deleted", false)
        )

        val res = repo.syncNow()
        assertTrue(res.isSuccess)

        // Push payload must have encrypted mime_type (never plain "audio/mp4" or "image/jpeg")
        val pushedById = pushedV2Attachments.associateBy { it.getString("id") }
        val pushedAudioMime = pushedById[att.id]!!.getString("mime_type")
        assertFalse(pushedAudioMime == "audio/mp4")
        assertEquals("audio/mp4", crypto.decrypt(pushedAudioMime))

        val pushedLegacyMime = pushedById["legacy-dirty-v2"]!!.getString("mime_type")
        assertFalse(pushedLegacyMime == "image/jpeg")
        assertEquals("image/jpeg", crypto.decrypt(pushedLegacyMime))

        // Pulled attachments are stored encrypted in Room and decrypted by getAttachmentsForNote
        val encRow = db.dao().getAttachmentById("remote-enc-v2")!!
        assertFalse(encRow.mimeType == "image/png")
        assertEquals("image/png", crypto.decrypt(encRow.mimeType))

        val legacyRow = db.dao().getAttachmentById("remote-legacy-v2")!!
        assertFalse(legacyRow.mimeType == "image/jpeg")
        assertEquals("image/jpeg", crypto.decrypt(legacyRow.mimeType))

        val pulled = repo.getAttachmentsForNote("remote_note_1").associateBy { it.id }
        assertEquals("image/png", pulled["remote-enc-v2"]?.mimeType)
        assertEquals("image/jpeg", pulled["remote-legacy-v2"]?.mimeType)
    }

    @Test
    fun cloudPlansAreCachedAndBillingDisabledIsMapped() = runBlocking {
        repo.cloudLogin("user@example.com", "secret123")
        seenPaths.clear()

        // 1. Fetch plans (success)
        val plans1 = repo.cloudGetPlans().getOrThrow()
        assertEquals(1, plans1.plans.size)
        assertEquals(1, seenPaths.count { it == "GET /api/v2/plans" })

        // 2. Fetch plans again (cached — no second network request)
        val plans2 = repo.cloudGetPlans().getOrThrow()
        assertEquals(plans1, plans2)
        assertEquals(1, seenPaths.count { it == "GET /api/v2/plans" })

        // 3. Create payment success
        val payment = repo.cloudCreatePayment("basic", CloudBillingPeriod.MONTH).getOrThrow()
        assertEquals("p1", payment.paymentId)
        assertEquals("https://test.url", payment.confirmationUrl)

        // 4. Create payment billing_disabled (503)
        nextPushStatus = 503
        val res = repo.cloudCreatePayment("basic", CloudBillingPeriod.MONTH)
        assertTrue(res.isFailure)
        assertEquals(CloudErrorCode.BILLING_DISABLED, (res.exceptionOrNull() as CloudSyncException).code)
    }

    @Test
    fun cloudAccountPricingForUncachedPlanInvalidatesCachedPlans() = runBlocking {
        repo.cloudLogin("user@example.com", "secret123")
        seenPaths.clear()

        // 1. Old server response: plans contain only basic; cached in memory.
        val oldPlans = repo.cloudGetPlans().getOrThrow()
        assertEquals(setOf("basic"), oldPlans.plans.keys)
        assertEquals(1, seenPaths.count { it == "GET /api/v2/plans" })

        // 2. Server upgraded: account now prices pro, plans list now includes pro.
        plansIncludePro = true
        accountPricingIncludesPro = true
        val account = repo.cloudGetAccount().getOrThrow()
        assertEquals(250000L, account.pricing["pro"]?.yearKop)

        // 3. The stale cache was dropped, so cloudGetPlans refetches and returns pro limits.
        val refreshed = repo.cloudGetPlans().getOrThrow()
        assertEquals(setOf("basic", "pro"), refreshed.plans.keys)
        assertEquals(2, seenPaths.count { it == "GET /api/v2/plans" })
        assertTrue(refreshed.plans["pro"]!!.storageLimitBytes > 0L)
        assertTrue(refreshed.plans["pro"]!!.trafficLimitBytes > 0L)

        // 4. forceRefresh always refetches even when the cache is current.
        repo.cloudGetPlans(forceRefresh = true).getOrThrow()
        assertEquals(3, seenPaths.count { it == "GET /api/v2/plans" })
    }

    @Test
    fun syncV1EncryptsMimeTypeOnPushAndDecryptsEncryptedOrLegacyOnPull() = runBlocking {

        crypto.selfHostedSyncEnabled = true
        crypto.cloudSyncEnabled = false
        crypto.syncEnabled = true
        crypto.serverUrl = "http://127.0.0.1:${server.port}"
        repo.testSelfHostedBaseUrlOverride = "http://127.0.0.1:${server.port}"

        val note = repo.createNote(null, "V1 Note", "Body")
        val att = repo.addImageAttachment(
            note.id,
            byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3),
            "photo.jpg",
            "image/jpeg"
        )

        v1PullAttachments.add(
            JSONObject()
                .put("id", "remote-enc-v1")
                .put("note_id", note.id)
                .put("mime_type", crypto.encrypt("audio/mp4"))
                .put("encrypted_file_name", crypto.encrypt("voice.m4a"))
                .put("encrypted_data_b64", "")
                .put("created_at", 2000L)
                .put("deleted", false)
        )
        v1PullAttachments.add(
            JSONObject()
                .put("id", "remote-legacy-v1")
                .put("note_id", note.id)
                .put("mime_type", "image/webp")
                .put("encrypted_file_name", crypto.encrypt("pic.webp"))
                .put("encrypted_data_b64", "")
                .put("created_at", 2100L)
                .put("deleted", false)
        )

        val res = repo.syncNow()
        assertTrue(res.isSuccess)

        val pushedById = pushedV1Attachments.associateBy { it.getString("id") }
        val pushedMime = pushedById[att.id]!!.getString("mime_type")
        assertFalse(pushedMime == "image/jpeg")
        assertEquals("image/jpeg", crypto.decrypt(pushedMime))

        val encRow = db.dao().getAttachmentById("remote-enc-v1")!!
        assertFalse(encRow.mimeType == "audio/mp4")
        assertEquals("audio/mp4", crypto.decrypt(encRow.mimeType))

        val legacyRow = db.dao().getAttachmentById("remote-legacy-v1")!!
        assertFalse(legacyRow.mimeType == "image/webp")
        assertEquals("image/webp", crypto.decrypt(legacyRow.mimeType))

        val loaded = repo.getAttachmentsForNote(note.id).associateBy { it.id }
        assertEquals("image/jpeg", loaded[att.id]?.mimeType)
        assertEquals("audio/mp4", loaded["remote-enc-v1"]?.mimeType)
        assertEquals("image/webp", loaded["remote-legacy-v1"]?.mimeType)
    }

    private data class FakeRequest(
        val method: String,
        val path: String,
        val query: String,
        val headers: Map<String, String>,
        val body: ByteArray
    )

    private data class FakeResponse(
        val status: Int,
        val body: ByteArray
    )

    private class FakeHttpServer(
        private val handler: (FakeRequest) -> FakeResponse
    ) {
        private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val port: Int get() = socket.localPort

        @Volatile
        private var running = false
        private var acceptThread: Thread? = null

        fun start() {
            running = true
            acceptThread = thread(isDaemon = true) {
                while (running) {
                    val client = try {
                        socket.accept()
                    } catch (_: Throwable) {
                        break
                    }
                    thread(isDaemon = true) {
                        handleClient(client)
                    }
                }
            }
        }

        fun stop() {
            running = false
            runCatching { socket.close() }
        }

        private fun handleClient(client: Socket) {
            client.use { s ->
                val input = s.getInputStream()
                val headerText = readHeaderBlock(input) ?: return
                val lines = headerText.split("\r\n")
                if (lines.isEmpty()) return
                val parts = lines[0].split(" ")
                if (parts.size < 2) return
                val method = parts[0].uppercase()
                val fullTarget = parts[1]
                val path = fullTarget.substringBefore("?")
                val query = fullTarget.substringAfter("?", "")

                val headers = mutableMapOf<String, String>()
                for (i in 1 until lines.size) {
                    val line = lines[i]
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        val key = line.substring(0, colon).trim().lowercase()
                        val value = line.substring(colon + 1).trim()
                        headers[key] = value
                    }
                }

                val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
                val body = if (contentLength > 0) readExactBytes(input, contentLength) else ByteArray(0)

                val response = handler(FakeRequest(method, path, query, headers, body))
                val out = s.getOutputStream()
                val statusHeader = "HTTP/1.1 ${response.status} OK\r\n" +
                    "Content-Type: application/json\r\n" +
                    "Content-Length: ${response.body.size}\r\n" +
                    "Connection: close\r\n\r\n"
                out.write(statusHeader.toByteArray(Charsets.ISO_8859_1))
                out.write(response.body)
                out.flush()
            }
        }

        private fun readHeaderBlock(input: InputStream): String? {
            val buf = ByteArrayOutputStream()
            var state = 0
            while (true) {
                val b = input.read()
                if (b == -1) return null
                buf.write(b)
                state = when {
                    state == 0 && b == '\r'.code -> 1
                    state == 1 && b == '\n'.code -> 2
                    state == 2 && b == '\r'.code -> 3
                    state == 3 && b == '\n'.code -> break
                    b == '\r'.code -> 1
                    else -> 0
                }
            }
            return buf.toString(Charsets.ISO_8859_1.name())
        }

        private fun readExactBytes(input: InputStream, count: Int): ByteArray {
            val out = ByteArray(count)
            var offset = 0
            while (offset < count) {
                val read = input.read(out, offset, count - offset)
                if (read == -1) break
                offset += read
            }
            return if (offset == count) out else out.copyOf(offset)
        }
    }
}
