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

    @Test
    fun deletedFolderAppearsInTrashWithAccurateChildCountAndBrowsableChildren() = runBlocking {
        val parent = repo.createFolder(null, "Work")
        val sub = repo.createFolder(parent.id, "Specs")
        val parentNote = repo.createNote(parent.id, "Overview", "overview text")
        val subNote = repo.createNote(sub.id, "Draft", "draft text")

        repo.deleteFolderRecursive(parent.id)

        val rootTrash = repo.observeTrash().first()
        assertEquals(listOf("Work"), rootTrash.map { it.title })
        assertTrue(rootTrash[0].isFolder)
        assertEquals(2, rootTrash[0].childCount)

        val insideParent = repo.observeTrashFolderContents(parent.id).first()
        assertEquals(setOf("Specs", "Overview"), insideParent.map { it.title }.toSet())
        val subEntry = insideParent.first { it.id == sub.id }
        assertTrue(subEntry.isFolder)
        assertEquals(1, subEntry.childCount)
        assertEquals(parentNote.id, insideParent.first { !it.isFolder }.id)

        val insideSub = repo.observeTrashFolderContents(sub.id).first()
        assertEquals(listOf(subNote.id), insideSub.map { it.id })
        assertFalse(insideSub[0].isFolder)

        assertEquals(null, repo.trashFolderParentId(parent.id))
        assertEquals(parent.id, repo.trashFolderParentId(sub.id))
        assertEquals(
            listOf(parent.id to "Work", sub.id to "Specs"),
            repo.trashFolderBreadcrumbs(sub.id).map { it.id to it.name }
        )
    }

    @Test
    fun noteDeletedBeforeItsFolderIsShownInsideFolderAndNotDuplicatedAtRoot() = runBlocking {
        val folder = repo.createFolder(null, "Archive")
        val earlyNote = repo.createNote(folder.id, "Old Note", "old")
        repo.deleteNote(earlyNote.id)
        // Before folder is deleted, note appears at trash root.
        assertEquals(listOf(earlyNote.id), repo.observeTrash().first().map { it.id })

        repo.deleteFolderRecursive(folder.id)

        // After folder is deleted, only the folder appears at trash root; note is inside it.
        val rootTrash = repo.observeTrash().first()
        assertEquals(listOf(folder.id), rootTrash.map { it.id })
        assertEquals(1, rootTrash[0].childCount)

        val insideFolder = repo.observeTrashFolderContents(folder.id).first()
        assertEquals(listOf(earlyNote.id), insideFolder.map { it.id })
    }

    @Test
    fun deletedFolderWithoutDeletedAtStillAppearsInTrash() = runBlocking {
        val folder = repo.createFolder(null, "SyncedDeleted")
        val existing = db.dao().getFolderById(folder.id)!!
        db.dao().upsertFolder(existing.copy(deleted = true, deletedAt = null))

        val rootTrash = repo.observeTrash().first()
        assertEquals(listOf(folder.id), rootTrash.map { it.id })
        assertTrue(rootTrash[0].isFolder)
    }

    @Test
    fun restoreAndPurgeFromTrashHandleFolderSubtrees() = runBlocking {
        val parent = repo.createFolder(null, "RestoreMe")
        val sub = repo.createFolder(parent.id, "Sub")
        val note = repo.createNote(sub.id, "Inner", "secret")
        repo.deleteFolderRecursive(parent.id)

        assertTrue(repo.restoreFromTrash(parent.id))
        assertTrue(repo.observeTrash().first().isEmpty())
        assertEquals(listOf(parent.id), repo.observeFolders(null).first().map { it.id })
        assertEquals(listOf(sub.id), repo.observeFolders(parent.id).first().map { it.id })
        assertEquals(listOf(note.id), repo.observeNotes(sub.id).first().map { it.id })

        // Delete again and permanently purge.
        repo.deleteFolderRecursive(parent.id)
        assertTrue(repo.purgeFromTrash(parent.id))
        assertTrue(repo.observeTrash().first().isEmpty())
        assertEquals(null, db.dao().getFolderById(parent.id))
        assertEquals(null, db.dao().getFolderById(sub.id))
        assertEquals(null, db.dao().getNoteById(note.id))
    }

    @Test
    fun getNoteIncludingDeletedReturnsTrashedNoteWhileGetNoteIgnoresIt() = runBlocking {
        val note = repo.createNote(null, "Secret Draft", "line 1\n\n**bold** line 2")
        assertEquals("Secret Draft", repo.getNote(note.id)?.title)
        assertEquals("Secret Draft", repo.getNoteIncludingDeleted(note.id)?.title)

        repo.deleteNote(note.id)

        // Active lookup must still hide deleted notes.
        assertEquals(null, repo.getNote(note.id))
        // Trash-aware lookup returns decrypted title and content.
        val trashed = repo.getNoteIncludingDeleted(note.id)
        assertEquals("Secret Draft", trashed?.title)
        assertEquals("line 1\n\n**bold** line 2", trashed?.content)
        // Missing id returns null.
        assertEquals(null, repo.getNoteIncludingDeleted("non-existent-id"))
    }

    @Test
    fun getAllAttachmentsForNoteReturnsSoftDeletedAttachmentsForTrashedNote() = runBlocking {
        val note = repo.createNote(null, "With Attachment", "body")
        val att = repo.addImageAttachment(note.id, byteArrayOf(1, 2, 3), "photo.jpg", "image/jpeg")

        repo.deleteNote(note.id)

        // Active attachment query excludes soft-deleted attachments.
        assertTrue(repo.getAttachmentsForNote(note.id).isEmpty())
        // Trash preview query still finds the soft-deleted attachment.
        val allAtts = repo.getAllAttachmentsForNote(note.id)
        assertEquals(1, allAtts.size)
        assertEquals(att.id, allAtts[0].id)
        assertEquals("photo.jpg", allAtts[0].fileName)
    }
}
