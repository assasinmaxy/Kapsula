package app.kapsula.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.crypto.OpenSslCrypto
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class MoveOperationsTest {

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
    fun moveNotesToRootUpdatesFolderIdAndVersionFields() = runTest {
        val folder = repo.createFolder(null, "Work")
        val note = repo.createNote(folder.id, "Spec", "body")
        db.dao().markNoteSynced(note.id, 3)

        val moved = repo.moveNotes(listOf(note.id, note.id), null)

        assertEquals(1, moved)
        val updated = db.dao().getNoteById(note.id)!!
        assertNull(updated.folderId)
        assertTrue(updated.dirty)
        assertEquals(3, updated.baseVersion)
        assertEquals(4, updated.version)
        assertEquals(listOf(note.id), repo.observeNotes(null).first().map { it.id })
        assertTrue(repo.observeNotes(folder.id).first().isEmpty())
    }

    @Test
    fun moveNotesBetweenFoldersMovesMultipleDeduplicatedNotes() = runTest {
        val src = repo.createFolder(null, "Inbox")
        val dst = repo.createFolder(null, "Archive")
        val n1 = repo.createNote(src.id, "One", "a")
        val n2 = repo.createNote(null, "Two", "b")
        db.dao().markNoteSynced(n1.id, 1)
        db.dao().markNoteSynced(n2.id, 2)

        val moved = repo.moveNotes(listOf(n1.id, n2.id, n1.id), dst.id)

        assertEquals(2, moved)
        val e1 = db.dao().getNoteById(n1.id)!!
        val e2 = db.dao().getNoteById(n2.id)!!
        assertEquals(dst.id, e1.folderId)
        assertEquals(dst.id, e2.folderId)
        assertEquals(1, e1.baseVersion)
        assertEquals(2, e1.version)
        assertEquals(2, e2.baseVersion)
        assertEquals(3, e2.version)
        assertTrue(e1.dirty)
        assertTrue(e2.dirty)
    }

    @Test
    fun moveNotesResolvesTitleCollisionsInTargetFolder() = runTest {
        val folderA = repo.createFolder(null, "Folder A")
        val folderB = repo.createFolder(null, "Folder B")
        val existingInB = repo.createNote(folderB.id, "Meeting", "existing")
        val fromA = repo.createNote(folderA.id, "Meeting", "from A")
        val fromRoot = repo.createNote(null, "Meeting", "from root")

        val moved = repo.moveNotes(listOf(fromA.id, fromRoot.id), folderB.id)

        assertEquals(2, moved)
        assertEquals("Meeting", repo.getNote(existingInB.id)?.title)
        assertEquals("Meeting1", repo.getNote(fromA.id)?.title)
        assertEquals("Meeting2", repo.getNote(fromRoot.id)?.title)
        assertEquals("Meeting1", crypto.decrypt(db.dao().getNoteById(fromA.id)!!.encryptedTitle))
        assertEquals("Meeting2", crypto.decrypt(db.dao().getNoteById(fromRoot.id)!!.encryptedTitle))
    }

    @Test
    fun moveNotesSkipsNoteAlreadyInTargetFolderWithoutBumpingVersion() = runTest {
        val folder = repo.createFolder(null, "Work")
        val noteInFolder = repo.createNote(folder.id, "Same", "body")
        val rootNote = repo.createNote(null, "Root", "body")
        db.dao().markNoteSynced(noteInFolder.id, 5)
        db.dao().markNoteSynced(rootNote.id, 2)

        assertEquals(0, repo.moveNotes(listOf(noteInFolder.id), folder.id))
        assertEquals(0, repo.moveNotes(listOf(rootNote.id), null))

        val folderEntity = db.dao().getNoteById(noteInFolder.id)!!
        assertFalse(folderEntity.dirty)
        assertEquals(5, folderEntity.version)
        assertEquals(5, folderEntity.baseVersion)

        val rootEntity = db.dao().getNoteById(rootNote.id)!!
        assertFalse(rootEntity.dirty)
        assertEquals(2, rootEntity.version)
        assertEquals(2, rootEntity.baseVersion)
    }

    @Test
    fun moveNotesIntoDeletedOrMissingTargetFolderReturnsZeroAndModifiesNothing() = runTest {
        val deletedFolder = repo.createFolder(null, "Trash Target")
        repo.deleteFolderRecursive(deletedFolder.id)
        val note = repo.createNote(null, "Keep", "text")
        db.dao().markNoteSynced(note.id, 4)

        assertEquals(0, repo.moveNotes(listOf(note.id), deletedFolder.id))
        assertEquals(0, repo.moveNotes(listOf(note.id), "non-existent-folder"))

        val after = db.dao().getNoteById(note.id)!!
        assertNull(after.folderId)
        assertFalse(after.dirty)
        assertEquals(4, after.version)
    }

    @Test
    fun moveNotesIgnoresDeletedNotes() = runTest {
        val dst = repo.createFolder(null, "Dest")
        val deletedNote = repo.createNote(null, "Old", "text")
        repo.deleteNote(deletedNote.id)

        val moved = repo.moveNotes(listOf(deletedNote.id, "missing-id"), dst.id)

        assertEquals(0, moved)
        assertTrue(db.dao().getNoteById(deletedNote.id)!!.deleted)
        assertNull(db.dao().getNoteById(deletedNote.id)!!.folderId)
    }

    @Test
    fun moveFoldersToRootAndUnderAnotherFolder() = runTest {
        val parent = repo.createFolder(null, "Parent")
        val child = repo.createFolder(parent.id, "Child")
        val other = repo.createFolder(null, "Other")
        db.dao().markFolderSynced(child.id, 2)

        val movedToOther = repo.moveFolders(listOf(child.id, child.id), other.id)
        assertEquals(1, movedToOther)

        val inOther = db.dao().getFolderById(child.id)!!
        assertEquals(other.id, inOther.parentId)
        assertEquals(1, inOther.depth)
        assertTrue(inOther.dirty)
        assertEquals(2, inOther.baseVersion)
        assertEquals(3, inOther.version)

        db.dao().markFolderSynced(child.id, 3)
        val movedToRoot = repo.moveFolders(listOf(child.id), null)
        assertEquals(1, movedToRoot)

        val atRoot = db.dao().getFolderById(child.id)!!
        assertNull(atRoot.parentId)
        assertEquals(0, atRoot.depth)
        assertTrue(atRoot.dirty)
        assertEquals(3, atRoot.baseVersion)
        assertEquals(4, atRoot.version)
    }

    @Test
    fun moveFoldersRejectsSelfAndDescendantCycles() = runTest {
        val root = repo.createFolder(null, "Root")
        val child = repo.createFolder(root.id, "Child")
        val grandChild = repo.createFolder(child.id, "GrandChild")
        db.dao().markFolderSynced(root.id, 1)
        db.dao().markFolderSynced(child.id, 1)
        db.dao().markFolderSynced(grandChild.id, 1)

        // Move into self
        assertEquals(0, repo.moveFolders(listOf(root.id), root.id))
        // Move into direct child
        assertEquals(0, repo.moveFolders(listOf(root.id), child.id))
        // Move into indirect descendant
        assertEquals(0, repo.moveFolders(listOf(root.id), grandChild.id))

        // Verify nothing changed
        val rootAfter = db.dao().getFolderById(root.id)!!
        assertNull(rootAfter.parentId)
        assertEquals(0, rootAfter.depth)
        assertFalse(rootAfter.dirty)
        assertEquals(1, rootAfter.version)
    }

    @Test
    fun moveFoldersRecalculatesDepthRecursivelyAndUpdatesVersions() = runTest {
        val target = repo.createFolder(null, "Target")
        val targetNested = repo.createFolder(target.id, "TargetNested") // depth 1

        val branch = repo.createFolder(null, "Branch") // depth 0
        val sub = repo.createFolder(branch.id, "Sub") // depth 1
        val deep = repo.createFolder(sub.id, "Deep") // depth 2

        db.dao().markFolderSynced(branch.id, 2)
        db.dao().markFolderSynced(sub.id, 3)
        db.dao().markFolderSynced(deep.id, 4)

        val moved = repo.moveFolders(listOf(branch.id), targetNested.id)

        assertEquals(1, moved)

        val branchAfter = db.dao().getFolderById(branch.id)!!
        assertEquals(targetNested.id, branchAfter.parentId)
        assertEquals(2, branchAfter.depth)
        assertTrue(branchAfter.dirty)
        assertEquals(2, branchAfter.baseVersion)
        assertEquals(3, branchAfter.version)

        val subAfter = db.dao().getFolderById(sub.id)!!
        assertEquals(branch.id, subAfter.parentId)
        assertEquals(3, subAfter.depth)
        assertTrue(subAfter.dirty)
        assertEquals(3, subAfter.baseVersion)
        assertEquals(4, subAfter.version)

        val deepAfter = db.dao().getFolderById(deep.id)!!
        assertEquals(sub.id, deepAfter.parentId)
        assertEquals(4, deepAfter.depth)
        assertTrue(deepAfter.dirty)
        assertEquals(4, deepAfter.baseVersion)
        assertEquals(5, deepAfter.version)
    }

    @Test
    fun moveFoldersHandlesAncestorAndDescendantBothSelectedCleanly() = runTest {
        val target = repo.createFolder(null, "Target") // depth 0
        val parent = repo.createFolder(null, "Parent") // depth 0
        val child = repo.createFolder(parent.id, "Child") // depth 1
        val grandChild = repo.createFolder(child.id, "GrandChild") // depth 2

        db.dao().markFolderSynced(parent.id, 1)
        db.dao().markFolderSynced(child.id, 1)
        db.dao().markFolderSynced(grandChild.id, 1)

        val moved = repo.moveFolders(listOf(parent.id, child.id), target.id)

        assertEquals(2, moved)

        val parentAfter = db.dao().getFolderById(parent.id)!!
        val childAfter = db.dao().getFolderById(child.id)!!
        val grandChildAfter = db.dao().getFolderById(grandChild.id)!!

        assertEquals(target.id, parentAfter.parentId)
        assertEquals(1, parentAfter.depth)
        assertEquals(target.id, childAfter.parentId)
        assertEquals(1, childAfter.depth)
        assertEquals(child.id, grandChildAfter.parentId)
        assertEquals(2, grandChildAfter.depth)
        assertTrue(parentAfter.dirty)
        assertTrue(childAfter.dirty)
        assertTrue(grandChildAfter.dirty)
        assertEquals(2, parentAfter.version)
        assertEquals(2, childAfter.version)
        assertEquals(2, grandChildAfter.version)
    }

    @Test
    fun moveFoldersSkipsAlreadyInTargetAndRejectsDeletedOrMissingTarget() = runTest {
        val parent = repo.createFolder(null, "Parent")
        val child = repo.createFolder(parent.id, "Child")
        val deletedTarget = repo.createFolder(null, "Deleted")
        repo.deleteFolderRecursive(deletedTarget.id)
        db.dao().markFolderSynced(child.id, 5)

        assertEquals(0, repo.moveFolders(listOf(child.id), parent.id))
        assertEquals(0, repo.moveFolders(listOf(child.id), deletedTarget.id))
        assertEquals(0, repo.moveFolders(listOf(child.id), "missing-folder"))

        val childAfter = db.dao().getFolderById(child.id)!!
        assertEquals(parent.id, childAfter.parentId)
        assertEquals(1, childAfter.depth)
        assertFalse(childAfter.dirty)
        assertEquals(5, childAfter.version)
    }
}
