package app.kapsula.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.R
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.ConnectException
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class ConnectionErrorFormattingTest {

    private lateinit var context: Context
    private lateinit var db: KapsulaDatabase
    private lateinit var crypto: CryptoManager
    private lateinit var repo: VaultRepository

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
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun formatHttpErrorReturnsFriendlyMessagesForKnownCodes() {
        assertEquals(context.getString(R.string.err_server_http_401), repo.formatHttpError(401))
        assertEquals(context.getString(R.string.err_server_http_403), repo.formatHttpError(403))
        assertEquals(context.getString(R.string.err_server_http_404), repo.formatHttpError(404))
        assertEquals(context.getString(R.string.err_server_http_429), repo.formatHttpError(429))
        assertEquals(context.getString(R.string.err_server_http_5xx, 500), repo.formatHttpError(500))
        assertEquals(context.getString(R.string.err_server_http_5xx, 503), repo.formatHttpError(503))
        assertEquals(context.getString(R.string.err_server_http, 418), repo.formatHttpError(418))
    }

    @Test
    fun formatConnectionErrorMapsNetworkAndTlsExceptionsWithoutLeakingRawDetails() {
        val tlsMsg = repo.formatConnectionError(
            SSLException("Read error: ssl=0xb400007a12345678: Failure in SSL library, boringssl")
        )
        assertEquals(context.getString(R.string.err_conn_tls), tlsMsg)
        assertFalse(tlsMsg.contains("ssl=0x"))
        assertFalse(tlsMsg.contains("boringssl", ignoreCase = true))

        val handshakeMsg = repo.formatConnectionError(
            SSLHandshakeException("javax.net.ssl.SSLHandshakeException: Chain validation failed")
        )
        assertEquals(context.getString(R.string.err_conn_tls), handshakeMsg)

        val wrappedTlsMsg = repo.formatConnectionError(
            RuntimeException("outer", SSLException("ssl=0xb4000"))
        )
        assertEquals(context.getString(R.string.err_conn_tls), wrappedTlsMsg)

        val unknownHostMsg = repo.formatConnectionError(
            UnknownHostException("Unable to resolve host \"example.com\": No address associated with hostname")
        )
        assertEquals(context.getString(R.string.err_conn_unknown_host), unknownHostMsg)

        val timeoutMsg = repo.formatConnectionError(
            SocketTimeoutException("failed to connect to example.com/93.184.216.34 (port 9443) after 15000ms")
        )
        assertEquals(context.getString(R.string.err_conn_timeout), timeoutMsg)

        val connectMsg = repo.formatConnectionError(
            ConnectException("Failed to connect to /127.0.0.1:9443")
        )
        assertEquals(context.getString(R.string.err_conn_refused), connectMsg)

        val genericIoMsg = repo.formatConnectionError(
            IOException("ssl=0xb400007a99999999 boringssl unexpected EOF")
        )
        assertEquals(context.getString(R.string.err_conn_network), genericIoMsg)
        assertFalse(genericIoMsg.contains("ssl=0x"))
        assertFalse(genericIoMsg.contains("boringssl", ignoreCase = true))
    }

    @Test
    @Config(sdk = [34], qualifiers = "ru")
    fun russianLocaleMapsHttpAndConnectionErrors() {
        assertEquals(context.getString(R.string.err_server_http_401), repo.formatHttpError(401))
        assertEquals(context.getString(R.string.err_server_http_403), repo.formatHttpError(403))
        assertEquals(context.getString(R.string.err_server_http_404), repo.formatHttpError(404))
        assertEquals(context.getString(R.string.err_server_http_5xx, 500), repo.formatHttpError(500))

        assertEquals(
            context.getString(R.string.err_conn_tls),
            repo.formatConnectionError(SSLException("ssl=0xb4000"))
        )
        assertEquals(
            context.getString(R.string.err_conn_unknown_host),
            repo.formatConnectionError(UnknownHostException("example.com"))
        )
        assertEquals(
            context.getString(R.string.err_conn_timeout),
            repo.formatConnectionError(SocketTimeoutException("timeout"))
        )
        assertEquals(
            context.getString(R.string.err_conn_refused),
            repo.formatConnectionError(ConnectException("refused"))
        )
    }

    @Test
    fun testConnectionAndDownloadReturnFriendlyMessageOnClosedPort() = runBlocking {
        val closedPort = ServerSocket(0).use { it.localPort }

        val testResult = repo.testConnection("127.0.0.1:$closedPort", "")
        assertTrue(testResult.isFailure)
        assertEquals(
            context.getString(R.string.err_conn_refused),
            testResult.exceptionOrNull()?.message
        )

        val downloadResult = repo.downloadEncryptedDbFromServer("127.0.0.1:$closedPort", "")
        assertTrue(downloadResult.isFailure)
        assertEquals(
            context.getString(R.string.err_conn_refused),
            downloadResult.exceptionOrNull()?.message
        )
    }
}
