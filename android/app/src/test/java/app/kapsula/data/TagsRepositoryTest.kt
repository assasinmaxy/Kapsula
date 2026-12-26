package app.kapsula.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.TagInfo
import app.kapsula.data.repo.VaultRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TagsRepositoryTest {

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
    fun getAllTagsCountsActiveNotesAndExcludesTrashedAndNonTagHashes() = runBlocking {
        val folder = repo.createFolder(null, "Work")
        repo.createNote(null, "Note 1", "# Title\n\nTask #Work and #work and #\u043f\u0440\u043e\u0435\u043a\u0442")
        repo.createNote(folder.id, "Note 2", "Follow-up #work and #urgent-1\n\n```\n#codeblock\n```")
        repo.createNote(null, "Note 3", "Only `#inline` and https://example.com/#frag")
        val trashed = repo.createNote(null, "Trashed", "Old #work #trashed_only")
        repo.deleteNote(trashed.id)

        val tags = repo.getAllTags()
        assertEquals(
            listOf(
                TagInfo("work", 2),
                TagInfo("urgent-1", 1),
                TagInfo("\u043f\u0440\u043e\u0435\u043a\u0442", 1)
            ),
            tags
        )
    }

    @Test
    fun findNotesByTagFiltersCaseInsensitivelyAndExcludesTrashed() = runBlocking {
        val folder = repo.createFolder(null, "Projects")
        val n1 = repo.createNote(null, "Alpha", "Working on #Work and #\u041f\u0440\u043e\u0435\u043a\u0442")
        val n2 = repo.createNote(folder.id, "Beta", "- item #WORK")
        val nonMatch = repo.createNote(null, "Gamma", "# Work\n\n`#work` https://x/#work")
        val trashed = repo.createNote(null, "Deleted", "Archived #work")
        repo.deleteNote(trashed.id)

        val workNotes = repo.findNotesByTag("  #WoRk ")
        assertEquals(setOf(n1.id, n2.id), workNotes.map { it.id }.toSet())
        assertTrue(nonMatch.id !in workNotes.map { it.id })
        assertTrue(trashed.id !in workNotes.map { it.id })

        val cyrillicNotes = repo.findNotesByTag("\u043f\u0440\u043e\u0435\u043a\u0442")
        assertEquals(listOf(n1.id), cyrillicNotes.map { it.id })

        assertTrue(repo.findNotesByTag("   ").isEmpty())
        assertTrue(repo.findNotesByTag("#nonexistent").isEmpty())
    }
}
