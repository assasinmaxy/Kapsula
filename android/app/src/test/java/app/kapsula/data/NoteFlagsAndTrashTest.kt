package app.kapsula.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import app.kapsula.ui.MdBlock
import app.kapsula.ui.BlockKind
import app.kapsula.ui.MarkdownDocument
import kotlinx.coroutines.flow.first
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoteFlagsAndTrashTest {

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
    fun pinnedNotesSortBeforeOthersInFolderListing() = runBlocking {
        val older = repo.createNote(null, "Older Pinned", "a")
        Thread.sleep(5)
        val newer = repo.createNote(null, "Newer Plain", "b")
        repo.setPinned(older.id, true)
        val listed = repo.observeNotes(null).first()
        assertEquals(listOf("Older Pinned", "Newer Plain"), listed.map { it.title })
        assertTrue(listed[0].pinned)
        assertFalse(listed[1].pinned)
        assertEquals(newer.id, listed[1].id)
    }

    @Test
    fun favoriteToggleReflectsInFavoritesStream() = runBlocking {
        val note = repo.createNote(null, "Star me", "content")
        assertTrue(repo.observeFavorites().first().isEmpty())
        repo.setFavorite(note.id, true)
        val favorites = repo.observeFavorites().first()
        assertEquals(1, favorites.size)
        assertEquals(note.id, favorites[0].id)
        assertTrue(favorites[0].favorite)
        repo.setFavorite(note.id, false)
        assertTrue(repo.observeFavorites().first().isEmpty())
    }

    @Test
    fun readOnlyFlagPersistsAndIsReturnedOnRead() = runBlocking {
        val note = repo.createNote(null, "Protected", "body")
        repo.setReadOnly(note.id, true)
        assertTrue(repo.getNote(note.id)!!.readOnly)
        // Content updates keep the flag.
        val updated = repo.updateNote(note.id, "Protected", "updated body")!!
        assertTrue(updated.readOnly)
        assertTrue(repo.getNote(note.id)!!.readOnly)
        repo.setReadOnly(note.id, false)
        assertFalse(repo.getNote(note.id)!!.readOnly)
    }

    @Test
    fun deletedNoteCanBeRestoredFromTrashWithContentIntact() = runBlocking {
        val note = repo.createNote(null, "Keep me", "precious text")
        repo.deleteNote(note.id)
        assertTrue(repo.observeNotes(null).first().isEmpty())
        repo.restoreNote(note.id)
        val restored = repo.observeNotes(null).first()
        assertEquals(1, restored.size)
        assertEquals("Keep me", restored[0].title)
        assertEquals("precious text", restored[0].content)
    }

    @Test
    fun blockLocksAreStoredPerBlockKeyAndCanBeCleared() = runBlocking {
        val note = repo.createNote(null, "Blocks", "Line A\n\nLine B")
        val keyA = MarkdownDocument.blockKey(MdBlock(BlockKind.PARAGRAPH, text = "Line A"))
        val keyB = MarkdownDocument.blockKey(MdBlock(BlockKind.PARAGRAPH, text = "Line B"))
        repo.setBlockLock(note.id, keyA, true)
        repo.setBlockLock(note.id, keyB, true)
        val stored = repo.getBlockLockKeys(note.id)
        assertTrue(stored.contains(keyA))
        assertTrue(stored.contains(keyB))
        repo.setBlockLock(note.id, keyA, false)
        assertEquals(setOf(keyB), repo.getBlockLockKeys(note.id))
        repo.clearBlockLocks(note.id)
        assertTrue(repo.getBlockLockKeys(note.id).isEmpty())
    }

    @Test
    fun localFlagsSurviveUpdateAndSearchStillFindsEncryptedContent() = runBlocking {
        val note = repo.createNote(null, "Searchable", "unique token inside")
        repo.setPinned(note.id, true)
        repo.setFavorite(note.id, true)
        val found = repo.searchNotes("unique token")
        assertEquals(1, found.size)
        assertTrue(found[0].pinned)
        assertTrue(found[0].favorite)
    }

    @Test
    fun deletingFolderCanBeUndoneRestoringFolderAndItsNotes() = runBlocking {
        val folder = repo.createFolder(null, "Projects")
        val note = repo.createNote(folder.id, "Plan", "body")
        repo.deleteFolderRecursive(folder.id)
        assertTrue(repo.observeFolders(null).first().isEmpty())
        assertTrue(repo.observeNotes(folder.id).first().isEmpty())

        repo.restoreDeletedFolder(folder.id)
        val folders = repo.observeFolders(null).first()
        assertEquals(listOf("Projects"), folders.map { it.name })
        val notes = repo.observeNotes(folder.id).first()
        assertEquals(listOf(note.id), notes.map { it.id })
        assertEquals("body", notes[0].content)
    }

    @Test
    fun audioAttachmentIsEncryptedOnDiskAndLoadsBack() = runBlocking {
        val note = repo.createNote(null, "Voice", "")
        val audio = byteArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13)
        val att = repo.addAudioAttachment(note.id, audio, "voice.m4a", "audio/mp4")
        assertEquals("audio/mp4", att.mimeType)
        val loaded = repo.loadAttachmentBytes(att.id)
        assertTrue(loaded != null && loaded.contentEquals(audio))
        // Stored ciphertext must differ from plaintext bytes.
        val onDisk = java.io.File(context.filesDir, "attachments/${att.id}.enc").readBytes()
        assertFalse(onDisk.contentEquals(audio))
        assertTrue(onDisk.size > audio.size)
    }

    @Test
    fun newNoteCanStartWithEmptyParagraphContent() = runBlocking {
        val note = repo.createNote(null, "Fresh", "")
        assertEquals("", note.content)
        val parsed = app.kapsula.ui.MarkdownDocument.parse(note.content)
        assertTrue(parsed.isEmpty())
    }

    @Test
    fun duplicateNoteTitlesInSameFolderGetNextNumberSuffix() = runBlocking {
        val folderA = repo.createFolder(null, "Work")
        val n0 = repo.createNote(null, "Note", "a")
        val n1 = repo.createNote(null, "Note", "b")
        val n2 = repo.createNote(null, "Note", "c")
        assertEquals("Note", n0.title)
        assertEquals("Note1", n1.title)
        assertEquals("Note2", n2.title)

        // Different folder keeps its own namespace.
        val inFolderA = repo.createNote(folderA.id, "Note", "d")
        assertEquals("Note", inFolderA.title)

        // Editing an existing note keeps its own name, while colliding with another
        // note in the same folder picks the next free number (Note2 is now free because n2 itself was Note2, or Note3 when occupied).
        val kept = repo.updateNote(n1.id, "Note1", "b2")!!
        assertEquals("Note1", kept.title)
        val n3 = repo.createNote(null, "Note3", "x")
        assertEquals("Note3", n3.title)
        val renamed = repo.updateNote(n2.id, "Note", "c2")!!
        // n2 itself was "Note2" (excluded from collision check), so "Note2" is the lowest free slot.
        assertEquals("Note2", renamed.title)
        // Changing n0's title to "Note1" (held by n1) picks "Note4" (since Note1, Note2, Note3 exist).
        val renamed0 = repo.updateNote(n0.id, "Note", "a2")!!
        assertEquals("Note", renamed0.title)
        val renamedColliding = repo.updateNote(n0.id, "Note1", "a3")!!
        assertEquals("Note11", renamedColliding.title)
    }
}
