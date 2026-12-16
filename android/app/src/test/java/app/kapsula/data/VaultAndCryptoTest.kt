package app.kapsula.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.LimitExceededException
import app.kapsula.data.repo.VaultRepository
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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
    fun cryptoEncryptDecryptKeyExportImportAndPin() {
        val exported = crypto.generateAndSaveNewMasterKey()
        assertTrue(exported.isNotBlank())
        assertTrue(crypto.getVaultId().length >= 32)

        val cipher = crypto.encrypt("Секретный текст")
        assertEquals("Секретный текст", crypto.decrypt(cipher))

        crypto.setPin("1234")
        assertTrue(crypto.verifyPin("1234"))
        assertFalse(crypto.verifyPin("0000"))

        crypto.serverUrl = "192.168.1.10:8080/"
        assertEquals("http://192.168.1.10:8080", crypto.serverUrl)
    }

    @Test
    fun backupsLimitAndRestoreWork() = runTest {
        crypto.generateAndSaveNewMasterKey()
        crypto.backupLimit = 3

        val note = repo.createNote(null, "Заметка 1", "Версия 0")
        repo.createBackupSnapshotIfNeeded(note.id)
        repo.updateNote(note.id, "Заметка 1", "Версия 1")
        repo.createBackupSnapshotIfNeeded(note.id)
        repo.updateNote(note.id, "Заметка 1", "Версия 2")
        repo.createBackupSnapshotIfNeeded(note.id)
        repo.updateNote(note.id, "Заметка 1", "Версия 3")
        repo.createBackupSnapshotIfNeeded(note.id)
        repo.updateNote(note.id, "Заметка 1", "Версия 4")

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
        repo.createNote(null, "Список покупок", "Молоко и хлеб")
        repo.createNote(null, "Работа", "Созвон по проекту Капсула")

        val byTitle = repo.searchNotes("покупок")
        assertEquals(1, byTitle.size)
        assertEquals("Список покупок", byTitle[0].title)

        val byBody = repo.searchNotes("капсула")
        assertEquals(1, byBody.size)
        assertEquals("Работа", byBody[0].title)
    }

    @Test
    fun folderDepthLimit100IsEnforced() = runTest {
        crypto.generateAndSaveNewMasterKey()
        var parentId: String? = null
        for (depth in 0 until 100) {
            val f = repo.createFolder(parentId, "Папка $depth")
            parentId = f.id
        }
        var threw = false
        try {
            repo.createFolder(parentId, "Лишний уровень 101")
        } catch (_: LimitExceededException) {
            threw = true
        }
        assertTrue("Expected LimitExceededException at depth 100", threw)
    }
}
