package app.kapsula.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class PushTokenManagerTest {

    private lateinit var context: Context
    private lateinit var db: KapsulaDatabase
    private lateinit var crypto: CryptoManager
    private lateinit var repo: VaultRepository
    private lateinit var server: FakeHttpServer

    private val recordedRequests = CopyOnWriteArrayList<FakeRequest>()

    @Volatile
    private var nextStatus = 200

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("kapsula_secure_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("kapsula_push_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, KapsulaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        crypto = CryptoManager(context, useKeyStore = false)
        crypto.generateAndSaveNewMasterKey()
        repo = VaultRepository(context, crypto, db)
        nextStatus = 200
        recordedRequests.clear()

        server = FakeHttpServer { req ->
            recordedRequests.add(req)
            FakeResponse(nextStatus, """{"status":"ok"}""".toByteArray())
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.stop()
    }

    @Test
    fun handleRemoteMessageDataTriggersSyncForSyncChanged() {
        var enqueueCount = 0
        val handled = PushTokenManager.handleRemoteMessageData(
            context = context,
            data = mapOf("type" to "sync_changed", "vault_id" to "v1"),
            enqueueSync = { enqueueCount += 1 }
        )
        assertTrue(handled)
        assertEquals(1, enqueueCount)
    }

    @Test
    fun handleRemoteMessageDataIgnoresEmptyOrUnrelatedMessages() {
        var enqueueCount = 0
        assertFalse(
            PushTokenManager.handleRemoteMessageData(
                context = context,
                data = emptyMap(),
                enqueueSync = { enqueueCount += 1 }
            )
        )
        assertFalse(
            PushTokenManager.handleRemoteMessageData(
                context = context,
                data = mapOf("type" to "other", "vault_id" to "v1"),
                enqueueSync = { enqueueCount += 1 }
            )
        )
        assertEquals(0, enqueueCount)
    }

    @Test
    fun isFcmConfiguredReturnsFalseWithoutGoogleServicesResources() {
        assertFalse(PushTokenManager.isFcmConfigured(context))
    }

    @Test
    fun registerAndUnregisterPushTokenSelfHostedV1() = runBlocking {
        crypto.selfHostedSyncEnabled = true
        crypto.cloudSyncEnabled = false
        crypto.syncEnabled = true
        crypto.serverUrl = "https://self.example.com"
        crypto.serverToken = "srv_secret_token"
        repo.testSelfHostedBaseUrlOverride = "http://127.0.0.1:${server.port}"

        val regResult = repo.registerPushToken("fcm-token-123")
        assertTrue(regResult.isSuccess)

        val unregResult = repo.unregisterPushToken("fcm-token-123")
        assertTrue(unregResult.isSuccess)

        assertEquals(2, recordedRequests.size)
        val regReq = recordedRequests[0]
        assertEquals("POST", regReq.method)
        assertEquals("/api/v1/push/register", regReq.path)
        assertEquals(crypto.getVaultId(), regReq.headers["x-vault-id"])
        assertEquals("Bearer srv_secret_token", regReq.headers["authorization"])
        assertEquals("fcm-token-123", JSONObject(String(regReq.body, Charsets.UTF_8)).getString("token"))

        val unregReq = recordedRequests[1]
        assertEquals("POST", unregReq.method)
        assertEquals("/api/v1/push/unregister", unregReq.path)
        assertEquals(crypto.getVaultId(), unregReq.headers["x-vault-id"])
        assertEquals("Bearer srv_secret_token", unregReq.headers["authorization"])
        assertEquals("fcm-token-123", JSONObject(String(unregReq.body, Charsets.UTF_8)).getString("token"))
    }

    @Test
    fun registerPushTokenSelfHostedV1OmitsAuthHeaderWhenTokenBlank() = runBlocking {
        crypto.selfHostedSyncEnabled = true
        crypto.cloudSyncEnabled = false
        crypto.syncEnabled = true
        crypto.serverUrl = "https://self.example.com"
        crypto.serverToken = ""
        repo.testSelfHostedBaseUrlOverride = "http://127.0.0.1:${server.port}"

        val result = repo.registerPushToken("fcm-token-noauth")
        assertTrue(result.isSuccess)
        assertEquals(1, recordedRequests.size)
        assertNull(recordedRequests[0].headers["authorization"])
        assertEquals(crypto.getVaultId(), recordedRequests[0].headers["x-vault-id"])
    }

    @Test
    fun registerAndUnregisterPushTokenCloudV2() = runBlocking {
        crypto.selfHostedSyncEnabled = false
        crypto.cloudSyncEnabled = true
        repo.testCloudBaseUrlOverride = "http://127.0.0.1:${server.port}"
        crypto.cloudDeviceToken = "cloud_dev_tok_999"

        val regResult = repo.registerPushToken("fcm-cloud-token")
        assertTrue(regResult.isSuccess)

        val unregResult = repo.unregisterPushToken("fcm-cloud-token")
        assertTrue(unregResult.isSuccess)

        assertEquals(2, recordedRequests.size)
        val regReq = recordedRequests[0]
        assertEquals("POST", regReq.method)
        assertEquals("/api/v2/push/register", regReq.path)
        assertEquals(crypto.getVaultId(), regReq.headers["x-vault-id"])
        assertEquals("Bearer cloud_dev_tok_999", regReq.headers["authorization"])
        assertEquals("fcm-cloud-token", JSONObject(String(regReq.body, Charsets.UTF_8)).getString("token"))

        val unregReq = recordedRequests[1]
        assertEquals("POST", unregReq.method)
        assertEquals("/api/v2/push/unregister", unregReq.path)
        assertEquals(crypto.getVaultId(), unregReq.headers["x-vault-id"])
        assertEquals("Bearer cloud_dev_tok_999", unregReq.headers["authorization"])
        assertEquals("fcm-cloud-token", JSONObject(String(unregReq.body, Charsets.UTF_8)).getString("token"))
    }

    @Test
    fun registerPushTokenRejectsBlankAndHttpError() = runBlocking {
        crypto.selfHostedSyncEnabled = true
        crypto.cloudSyncEnabled = false
        crypto.syncEnabled = true
        crypto.serverUrl = "https://self.example.com"
        repo.testSelfHostedBaseUrlOverride = "http://127.0.0.1:${server.port}"

        assertTrue(repo.registerPushToken("   ").isFailure)
        assertEquals(0, recordedRequests.size)

        nextStatus = 500
        assertTrue(repo.registerPushToken("fcm-err-token").isFailure)
        assertEquals(1, recordedRequests.size)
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
