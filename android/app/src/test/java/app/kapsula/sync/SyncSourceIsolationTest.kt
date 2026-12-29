package app.kapsula.sync

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.SyncStatus
import app.kapsula.data.repo.VaultRepository
import app.kapsula.ui.SelfHostedSyncSettingsScreen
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
import org.junit.Rule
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
class SyncSourceIsolationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: KapsulaDatabase
    private lateinit var crypto: CryptoManager
    private lateinit var repo: VaultRepository
    private lateinit var selfHostedServer: FakeHttpServer
    private lateinit var cloudServer: FakeHttpServer

    @Volatile
    private var cloudHttpStatus = 500

    @Volatile
    private var cloudResponseBody = """{"detail":{"code":"internal_error"}}"""

    private val selfHostedPaths = CopyOnWriteArrayList<String>()
    private val cloudPaths = CopyOnWriteArrayList<String>()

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
        selfHostedPaths.clear()
        cloudPaths.clear()

        selfHostedServer = FakeHttpServer { req ->
            selfHostedPaths.add("${req.method} ${req.path}")
            when {
                req.path == "/api/v1/sync/push" && req.method == "POST" -> {
                    val reqJson = JSONObject(String(req.body, Charsets.UTF_8))
                    val notes = reqJson.optJSONArray("notes") ?: JSONArray()
                    val appliedNotes = JSONArray()
                    for (i in 0 until notes.length()) {
                        val n = notes.getJSONObject(i)
                        appliedNotes.put(
                            JSONObject()
                                .put("id", n.getString("id"))
                                .put("version", n.getInt("version"))
                        )
                    }
                    val resp = JSONObject()
                        .put("applied_folders", JSONArray())
                        .put("applied_notes", appliedNotes)
                        .put("applied_backups", JSONArray())
                        .put("applied_attachments", JSONArray())
                        .toString()
                        .toByteArray()
                    FakeResponse(200, resp)
                }

                req.path == "/api/v1/sync" && req.method == "GET" -> {
                    val resp = JSONObject()
                        .put("folders", JSONArray())
                        .put(
                            "notes",
                            JSONArray().put(
                                JSONObject()
                                    .put("id", "self_remote_note_1")
                                    .put("folder_id", JSONObject.NULL)
                                    .put("encrypted_title", crypto.encrypt("From My Server"))
                                    .put("encrypted_content", crypto.encrypt("Self-hosted body"))
                                    .put("created_at", 1000L)
                                    .put("updated_at", 2000L)
                                    .put("deleted", false)
                                    .put("version", 1)
                            )
                        )
                        .put("backups", JSONArray())
                        .put("attachments", JSONArray())
                        .put("sync_cursor", 42L)
                        .put("server_time", 42L)
                        .toString()
                        .toByteArray()
                    FakeResponse(200, resp)
                }

                else -> FakeResponse(404, ByteArray(0))
            }
        }
        selfHostedServer.start()

        cloudServer = FakeHttpServer { req ->
            cloudPaths.add("${req.method} ${req.path}")
            FakeResponse(cloudHttpStatus, cloudResponseBody.toByteArray())
        }
        cloudServer.start()

        repo.testSelfHostedBaseUrlOverride = "http://127.0.0.1:${selfHostedServer.port}"
        repo.testCloudBaseUrlOverride = "http://127.0.0.1:${cloudServer.port}"
    }

    @After
    fun tearDown() {
        selfHostedServer.stop()
        cloudServer.stop()
        db.close()
    }

    @Test
    fun cloud5xxAnd401And429DoNotBreakSelfHostedSyncOrWorkerBatch() = runBlocking {
        crypto.selfHostedSyncEnabled = true
        crypto.syncEnabled = true
        crypto.serverUrl = "https://self.example.com:8443"
        crypto.serverToken = "self-token"

        crypto.cloudSyncEnabled = true
        crypto.cloudDeviceToken = "stale-or-bad-cloud-token"
        crypto.cloudCursor = "999"

        val localNote = repo.createNote(null, "Local Note", "Must sync to my server")

        for ((status, body) in listOf(
            401 to """{"detail":{"code":"invalid_credentials"}}""",
            429 to """{"detail":{"code":"rate_limit_exceeded"}}""",
            503 to """{"detail":{"code":"internal_error"}}"""
        )) {
            cloudHttpStatus = status
            cloudResponseBody = body

            val batch = repo.syncNowForWorker()
            assertTrue("Self-hosted must succeed even when cloud returns $status", batch.selfHostedResult?.isSuccess == true)
            assertTrue("Cloud should report failure on $status", batch.cloudResult?.isFailure == true)
            assertTrue("Worker batch should record anySuccess=true so KEEP work is not wedged", batch.anySuccess)

            assertEquals(SyncStatus.Idle, repo.selfHostedSyncStatus.value)
            assertNull(repo.selfHostedLastSyncError.value)
            assertTrue(repo.cloudSyncStatus.value is SyncStatus.Error)
            assertNotNull(repo.cloudLastSyncError.value)
            assertTrue(crypto.selfHostedLastSuccessAt > 0L)
            assertEquals(0, crypto.selfHostedConsecutiveFailures)
            assertTrue(crypto.cloudConsecutiveFailures > 0)
        }

        // Verify note was pushed and remote self-hosted note was pulled
        assertTrue(db.dao().getDirtyNotes().isEmpty())
        assertEquals("Local Note", repo.getNote(localNote.id)?.title)
        assertEquals("From My Server", repo.getNote("self_remote_note_1")?.title)
        assertEquals(42L, crypto.lastSyncTime)
    }

    @Test
    fun syncSelfHostedNowSucceedsIndependentlyWhenCloudIsUnreachableOrMisconfigured() = runBlocking {
        // Point cloud at a closed port to simulate unreachable server / network error
        cloudServer.stop()

        crypto.cloudSyncEnabled = true
        crypto.cloudDeviceToken = "broken-cloud-token"
        crypto.selfHostedSyncEnabled = true
        crypto.syncEnabled = true
        crypto.serverUrl = "https://self.example.com:8443"

        // First trigger a failing cloud sync
        val cloudRes = repo.syncCloudNow()
        assertTrue(cloudRes.isFailure)
        assertTrue(repo.cloudSyncStatus.value is SyncStatus.Error)
        assertTrue(repo.syncStatus.value is SyncStatus.Error)

        // Now trigger dedicated self-hosted sync: must succeed without hitting cloud
        cloudPaths.clear()
        val note = repo.createNote(null, "Independent Note", "Body")
        val selfRes = repo.syncSelfHostedNow()
        assertTrue(selfRes.isSuccess)
        assertTrue("syncSelfHostedNow must not call cloud", cloudPaths.isEmpty())
        assertEquals(SyncStatus.Idle, repo.selfHostedSyncStatus.value)
        assertNull(repo.selfHostedLastSyncError.value)
        assertEquals("Independent Note", repo.getNote(note.id)?.title)
        assertEquals("From My Server", repo.getNote("self_remote_note_1")?.title)
    }

    @Test
    fun disablingOrLoggingOutBrokenCloudClearsStaleSyncErrorForSelfHosted() = runBlocking {
        crypto.cloudSyncEnabled = true
        crypto.cloudDeviceToken = "broken-token"
        crypto.selfHostedSyncEnabled = true
        crypto.syncEnabled = true
        crypto.serverUrl = "https://self.example.com:8443"

        cloudHttpStatus = 401
        val res = repo.syncNow()
        assertTrue(res.isFailure)
        assertTrue(repo.syncStatus.value is SyncStatus.Error)
        assertNotNull(repo.lastSyncError.value)

        // Switching off broken cloud (logout or toggle off) clears the stale error immediately
        repo.cloudLogout()
        crypto.cloudSyncEnabled = false
        repo.clearCloudSyncStatus()

        assertEquals(SyncStatus.Idle, repo.cloudSyncStatus.value)
        assertEquals(SyncStatus.Idle, repo.selfHostedSyncStatus.value)
        assertEquals(SyncStatus.Idle, repo.syncStatus.value)
        assertNull(repo.lastSyncError.value)

        // Self-hosted sync now succeeds cleanly with Result.success
        val selfOnly = repo.syncNow()
        assertTrue(selfOnly.isSuccess)
        assertEquals(SyncStatus.Idle, repo.syncStatus.value)
        assertNull(repo.lastSyncError.value)
    }

    @Test
    fun selfHostedSettingsScreenDoesNotDisplayCloudSyncError() = runBlocking {
        crypto.cloudSyncEnabled = true
        crypto.cloudDeviceToken = "broken-token"
        crypto.selfHostedSyncEnabled = true
        crypto.syncEnabled = true
        crypto.serverUrl = "https://self.example.com:8443"

        cloudHttpStatus = 500
        repo.syncNow()

        // Cloud failed while self-hosted succeeded
        assertTrue(repo.cloudSyncStatus.value is SyncStatus.Error)
        assertEquals(SyncStatus.Idle, repo.selfHostedSyncStatus.value)

        composeRule.setContent {
            MaterialTheme {
                SelfHostedSyncSettingsScreen(
                    crypto = crypto,
                    repo = repo,
                    scope = rememberCoroutineScope(),
                    selfHostedSyncEnabled = true,
                    onSelfHostedSyncEnabledChange = {},
                    syncEnabled = true,
                    onSyncEnabledChange = {},
                    serverHost = "self.example.com",
                    onServerHostChange = {},
                    serverPort = "8443",
                    onServerPortChange = {},
                    serverToken = "",
                    onServerTokenChange = {},
                    connectionStatus = null,
                    onConnectionStatusChange = {},
                    busy = false,
                    onBusyChange = {},
                    onLaunchSaveEncryptedDb = {}
                )
            }
        }

        // Self-hosted screen must NOT show cloud's "Sync failed, retrying later" error
        composeRule.onNodeWithText("Sync failed, retrying later").assertDoesNotExist()
        assertFalse(repo.selfHostedSyncStatus.value is SyncStatus.Error)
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
