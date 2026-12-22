package app.kapsula.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.crypto.OpenSslCrypto
import app.kapsula.data.db.KapsulaDatabase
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
class FolderRenameTest {

    private lateinit var context: Context
    private lateinit var db: KapsulaDatabase
    private lateinit var crypto: CryptoManager
    private lateinit var repo: VaultRepository

    @Before
    fun setUp() {
        OpenSslCrypto.activeIterations = 10_000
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
        OpenSslCrypto.activeIterations = OpenSslCrypto.DEFAULT_ITERATIONS
        db.close()
    }

    @Test
    fun renameFolderUpdatesNameMarksDirtyAndBumpsVersion() = runTest {
        val folder = repo.createFolder(null, "Work")
        val initial = db.dao().getFolderById(folder.id)!!
        db.dao().upsertFolder(
            initial.copy(
                version = 1,
                baseVersion = 1,
                dirty = false
            )
        )

        repo.renameFolder(folder.id, "  Projects  ")

        val updated = db.dao().getFolderById(folder.id)
        assertNotNull(updated)
        assertEquals("Projects", crypto.decrypt(updated!!.encryptedName))
        assertEquals("Projects", repo.getFolder(folder.id)?.name)
        assertTrue(updated.dirty)
        assertEquals(2, updated.version)
        assertEquals(1, updated.baseVersion)
    }

    @Test
    fun renameFolderRejectsBlankNames() = runTest {
        val folder = repo.createFolder(null, "Work")
        val initial = db.dao().getFolderById(folder.id)!!
        db.dao().upsertFolder(
            initial.copy(
                version = 1,
                baseVersion = 1,
                dirty = false
            )
        )

        repo.renameFolder(folder.id, "")
        repo.renameFolder(folder.id, "   \n\t  ")

        val after = db.dao().getFolderById(folder.id)!!
        assertEquals("Work", crypto.decrypt(after.encryptedName))
        assertEquals("Work", repo.getFolder(folder.id)?.name)
        assertFalse(after.dirty)
        assertEquals(1, after.version)
    }

    @Test
    fun renameFolderIgnoresDeletedFolder() = runTest {
        val folder = repo.createFolder(null, "Archive")
        repo.deleteFolderRecursive(folder.id)

        repo.renameFolder(folder.id, "RenamedArchive")

        val after = db.dao().getFolderById(folder.id)!!
        assertEquals("Archive", crypto.decrypt(after.encryptedName))
        assertTrue(after.deleted)
    }
}
