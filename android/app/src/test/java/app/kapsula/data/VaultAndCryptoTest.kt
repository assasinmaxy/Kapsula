package app.kapsula.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.crypto.OpenSslCrypto
import app.kapsula.data.db.FolderEntity
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.db.NoteEntity
import app.kapsula.data.repo.LimitExceededException
import app.kapsula.data.repo.VaultRepository
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VaultAndCryptoTest {

    private lateinit var context: Context
    private lateinit var db: KapsulaDatabase
    private lateinit var crypto: CryptoManager
    private lateinit var repo: VaultRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("kapsula_secure_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        File(context.filesDir, "attachments").deleteRecursively()
        db = Room.inMemoryDatabaseBuilder(context, KapsulaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        crypto = CryptoManager(context, useKeyStore = false)
        repo = VaultRepository(context, crypto, db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun cryptoEncryptDecryptKeyExportImportAndPinWithLockout() {
        val exported = crypto.generateAndSaveNewMasterKey()
        assertTrue(exported.startsWith("KAPSULA-1-"))
        assertTrue(crypto.getVaultId().length >= 32)

        val cipher = crypto.encrypt("Secret note text / Секретный текст")
        assertNotEquals("Secret note text / Секретный текст", cipher)
        assertEquals("Secret note text / Секретный текст", crypto.decrypt(cipher))

        crypto.setPin("1234")
        assertTrue(crypto.verifyPin("1234"))
        assertFalse(crypto.verifyPin("0000"))

        // 5 consecutive failed attempts trigger temporary lockout
        val baseTime = 1_700_000_000_000L
        repeat(4) {
            assertFalse(crypto.verifyPin("9999", nowMs = baseTime))
        }
        assertTrue(crypto.getPinLockoutRemainingSeconds(nowMs = baseTime) > 0L)
        assertFalse(crypto.verifyPin("1234", nowMs = baseTime + 5_000L))
        // After lockout window expires, correct PIN works again
        assertTrue(crypto.verifyPin("1234", nowMs = baseTime + 35_000L))

        crypto.serverUrl = "192.168.1.10:8080/"
        assertEquals("http://192.168.1.10:8080", crypto.serverUrl)
    }

    @Test
    fun openSslCryptoIsInteroperableWithSystemOpenSslCli() {
        val password = "Strong!Vault#Password2026"
        val secretText = "Kapsula OpenSSL interoperability check — проверка UTF-8!"

        // 1. Encrypt in Kotlin, decrypt with real `openssl` CLI
        val encryptedBytes = OpenSslCrypto.encryptBytes(secretText.toByteArray(Charsets.UTF_8), password)
        assertEquals("Salted__", String(encryptedBytes.copyOfRange(0, 8), Charsets.US_ASCII))

        val encFile = File.createTempFile("kapsula_enc_", ".bin")
        val decFile = File.createTempFile("kapsula_dec_", ".txt")
        try {
            encFile.writeBytes(encryptedBytes)
            val proc = ProcessBuilder(
                "openssl", "enc", "-d",
                "-aes-256-cbc", "-pbkdf2", "-iter", OpenSslCrypto.DEFAULT_ITERATIONS.toString(),
                "-md", "sha256",
                "-pass", "pass:$password",
                "-in", encFile.absolutePath,
                "-out", decFile.absolutePath
            ).redirectErrorStream(true).start()
            val cliOutput = proc.inputStream.bufferedReader().readText()
            assertEquals("openssl decrypt failed: $cliOutput", 0, proc.waitFor())
            assertEquals(secretText, decFile.readText(Charsets.UTF_8))

            // 2. Encrypt with real `openssl` CLI, decrypt in Kotlin
            val plainFile = File.createTempFile("kapsula_plain_", ".txt")
            val cliEncFile = File.createTempFile("kapsula_cli_enc_", ".bin")
            try {
                plainFile.writeText(secretText, Charsets.UTF_8)
                val encProc = ProcessBuilder(
                    "openssl", "enc",
                    "-aes-256-cbc", "-pbkdf2", "-iter", OpenSslCrypto.DEFAULT_ITERATIONS.toString(),
                    "-md", "sha256", "-salt",
                    "-pass", "pass:$password",
                    "-in", plainFile.absolutePath,
                    "-out", cliEncFile.absolutePath
                ).redirectErrorStream(true).start()
                val encOut = encProc.inputStream.bufferedReader().readText()
                assertEquals("openssl encrypt failed: $encOut", 0, encProc.waitFor())

                val decryptedInKotlin = OpenSslCrypto.decryptBytes(cliEncFile.readBytes(), password)
                assertEquals(secretText, String(decryptedInKotlin, Charsets.UTF_8))
            } finally {
                plainFile.delete()
                cliEncFile.delete()
            }
        } finally {
            encFile.delete()
            decFile.delete()
        }
    }

    @Test
    fun vaultRecoveryByPlaintextKeyDecryptsAllDataOnNewDevice() = runTest {
        val exportedKey = crypto.generateAndSaveNewMasterKey()
        val originalVaultId = crypto.getVaultId()

        val folder = repo.createFolder(null, "Work")
        val note = repo.createNote(folder.id, "Roadmap", "| Task | Status |\n| --- | --- |\n| Sync | Done |")

        // Snapshot raw encrypted rows as they would arrive from sync server
        val rawFolders: List<FolderEntity> = db.dao().getAllActiveFolders()
        val rawNotes: List<NoteEntity> = db.dao().getAllActiveNotes()
        assertFalse(rawNotes.first().encryptedContent.contains("Roadmap"))

        // Simulate a completely wiped new device
        context.getSharedPreferences("kapsula_secure_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        val db2 = Room.inMemoryDatabaseBuilder(context, KapsulaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val crypto2 = CryptoManager(context, useKeyStore = false)
            assertTrue(crypto2.importMasterKey(exportedKey))
            assertEquals(originalVaultId, crypto2.getVaultId())

            db2.dao().upsertFolders(rawFolders)
            db2.dao().upsertNotes(rawNotes)

            val repo2 = VaultRepository(context, crypto2, db2)
            val restoredFolder = repo2.getFolder(folder.id)
            val restoredNote = repo2.getNote(note.id)

            assertNotNull(restoredFolder)
            assertEquals("Work", restoredFolder!!.name)
            assertNotNull(restoredNote)
            assertEquals("Roadmap", restoredNote!!.title)
            assertTrue(restoredNote.content.contains("| Sync | Done |"))
        } finally {
            db2.close()
        }
    }

    @Test
    fun vaultRecoveryByPasswordProtectedKeyRejectsWrongPasswordAndSucceedsWithCorrect() = runTest {
        val password = "MyVaultPassword#99"
        crypto.generateAndSaveNewMasterKey()
        crypto.setVaultPassword(password)
        val originalVaultId = crypto.getVaultId()

        val note = repo.createNote(null, "Private Diary", "Protected with AES-256 + OpenSSL password")
        val rawNotes = db.dao().getAllActiveNotes()

        val protectedKeyToken = crypto.exportPasswordProtectedKey(password)
        assertNotNull(protectedKeyToken)
        assertTrue(protectedKeyToken!!.startsWith(OpenSslCrypto.ENCRYPTED_KEY_PREFIX))

        val backupFileContent = crypto.buildKeyBackupFileContent(password)
        assertNotNull(backupFileContent)
        assertTrue(backupFileContent!!.contains("U2FsdGVkX1"))

        // Wipe device and test recovery failures + success
        context.getSharedPreferences("kapsula_secure_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        val db2 = Room.inMemoryDatabaseBuilder(context, KapsulaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val crypto2 = CryptoManager(context, useKeyStore = false)
            // Missing password must fail
            assertFalse(crypto2.importMasterKey(protectedKeyToken, password = null))
            // Wrong password must fail
            assertFalse(crypto2.importMasterKey(protectedKeyToken, password = "wrong-password"))
            // Full backup file content with comments + correct password must succeed
            assertTrue(crypto2.importMasterKey(backupFileContent, password = password))
            assertEquals(originalVaultId, crypto2.getVaultId())
            assertEquals(password, crypto2.getVaultPassword())

            db2.dao().upsertNotes(rawNotes)
            val repo2 = VaultRepository(context, crypto2, db2)
            val restored = repo2.getNote(note.id)
            assertNotNull(restored)
            assertEquals("Private Diary", restored!!.title)
            assertEquals("Protected with AES-256 + OpenSSL password", restored.content)
        } finally {
            db2.close()
        }
    }

    @Test
    fun encryptedDatabaseSnapshotCanBeDecryptedWithoutAppUsingOpenSsl() = runTest {
        val password = "OfflineDecryptPassword!2026"
        val masterKey = crypto.generateAndSaveNewMasterKey()

        // Without a vault password, building the snapshot must fail (cannot fall back to key-only)
        assertFalse(crypto.hasVaultPassword())
        assertNull(crypto.getRequiredVaultPassword())
        val noPassErr = runCatching { repo.buildOpenSslEncryptedSnapshot() }.exceptionOrNull()
        assertNotNull("Snapshot without password must fail", noPassErr)

        assertFalse(crypto.isValidVaultPassword("12345"))
        assertTrue(crypto.isValidVaultPassword(password))
        crypto.setVaultPassword(password)

        val folder = repo.createFolder(null, "Finance")
        val note = repo.createNote(folder.id, "Budget", "| Item | Cost |\n| --- | --- |\n| Server | 10 |")
        repo.createBackupSnapshotIfNeeded(note.id)
        repo.updateNote(note.id, "Budget", "| Item | Cost |\n| --- | --- |\n| Server | 12 |")
        val fakeImage = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4)
        val att = repo.addImageAttachment(note.id, fakeImage, "receipt.png", "image/png")

        val snapshotBytes = repo.buildOpenSslEncryptedSnapshot()
        // Ciphertext must not contain plaintext note content
        assertFalse(String(snapshotBytes, Charsets.ISO_8859_1).contains("Finance"))
        assertFalse(String(snapshotBytes, Charsets.ISO_8859_1).contains("Budget"))

        // Verify backup key file can also be decrypted via system OpenSSL to recover masterKey
        val keyBackupContent = crypto.buildKeyBackupFileContent(password)!!
        val encKeyB64 = keyBackupContent.lineSequence().first { it.startsWith("U2FsdGVkX1") }

        val encFile = File.createTempFile("kapsula_db_", ".enc")
        val innerFile = File.createTempFile("kapsula_db_inner_", ".enc")
        val jsonFile = File.createTempFile("kapsula_db_", ".json")
        val wrongOut = File.createTempFile("kapsula_wrong_", ".bin")
        val encKeyBin = File.createTempFile("kapsula_key_", ".bin")
        val decKeyTxt = File.createTempFile("kapsula_key_", ".txt")
        try {
            encFile.writeBytes(snapshotBytes)
            encKeyBin.writeBytes(android.util.Base64.decode(encKeyB64, android.util.Base64.DEFAULT))

            // 0. Decrypt key file with OpenSSL CLI using password
            val keyProc = ProcessBuilder(
                "openssl", "enc", "-d",
                "-aes-256-cbc", "-pbkdf2", "-iter", OpenSslCrypto.DEFAULT_ITERATIONS.toString(),
                "-md", "sha256",
                "-pass", "pass:$password",
                "-in", encKeyBin.absolutePath,
                "-out", decKeyTxt.absolutePath
            ).redirectErrorStream(true).start()
            val keyOut = keyProc.inputStream.bufferedReader().readText()
            assertEquals("openssl decrypt key file failed: $keyOut", 0, keyProc.waitFor())
            val recoveredMasterKey = decKeyTxt.readText(Charsets.UTF_8).trim()
            assertEquals(masterKey, recoveredMasterKey)

            // 1. Attempting to decrypt the archive with ONLY the master key (without password) MUST FAIL
            val keyOnlyProc = ProcessBuilder(
                "openssl", "enc", "-d",
                "-aes-256-cbc", "-pbkdf2", "-iter", OpenSslCrypto.DEFAULT_ITERATIONS.toString(),
                "-md", "sha256",
                "-pass", "pass:$recoveredMasterKey",
                "-in", encFile.absolutePath,
                "-out", wrongOut.absolutePath
            ).redirectErrorStream(true).start()
            assertNotEquals("Archive must NOT decrypt with master key alone", 0, keyOnlyProc.waitFor())

            // 2. Attempting to decrypt outer layer with wrong password MUST FAIL
            val wrongPassProc = ProcessBuilder(
                "openssl", "enc", "-d",
                "-aes-256-cbc", "-pbkdf2", "-iter", OpenSslCrypto.DEFAULT_ITERATIONS.toString(),
                "-md", "sha256",
                "-pass", "pass:WrongPassword123",
                "-in", encFile.absolutePath,
                "-out", wrongOut.absolutePath
            ).redirectErrorStream(true).start()
            assertNotEquals("Archive must NOT decrypt with wrong password", 0, wrongPassProc.waitFor())

            // 3. Decrypting outer layer with password ONLY yields inner Salted__ ciphertext (NOT plaintext JSON)
            val outerProc = ProcessBuilder(
                "openssl", "enc", "-d",
                "-aes-256-cbc", "-pbkdf2", "-iter", OpenSslCrypto.DEFAULT_ITERATIONS.toString(),
                "-md", "sha256",
                "-pass", "pass:$password",
                "-in", encFile.absolutePath,
                "-out", innerFile.absolutePath
            ).redirectErrorStream(true).start()
            val outerOut = outerProc.inputStream.bufferedReader().readText()
            assertEquals("openssl decrypt outer layer failed: $outerOut", 0, outerProc.waitFor())
            val innerBytes = innerFile.readBytes()
            assertEquals("Salted__", String(innerBytes.copyOfRange(0, 8), Charsets.US_ASCII))
            assertFalse(String(innerBytes, Charsets.ISO_8859_1).contains("Finance"))
            assertFalse(String(innerBytes, Charsets.ISO_8859_1).contains("Budget"))

            // 4. Decrypting inner layer with master key yields the full JSON vault snapshot
            val innerProc = ProcessBuilder(
                "openssl", "enc", "-d",
                "-aes-256-cbc", "-pbkdf2", "-iter", OpenSslCrypto.DEFAULT_ITERATIONS.toString(),
                "-md", "sha256",
                "-pass", "pass:$recoveredMasterKey",
                "-in", innerFile.absolutePath,
                "-out", jsonFile.absolutePath
            ).redirectErrorStream(true).start()
            val innerOut = innerProc.inputStream.bufferedReader().readText()
            assertEquals("openssl decrypt inner layer failed: $innerOut", 0, innerProc.waitFor())

            val parsed = JSONObject(jsonFile.readText(Charsets.UTF_8))
            assertEquals("kapsula-vault-snapshot", parsed.getString("format"))
            assertEquals(2, parsed.getInt("schema_version"))
            assertEquals("two-factor-openssl-aes256cbc-pbkdf2-sha256", parsed.getString("encryption_mode"))
            assertEquals(1, parsed.getJSONArray("folders").length())
            assertEquals("Finance", parsed.getJSONArray("folders").getJSONObject(0).getString("name"))
            assertEquals(1, parsed.getJSONArray("notes").length())
            assertEquals("Budget", parsed.getJSONArray("notes").getJSONObject(0).getString("title"))
            assertEquals(1, parsed.getJSONArray("backups").length())
            assertEquals(1, parsed.getJSONArray("attachments").length())
            assertEquals(att.id, parsed.getJSONArray("attachments").getJSONObject(0).getString("id"))
        } finally {
            encFile.delete()
            innerFile.delete()
            jsonFile.delete()
            wrongOut.delete()
            encKeyBin.delete()
            decKeyTxt.delete()
        }
    }

    @Test
    fun imageAttachmentsAreEncryptedOnDiskAndCanBeLoadedAndDeleted() = runTest {
        crypto.generateAndSaveNewMasterKey()
        val note = repo.createNote(null, "Photo Note", "Attached photo below")
        val bmp = android.graphics.Bitmap.createBitmap(16, 16, android.graphics.Bitmap.Config.ARGB_8888)
        val baos = java.io.ByteArrayOutputStream()
        bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, baos)
        bmp.recycle()
        val rawPayload = baos.toByteArray()

        val att = repo.addImageAttachment(note.id, rawPayload, "photo.jpg", "image/jpeg")
        val diskFile = File(File(context.filesDir, "attachments"), "${att.id}.enc")
        assertTrue(diskFile.exists())

        val loaded = repo.loadAttachmentBytes(att.id)
        assertNotNull(loaded)
        assertTrue(loaded!!.size > 4)
        // Stored bytes must be encrypted, not matching decrypted image bytes
        assertFalse(diskFile.readBytes().contentEquals(loaded))
        // Decrypted bytes must be a valid JPEG header (0xFF 0xD8)
        assertEquals(0xFF.toByte(), loaded[0])
        assertEquals(0xD8.toByte(), loaded[1])

        val list = repo.getAttachmentsForNote(note.id)
        assertEquals(1, list.size)
        assertEquals("photo.jpg", list.first().fileName)

        repo.deleteAttachment(att.id)
        assertFalse(diskFile.exists())
        assertNull(repo.loadAttachmentBytes(att.id))
        assertTrue(repo.getAttachmentsForNote(note.id).isEmpty())
    }

    @Test
    fun backupsLimitAndRestoreWork() = runTest {
        crypto.generateAndSaveNewMasterKey()
        crypto.backupLimit = 3

        val note = repo.createNote(null, "Note 1", "Version 0")
        repo.createBackupSnapshotIfNeeded(note.id)
        repo.updateNote(note.id, "Note 1", "Version 1")
        repo.createBackupSnapshotIfNeeded(note.id)
        repo.updateNote(note.id, "Note 1", "Version 2")
        repo.createBackupSnapshotIfNeeded(note.id)
        repo.updateNote(note.id, "Note 1", "Version 3")
        repo.createBackupSnapshotIfNeeded(note.id)
        repo.updateNote(note.id, "Note 1", "Version 4")

        val backups = repo.getBackups(note.id)
        assertEquals(3, backups.size)

        val oldest = backups.last()
        val restored = repo.restoreBackup(note.id, oldest.id)
        assertNotNull(restored)
        assertEquals(oldest.content, restored!!.content)
    }

    @Test
    fun searchNotesFindsByDecryptedTitleAndBody() = runTest {
        crypto.generateAndSaveNewMasterKey()
        repo.createNote(null, "Shopping list", "Milk and bread")
        repo.createNote(null, "Work", "Sync meeting about Kapsula")

        val byTitle = repo.searchNotes("shopping")
        assertEquals(1, byTitle.size)
        assertEquals("Shopping list", byTitle[0].title)

        val byBody = repo.searchNotes("kapsula")
        assertEquals(1, byBody.size)
        assertEquals("Work", byBody[0].title)
    }

    @Test
    fun folderDepthLimit100IsEnforced() = runTest {
        crypto.generateAndSaveNewMasterKey()
        var parentId: String? = null
        for (depth in 0 until 100) {
            val f = repo.createFolder(parentId, "Folder $depth")
            parentId = f.id
        }
        var threw = false
        try {
            repo.createFolder(parentId, "Excess depth 101")
        } catch (_: LimitExceededException) {
            threw = true
        }
        assertTrue("Expected LimitExceededException at depth 100", threw)
    }
}
