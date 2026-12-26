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
import app.kapsula.data.repo.SnapshotDecryptionException
import app.kapsula.data.repo.SnapshotPasswordRequiredException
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

    private companion object {
        const val TEST_ITERATIONS = 10_000
    }

    private lateinit var context: Context
    private lateinit var db: KapsulaDatabase
    private lateinit var crypto: CryptoManager
    private lateinit var repo: VaultRepository

    @Before
    fun setUp() {
        OpenSslCrypto.activeIterations = TEST_ITERATIONS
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
        OpenSslCrypto.activeIterations = OpenSslCrypto.DEFAULT_ITERATIONS
        db.close()
    }

    @Test
    fun cryptoEncryptDecryptKeyExportImportAndPinWithLockout() {
        val exported = crypto.generateAndSaveNewMasterKey()
        assertTrue(exported.startsWith("KAPSULA-1-"))
        assertTrue(crypto.getVaultId().length >= 32)

        val cipher = crypto.encrypt("Secret note text / \u0421\u0435\u043a\u0440\u0435\u0442\u043d\u044b\u0439 \u0442\u0435\u043a\u0441\u0442")
        assertNotEquals("Secret note text / \u0421\u0435\u043a\u0440\u0435\u0442\u043d\u044b\u0439 \u0442\u0435\u043a\u0441\u0442", cipher)
        assertEquals("Secret note text / \u0421\u0435\u043a\u0440\u0435\u0442\u043d\u044b\u0439 \u0442\u0435\u043a\u0441\u0442", crypto.decrypt(cipher))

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
        assertEquals("https://192.168.1.10:8080", crypto.serverUrl)
    }

    @Test
    fun openSslCryptoIsInteroperableWithSystemOpenSslCli() {
        val password = "Strong!Vault#Password2026"
        val secretText = "Kapsula OpenSSL interoperability check — \u043f\u0440\u043e\u0432\u0435\u0440\u043a\u0430 UTF-8!"

        // 1. Encrypt in Kotlin, decrypt with real `openssl` CLI
        val encryptedBytes = OpenSslCrypto.encryptBytes(secretText.toByteArray(Charsets.UTF_8), password)
        assertEquals("Salted__", String(encryptedBytes.copyOfRange(0, 8), Charsets.US_ASCII))

        val encFile = File.createTempFile("kapsula_enc_", ".bin")
        val decFile = File.createTempFile("kapsula_dec_", ".txt")
        try {
            encFile.writeBytes(encryptedBytes)
            val proc = ProcessBuilder(
                "openssl", "enc", "-d",
                "-aes-256-cbc", "-pbkdf2", "-iter", OpenSslCrypto.activeIterations.toString(),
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
                    "-aes-256-cbc", "-pbkdf2", "-iter", OpenSslCrypto.activeIterations.toString(),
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
        assertTrue(backupFileContent!!.startsWith(OpenSslCrypto.ENCRYPTED_KEY_PREFIX))

        val emailBody = crypto.buildKeyBackupEmailBody(context, password, protectedKeyToken)
        assertNotNull(emailBody)
        assertTrue(emailBody!!.contains(protectedKeyToken))
        assertFalse("Email body must never leak the vault password", emailBody.contains(password))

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
            // Pasting the entire email body + correct password must succeed
            assertTrue(crypto2.importMasterKey(emailBody, password = password))
            // Full backup file content with comments + correct password must also succeed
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

        // Verify backup key file (KAPSULA-ENC-1-...) can also be decrypted via system OpenSSL to recover masterKey
        val keyBackupContent = crypto.buildKeyBackupFileContent(password)!!
        val encKeyToken = keyBackupContent.lineSequence().first { it.startsWith(OpenSslCrypto.ENCRYPTED_KEY_PREFIX) }
        val encKeyB64 = encKeyToken.removePrefix(OpenSslCrypto.ENCRYPTED_KEY_PREFIX)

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
                "-aes-256-cbc", "-pbkdf2", "-iter", OpenSslCrypto.activeIterations.toString(),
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
                "-aes-256-cbc", "-pbkdf2", "-iter", OpenSslCrypto.activeIterations.toString(),
                "-md", "sha256",
                "-pass", "pass:$recoveredMasterKey",
                "-in", encFile.absolutePath,
                "-out", wrongOut.absolutePath
            ).redirectErrorStream(true).start()
            assertNotEquals("Archive must NOT decrypt with master key alone", 0, keyOnlyProc.waitFor())

            // 2. Attempting to decrypt outer layer with wrong password MUST FAIL
            val wrongPassProc = ProcessBuilder(
                "openssl", "enc", "-d",
                "-aes-256-cbc", "-pbkdf2", "-iter", OpenSslCrypto.activeIterations.toString(),
                "-md", "sha256",
                "-pass", "pass:WrongPassword123",
                "-in", encFile.absolutePath,
                "-out", wrongOut.absolutePath
            ).redirectErrorStream(true).start()
            assertNotEquals("Archive must NOT decrypt with wrong password", 0, wrongPassProc.waitFor())

            // 3. Decrypting outer layer with password ONLY yields inner Salted__ ciphertext (NOT plaintext JSON)
            val outerProc = ProcessBuilder(
                "openssl", "enc", "-d",
                "-aes-256-cbc", "-pbkdf2", "-iter", OpenSslCrypto.activeIterations.toString(),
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
                "-aes-256-cbc", "-pbkdf2", "-iter", OpenSslCrypto.activeIterations.toString(),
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
    fun keyBackupEmailIsConciseClearAndDecryptableWithOpenSsl() {
        OpenSslCrypto.activeIterations = OpenSslCrypto.DEFAULT_ITERATIONS
        val password = "EmailKeyPassword!2026"
        val masterKey = crypto.generateAndSaveNewMasterKey()
        crypto.setVaultPassword(password)

        val token = crypto.exportPasswordProtectedKey(password)!!
        val emailBody = crypto.buildKeyBackupEmailBody(context, password, token)!!

        // Clearly highlighted key starting with KAPSULA-ENC-1-, separate advanced section, no password leak
        assertTrue(emailBody.contains(token))
        assertTrue(emailBody.contains("For advanced users") || emailBody.contains("\u0414\u043b\u044f \u043f\u0440\u043e\u0434\u0432\u0438\u043d\u0443\u0442\u044b\u0445 \u043f\u043e\u043b\u044c\u0437\u043e\u0432\u0430\u0442\u0435\u043b\u0435\u0439"))
        assertFalse(emailBody.contains("# Kapsula Encrypted Master Key"))
        assertFalse(emailBody.contains(password))
        assertEquals(token, OpenSslCrypto.extractKeyLine(emailBody))

        // Verify the exact shell command shown in the email decrypts the key back to masterKey
        val emailFile = File.createTempFile("kapsula_email_", ".txt")
        try {
            emailFile.writeText(emailBody, Charsets.UTF_8)
            val proc = ProcessBuilder(
                "bash", "-c",
                "grep -m1 '^KAPSULA-ENC-1-' \"${emailFile.absolutePath}\" | sed 's/^KAPSULA-ENC-1-//' | base64 -d | " +
                    "openssl enc -d -aes-256-cbc -pbkdf2 -iter ${OpenSslCrypto.DEFAULT_ITERATIONS} -md sha256 -pass env:KAPSULA_PASS"
            ).apply {
                environment()["KAPSULA_PASS"] = password
                redirectErrorStream(true)
            }.start()
            val recovered = proc.inputStream.bufferedReader().readText().trim()
            assertEquals("Shell command from email failed: $recovered", 0, proc.waitFor())
            assertEquals(masterKey, recovered)
        } finally {
            emailFile.delete()
        }
    }

    @Test
    fun importEncryptedDbRestoresFoldersNotesBackupsAndAttachments() = runTest {
        val password = "RestoreDbPass!2026"
        crypto.generateAndSaveNewMasterKey()
        crypto.setVaultPassword(password)
        val protectedKey = crypto.exportPasswordProtectedKey(password)!!

        val parentFolder = repo.createFolder(null, "Work")
        val childFolder = repo.createFolder(parentFolder.id, "Q4 Reports")
        val rootNote = repo.createNote(null, "Quick Memo", "Root level text")
        val nestedNote = repo.createNote(childFolder.id, "Summary", "| Metric | Value |\n| --- | --- |\n| OK | 100% |")
        repo.createBackupSnapshotIfNeeded(nestedNote.id)
        repo.updateNote(nestedNote.id, "Summary", "| Metric | Value |\n| --- | --- |\n| OK | 200% |")

        val bmp = android.graphics.Bitmap.createBitmap(12, 12, android.graphics.Bitmap.Config.ARGB_8888)
        val baos = java.io.ByteArrayOutputStream()
        bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, baos)
        bmp.recycle()
        val att = repo.addImageAttachment(nestedNote.id, baos.toByteArray(), "chart.jpg", "image/jpeg")
        val originalAttBytes = repo.loadAttachmentBytes(att.id)!!

        val snapshotBytes = repo.buildOpenSslEncryptedSnapshot()

        // Simulate a completely clean new device authenticated by key + password
        context.getSharedPreferences("kapsula_secure_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        File(context.filesDir, "attachments").deleteRecursively()

        val db2 = Room.inMemoryDatabaseBuilder(context, KapsulaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val crypto2 = CryptoManager(context, useKeyStore = false)
            assertTrue(crypto2.importMasterKey(protectedKey, password = password))
            val repo2 = VaultRepository(context, crypto2, db2)

            val importResult = repo2.importOpenSslEncryptedSnapshot(snapshotBytes).getOrThrow()
            assertEquals(2, importResult.foldersImported)
            assertEquals(2, importResult.notesImported)
            assertEquals(1, importResult.backupsImported)
            assertEquals(1, importResult.attachmentsImported)
            assertTrue(crypto2.snapshotNeedsUpload)

            val restoredParent = repo2.getFolder(parentFolder.id)
            val restoredChild = repo2.getFolder(childFolder.id)
            assertNotNull(restoredParent)
            assertEquals("Work", restoredParent!!.name)
            assertNull(restoredParent.parentId)
            assertNotNull(restoredChild)
            assertEquals("Q4 Reports", restoredChild!!.name)
            assertEquals(parentFolder.id, restoredChild.parentId)

            val restoredRoot = repo2.getNote(rootNote.id)
            val restoredNested = repo2.getNote(nestedNote.id)
            assertNotNull(restoredRoot)
            assertEquals("Quick Memo", restoredRoot!!.title)
            assertEquals("Root level text", restoredRoot.content)
            assertNotNull(restoredNested)
            assertEquals(childFolder.id, restoredNested!!.folderId)
            assertTrue(restoredNested.content.contains("| OK | 200% |"))

            val restoredBackups = repo2.getBackups(nestedNote.id)
            assertEquals(1, restoredBackups.size)
            assertTrue(restoredBackups.first().content.contains("| OK | 100% |"))

            val restoredAtts = repo2.getAttachmentsForNote(nestedNote.id)
            assertEquals(1, restoredAtts.size)
            assertEquals("chart.jpg", restoredAtts.first().fileName)
            assertArrayEquals(originalAttBytes, repo2.loadAttachmentBytes(att.id))
        } finally {
            db2.close()
        }
    }

    @Test
    fun importEncryptedDbHandlesErrorsPasswordOverrideAndLegacySingleLayerFormat() = runTest {
        val password = "VaultPass#1234"
        val masterKey = crypto.generateAndSaveNewMasterKey()
        crypto.setVaultPassword(password)
        repo.createNote(null, "Secret", "Important body")
        val twoLayerSnapshot = repo.buildOpenSslEncryptedSnapshot()

        // 1. Invalid / non-OpenSSL file fails with SnapshotDecryptionException
        val invalidErr = repo.importOpenSslEncryptedSnapshot("not a valid archive".toByteArray()).exceptionOrNull()
        assertTrue(invalidErr is SnapshotDecryptionException)

        // 2. Wrong password override fails with SnapshotDecryptionException
        val wrongPassErr = repo.importOpenSslEncryptedSnapshot(twoLayerSnapshot, "WrongPass999").exceptionOrNull()
        assertTrue(wrongPassErr is SnapshotDecryptionException)

        // 3. Different key fails even with the right password
        context.getSharedPreferences("kapsula_secure_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        val otherDb = Room.inMemoryDatabaseBuilder(context, KapsulaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val otherCrypto = CryptoManager(context, useKeyStore = false)
            otherCrypto.generateAndSaveNewMasterKey()
            otherCrypto.setVaultPassword(password)
            val otherRepo = VaultRepository(context, otherCrypto, otherDb)
            val wrongKeyErr = otherRepo.importOpenSslEncryptedSnapshot(twoLayerSnapshot).exceptionOrNull()
            assertTrue(wrongKeyErr is SnapshotDecryptionException)
        } finally {
            otherDb.close()
        }

        // 4. Missing saved vault password asks for password (SnapshotPasswordRequiredException),
        //    and succeeds once passphraseOverride is provided
        context.getSharedPreferences("kapsula_secure_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        val restoredDb = Room.inMemoryDatabaseBuilder(context, KapsulaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val restoredCrypto = CryptoManager(context, useKeyStore = false)
            assertTrue(restoredCrypto.importMasterKey(masterKey)) // plaintext key, no saved vault password
            val restoredRepo = VaultRepository(context, restoredCrypto, restoredDb)

            val needPassErr = restoredRepo.importOpenSslEncryptedSnapshot(twoLayerSnapshot).exceptionOrNull()
            assertTrue(needPassErr is SnapshotPasswordRequiredException)

            val ok = restoredRepo.importOpenSslEncryptedSnapshot(twoLayerSnapshot, passphraseOverride = password).getOrThrow()
            assertEquals(1, ok.notesImported)

            // 5. Legacy v1.1.0 single-layer snapshot (encrypted with masterKey only) is still supported
            val legacyJson = JSONObject().apply {
                put("format", "kapsula-vault-snapshot")
                put("schema_version", 1)
                put("folders", org.json.JSONArray())
                put("notes", org.json.JSONArray().put(JSONObject().apply {
                    put("id", "legacy-note-1")
                    put("title", "Legacy Note")
                    put("content", "From v1.1.0")
                }))
            }.toString().toByteArray(Charsets.UTF_8)
            val legacyEnc = OpenSslCrypto.encryptBytes(legacyJson, masterKey)
            val legacyRes = restoredRepo.importOpenSslEncryptedSnapshot(legacyEnc).getOrThrow()
            assertEquals(1, legacyRes.notesImported)
            assertEquals("Legacy Note", restoredRepo.getNote("legacy-note-1")?.title)
        } finally {
            restoredDb.close()
        }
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

    @Test
    fun attachmentMimeTypeIsEncryptedInRoomAndDecryptedOnReadWithLegacyFallback() = runTest {
        crypto.generateAndSaveNewMasterKey()
        val note = repo.createNote(null, "Media", "Body")

        // 1. addImageAttachment encrypts mimeType in Room
        val imgBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)
        val imgAtt = repo.addImageAttachment(note.id, imgBytes, "photo.jpg", "image/jpeg")
        assertEquals("image/jpeg", imgAtt.mimeType)
        val imgEntity = db.dao().getAttachmentById(imgAtt.id)!!
        assertNotEquals("image/jpeg", imgEntity.mimeType)
        assertEquals("image/jpeg", crypto.decrypt(imgEntity.mimeType))

        // 2. addAudioAttachment encrypts mimeType in Room
        val audioAtt = repo.addAudioAttachment(note.id, byteArrayOf(1, 2, 3, 4), "voice.m4a", "audio/mp4")
        assertEquals("audio/mp4", audioAtt.mimeType)
        val audioEntity = db.dao().getAttachmentById(audioAtt.id)!!
        assertNotEquals("audio/mp4", audioEntity.mimeType)
        assertEquals("audio/mp4", crypto.decrypt(audioEntity.mimeType))

        // 3. Legacy unencrypted mimeType in Room is still readable via getAttachmentsForNote
        db.dao().upsertAttachment(
            app.kapsula.data.db.AttachmentEntity(
                id = "legacy-att-1",
                noteId = note.id,
                mimeType = "image/png",
                encryptedFileName = crypto.encrypt("legacy.png"),
                createdAt = System.currentTimeMillis() + 1000L,
                deleted = false,
                dirty = false
            )
        )

        val loaded = repo.getAttachmentsForNote(note.id).associateBy { it.id }
        assertEquals("image/jpeg", loaded[imgAtt.id]?.mimeType)
        assertEquals("audio/mp4", loaded[audioAtt.id]?.mimeType)
        assertEquals("image/png", loaded["legacy-att-1"]?.mimeType)
    }

    @Test
    fun exportedProtectedKeyIsCachedAndInvalidatedOnPasswordOrMasterKeyChange() {
        crypto.generateAndSaveNewMasterKey()
        val pass1 = "StablePass#1"
        crypto.setVaultPassword(pass1)

        val first = crypto.getStableExportedKey()
        assertNotNull(first)
        assertTrue(first!!.startsWith(OpenSslCrypto.ENCRYPTED_KEY_PREFIX))

        // Repeated calls return the exact same cached wrapper string
        assertEquals(first, crypto.getStableExportedKey())
        assertEquals(first, crypto.exportPasswordProtectedKey(pass1))
        val backupContent = crypto.buildKeyBackupFileContent(pass1)
        assertNotNull(backupContent)
        assertTrue(backupContent!!.startsWith(first))

        // Changing vault password invalidates the cache and produces a new string
        val pass2 = "ChangedPass#2"
        crypto.setVaultPassword(pass2)
        val afterPassChange = crypto.getStableExportedKey()
        assertNotNull(afterPassChange)
        assertTrue(afterPassChange!!.startsWith(OpenSslCrypto.ENCRYPTED_KEY_PREFIX))
        assertNotEquals(first, afterPassChange)
        assertEquals(afterPassChange, crypto.getStableExportedKey())

        // Removing vault password falls back to plaintext KAPSULA-1-... key
        crypto.setVaultPassword(null)
        val plainKey = crypto.getStableExportedKey()
        assertNotNull(plainKey)
        assertTrue(plainKey!!.startsWith(CryptoManager.KEY_PREFIX))
        assertEquals(plainKey, crypto.exportMasterKey())

        // Setting a password again creates a new encrypted wrapper, invalidated on new master key
        crypto.setVaultPassword(pass1)
        val rewrapped = crypto.getStableExportedKey()!!
        crypto.generateAndSaveNewMasterKey()
        crypto.setVaultPassword(pass1)
        val newMasterWrapped = crypto.getStableExportedKey()!!
        assertNotEquals(rewrapped, newMasterWrapped)
    }

    @Test
    fun biometryOnlyAndOnboardingAskedSettingsPersistAcrossInstances() {
        val fresh = CryptoManager(context, useKeyStore = false)
        assertFalse("Biometry-only must default to off", fresh.biometryOnly)
        assertFalse("Onboarding question must default to not asked", fresh.biometryOnlyOnboardingAsked)

        fresh.biometryOnly = true
        fresh.biometryOnlyOnboardingAsked = true

        val reloaded = CryptoManager(context, useKeyStore = false)
        assertTrue("Biometry-only flag must persist", reloaded.biometryOnly)
        assertTrue("Onboarding asked flag must persist", reloaded.biometryOnlyOnboardingAsked)

        reloaded.biometryOnly = false
        val afterDisable = CryptoManager(context, useKeyStore = false)
        assertFalse("Disabling biometry-only must persist", afterDisable.biometryOnly)
        assertTrue("Disabling biometry-only must keep the onboarding flag", afterDisable.biometryOnlyOnboardingAsked)
    }

    @Test
    fun syncTokensAreEncryptedInPrefsAndLegacyPlaintextMigratesTransparently() {
        val prefs = context.getSharedPreferences("kapsula_secure_prefs", Context.MODE_PRIVATE)
        crypto.generateAndSaveNewMasterKey()

        crypto.serverToken = "srv_tok_secret_123"
        crypto.cloudDeviceToken = "cloud_tok_secret_456"

        val rawServer = prefs.getString("server_token", null)
        val rawCloud = prefs.getString("cloud_device_token", null)
        assertNotNull(rawServer)
        assertNotNull(rawCloud)
        assertTrue(rawServer!!.startsWith("enc:m1:"))
        assertTrue(rawCloud!!.startsWith("enc:m1:"))
        assertFalse(rawServer.contains("srv_tok_secret_123"))
        assertFalse(rawCloud.contains("cloud_tok_secret_456"))

        assertEquals("srv_tok_secret_123", crypto.serverToken)
        assertEquals("cloud_tok_secret_456", crypto.cloudDeviceToken)

        // Clearing removes keys cleanly
        crypto.serverToken = ""
        crypto.cloudDeviceToken = ""
        assertFalse(prefs.contains("server_token"))
        assertFalse(prefs.contains("cloud_device_token"))

        // Legacy plaintext values migrate transparently on read
        prefs.edit()
            .putString("server_token", "legacy_srv_tok")
            .putString("cloud_device_token", "legacy_cloud_tok")
            .commit()

        assertEquals("legacy_srv_tok", crypto.serverToken)
        assertEquals("legacy_cloud_tok", crypto.cloudDeviceToken)

        val migratedServer = prefs.getString("server_token", null)
        val migratedCloud = prefs.getString("cloud_device_token", null)
        assertNotNull(migratedServer)
        assertNotNull(migratedCloud)
        assertTrue(migratedServer!!.startsWith("enc:m1:"))
        assertTrue(migratedCloud!!.startsWith("enc:m1:"))
        assertFalse(migratedServer.contains("legacy_srv_tok"))
        assertFalse(migratedCloud.contains("legacy_cloud_tok"))
    }

    @Test
    fun setVaultPasswordNeverWritesPlaintextWithoutMasterKeyInNonKeystoreMode() {
        val prefs = context.getSharedPreferences("kapsula_secure_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val fresh = CryptoManager(context, useKeyStore = false)

        var threw = false
        try {
            fresh.setVaultPassword("SuperSecretPass!")
        } catch (_: IllegalStateException) {
            threw = true
        }
        assertTrue("Expected IllegalStateException when master key is absent", threw)
        assertFalse(prefs.contains("wrapped_vault_pass"))
        assertFalse(prefs.contains("wrapped_vault_pass_iv"))

        // Legacy plaintext base64 entry (iv == "") must not be read back
        val plainB64 = android.util.Base64.encodeToString(
            "OldPlainPass".toByteArray(Charsets.UTF_8),
            android.util.Base64.NO_WRAP
        )
        prefs.edit()
            .putString("wrapped_vault_pass", plainB64)
            .putString("wrapped_vault_pass_iv", "")
            .commit()
        assertNull(fresh.getVaultPassword())
    }

    @Test
    fun pinLockoutUsesExponentialBackoffAndResetsOnSuccess() {
        crypto.generateAndSaveNewMasterKey()
        crypto.setPin("4321")

        var now = 1_700_000_000_000L
        val expectedSeconds = listOf(30L, 120L, 600L, 3_600L, 86_400L, 86_400L)

        for (expected in expectedSeconds) {
            repeat(5) {
                assertFalse(crypto.verifyPin("0000", nowMs = now))
            }
            assertEquals(expected, crypto.getPinLockoutRemainingSeconds(nowMs = now))
            // Cannot unlock even with correct PIN during lockout
            assertFalse(crypto.verifyPin("4321", nowMs = now + (expected - 1) * 1000L))
            // Advance past lockout expiration for the next round
            now += (expected + 1) * 1000L
        }

        // Entering the correct PIN after lockout expires succeeds and resets backoff level
        assertTrue(crypto.verifyPin("4321", nowMs = now))

        // Next lockout starts back at 30s
        repeat(5) {
            assertFalse(crypto.verifyPin("0000", nowMs = now))
        }
        assertEquals(30L, crypto.getPinLockoutRemainingSeconds(nowMs = now))
    }
}
