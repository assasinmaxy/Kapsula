package app.kapsula.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WikiBacklinksTest {

    private lateinit var context: Context
    private lateinit var db: KapsulaDatabase
    private lateinit var crypto: CryptoManager
    private lateinit var repo: VaultRepository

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
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun findNoteByTitleMatchesCaseInsensitiveAndTrimmedAcrossFolders() = runBlocking {
        val folder = repo.createFolder(null, "Work")
        val target = repo.createNote(folder.id, "Project Alpha", "Details")

        val found = repo.findNoteByTitle("  project alpha ")
        assertNotNull(found)
        assertEquals(target.id, found?.id)

        assertNull(repo.findNoteByTitle("Nonexistent Note"))
        assertNull(repo.findNoteByTitle("   "))

        repo.deleteNote(target.id)
        assertNull(repo.findNoteByTitle("Project Alpha"))
    }

    @Test
    fun findBacklinksMatchesDirectAndAliasedWikiLinksCaseInsensitively() = runBlocking {
        val folder = repo.createFolder(null, "Notes")
        val target = repo.createNote(null, "Architecture", "Mentions [[architecture]] itself")
        val direct = repo.createNote(folder.id, "Overview", "See [[architecture]] for details.")
        val aliased = repo.createNote(null, "Checklist", "- Check [[  ARCHITECTURE |arch doc]]")
        val plainMention = repo.createNote(null, "Plain", "Architecture is mentioned without brackets.")
        val codeMention = repo.createNote(null, "Code", "Example: `[[Architecture]]`")
        val trashed = repo.createNote(null, "Old", "Old link [[Architecture]]")
        repo.deleteNote(trashed.id)

        val backlinks = repo.findBacklinks("  Architecture ", excludeNoteId = target.id)
        val ids = backlinks.map { it.id }.toSet()
        assertEquals(setOf(direct.id, aliased.id), ids)
        assertTrue(plainMention.id !in ids)
        assertTrue(codeMention.id !in ids)
        assertTrue(trashed.id !in ids)
        assertTrue(target.id !in ids)
    }
}
