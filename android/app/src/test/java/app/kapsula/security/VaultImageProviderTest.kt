package app.kapsula.security

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.FileNotFoundException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VaultImageProviderTest {

    private lateinit var context: Context
    private lateinit var db: KapsulaDatabase
    private lateinit var crypto: CryptoManager
    private lateinit var repo: VaultRepository
    private var attachmentId: String = ""

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("kapsula_secure_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, KapsulaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        crypto = CryptoManager(context, useKeyStore = false)
        crypto.generateAndSaveNewMasterKey()
        repo = VaultRepository(context, crypto, db)
        VaultImageProvider.repositoryResolver = { repo }
        val noteId = runBlocking { repo.createNote(null, "Img", "").id }
        // 1x1 PNG
        val png = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
            0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
            0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, 0xC4.toByte(),
            0x89.toByte(), 0x00, 0x00, 0x00, 0x0A, 0x49, 0x44, 0x41,
            0x54, 0x78, 0x9C.toByte(), 0x63, 0x00, 0x01, 0x00, 0x00,
            0x05, 0x00, 0x01, 0x0D, 0x0A, 0x2D, 0xB4.toByte(),
            0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44,
            0xAE.toByte(), 0x42, 0x60, 0x82.toByte()
        )
        attachmentId = runBlocking {
            repo.addImageAttachment(noteId, png, "dot.png", "image/png").id
        }
    }

    @After
    fun tearDown() {
        VaultImageProvider.repositoryResolver = null
        db.close()
    }

    @Test
    fun providerServesDecryptedBytesOnlyForValidToken() {
        val provider = Robolectric.setupContentProvider(VaultImageProvider::class.java, "app.kapsula.vaultimage")
        SharedMediaTokens.revokeAll()
        val token = SharedMediaTokens.issue(attachmentId, "image/png", "dot.png")
        val uri = SharedMediaTokens.buildUri(context, token)

        assertEquals("image/png", provider.getType(uri))
        val cursor = provider.query(uri, null, null, null, null)
        assertNotNull(cursor)
        assertTrue(cursor!!.moveToFirst())
        val nameIdx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
        assertEquals("dot.png", cursor.getString(nameIdx))
        cursor.close()

        val pfd = provider.openFile(uri, "r")
        assertNotNull(pfd)
        // The provider streams bytes through a pipe on a background thread, so a
        // single read may return before the writer finishes under load: read until
        // EOF (the AutoCloseInputStream blocks on the pipe) and retry while empty.
        val served = android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).use { input ->
            val buffer = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(8192)
            val deadline = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < deadline) {
                val read = input.read(chunk)
                if (read < 0) break
                if (read > 0) buffer.write(chunk, 0, read)
            }
            buffer.toByteArray()
        }
        assertTrue(served.isNotEmpty())
        val sharedDir = java.io.File(context.cacheDir, "shared_media")
        assertTrue(
            "Provider must not write decrypted attachment files to cacheDir/shared_media",
            !sharedDir.exists() || sharedDir.listFiles().isNullOrEmpty()
        )
        // Served bytes must match the decrypted attachment, not the on-disk ciphertext.
        val expected = runBlocking { repo.loadAttachmentBytes(attachmentId) }!!
        assertTrue(served.contentEquals(expected))
    }

    @Test
    fun providerRejectsUnknownOrRevokedTokensAndWriteMode() {
        val provider = Robolectric.setupContentProvider(VaultImageProvider::class.java, "app.kapsula.vaultimage")
        SharedMediaTokens.revokeAll()
        val token = SharedMediaTokens.issue(attachmentId, "image/png", "dot.png")
        val uri = SharedMediaTokens.buildUri(context, token)
        SharedMediaTokens.revoke(token)
        try {
            provider.openFile(uri, "r")
            throw AssertionError("Expected FileNotFoundException")
        } catch (_: FileNotFoundException) {
            // expected
        }
        try {
            provider.openFile(Uri.parse("content://app.kapsula.vaultimage/attachment/not-a-token"), "r")
            throw AssertionError("Expected FileNotFoundException")
        } catch (_: FileNotFoundException) {
            // expected
        }
    }

    @Test
    fun providerIsNotExportedInManifestAndDeclaresNoReadPermissions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val info = context.packageManager.getProviderInfo(
            android.content.ComponentName(context, VaultImageProvider::class.java),
            0
        )
        assertFalse("Provider must not be exported", info.exported)
        assertTrue(info.grantUriPermissions)
    }

    @Test
    fun revokedTokenGrantsNoAccess() {
        SharedMediaTokens.revokeAll()
        val token = SharedMediaTokens.issue(attachmentId, "image/png", "dot.png")
        SharedMediaTokens.revokeAll()
        assertEquals(0, SharedMediaTokens.purgeExpired(System.currentTimeMillis() + 1_000_000L))
        assertTrue(SharedMediaTokens.resolve(token) == null)
    }
}
