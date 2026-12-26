package app.kapsula.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.AttachmentEntity
import app.kapsula.data.db.BackupEntity
import app.kapsula.data.db.FolderEntity
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.db.NoteEntity
import app.kapsula.data.repo.SyncStatus
import app.kapsula.data.repo.VaultRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SeamlessSyncTest {

    private lateinit var context: Context
    private lateinit var db: KapsulaDatabase
    private lateinit var crypto: CryptoManager
    private var clockMs: Long = 0L
    private var enqueueCount: Int = 0
    private lateinit var repo: VaultRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, KapsulaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        crypto = CryptoManager(context)
        crypto.selfHostedSyncEnabled = false
        crypto.cloudSyncEnabled = false
        crypto.syncEnabled = false
        crypto.serverUrl = ""
        crypto.clearCloudAuth()
        clockMs = 0L
        enqueueCount = 0
        repo = VaultRepository(
            context = context,
            crypto = crypto,
            db = db,
            syncThrottle = SyncThrottle(minIntervalMs = 20_000L, nowMs = { clockMs }),
            enqueueKeepSync = { enqueueCount += 1 }
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun syncThrottleAllowsFirstSuppressesInsideWindowAllowsAfterWindow() {
        var now = 0L
        val throttle = SyncThrottle(minIntervalMs = 20_000L, nowMs = { now })

        assertTrue(throttle.shouldRun())
        now = 5_000L
        assertFalse(throttle.shouldRun())
        now = 19_999L
        assertFalse(throttle.shouldRun())
        now = 20_000L
        assertTrue(throttle.shouldRun())

        now = 21_000L
        assertFalse(throttle.shouldRun())
        throttle.reset()
        assertTrue(throttle.shouldRun())
    }

    @Test
    fun requestSyncIfConfiguredSkipsWhenOffAndEnqueuesWhenConfigured() {
        assertFalse(repo.requestSyncIfConfigured())
        assertEquals(0, enqueueCount)

        crypto.selfHostedSyncEnabled = true
        crypto.cloudSyncEnabled = false
        crypto.syncEnabled = true
        crypto.serverUrl = "https://example.com"

        assertTrue(repo.requestSyncIfConfigured())
        assertEquals(1, enqueueCount)
    }

    @Test
    fun requestSyncThrottledSkipsWhenOffWithoutConsumingThrottleSlot() {
        assertFalse(repo.requestSyncThrottled())
        assertEquals(0, enqueueCount)

        crypto.selfHostedSyncEnabled = true
        crypto.cloudSyncEnabled = false
        crypto.syncEnabled = true
        crypto.serverUrl = "https://example.com"

        // First call after enabling sync still succeeds immediately.
        assertTrue(repo.requestSyncThrottled())
        assertEquals(1, enqueueCount)

        clockMs = 10_000L
        assertFalse(repo.requestSyncThrottled())
        assertEquals(1, enqueueCount)

        clockMs = 20_000L
        assertTrue(repo.requestSyncThrottled())
        assertEquals(2, enqueueCount)
    }

    @Test
    fun unsyncedDirtyCountReflectsAllEntityTypesAndClearsAfterSynced() = runBlocking {
        val dao = db.dao()
        assertEquals(0, repo.getUnsyncedCount())
        assertEquals(0, repo.observeUnsyncedCount().first())

        dao.upsertFolder(
            FolderEntity(
                id = "f1",
                parentId = null,
                encryptedName = "enc",
                depth = 0,
                createdAt = 1L,
                updatedAt = 1L,
                dirty = true
            )
        )
        dao.upsertNote(
            NoteEntity(
                id = "n1",
                folderId = "f1",
                encryptedTitle = "enc",
                encryptedContent = "enc",
                createdAt = 1L,
                updatedAt = 1L,
                dirty = true
            )
        )
        dao.upsertBackup(
            BackupEntity(
                id = "b1",
                noteId = "n1",
                encryptedTitle = "enc",
                encryptedContent = "enc",
                createdAt = 1L,
                dirty = true
            )
        )
        dao.upsertAttachment(
            AttachmentEntity(
                id = "a1",
                noteId = "n1",
                mimeType = "image/png",
                encryptedFileName = "enc",
                createdAt = 1L,
                dirty = true
            )
        )

        assertEquals(4, repo.getUnsyncedCount())
        assertEquals(4, repo.observeUnsyncedCount().first())

        dao.markFolderSynced("f1", 1)
        dao.markNoteSynced("n1", 1)
        dao.markBackupsSynced(listOf("b1"))
        dao.markAttachmentsSynced(listOf("a1"))

        assertEquals(0, repo.getUnsyncedCount())
        assertEquals(0, repo.observeUnsyncedCount().first())
    }

    @Test
    fun catchUpSyncSkipsWhenOffOrCleanAndTriggersWhenDirty() = runBlocking {
        val dao = db.dao()
        dao.upsertNote(
            NoteEntity(
                id = "n1",
                folderId = null,
                encryptedTitle = "enc",
                encryptedContent = "enc",
                createdAt = 1L,
                updatedAt = 1L,
                dirty = true
            )
        )

        // Sync off -> skips even with dirty records.
        assertFalse(repo.enqueueCatchUpSyncIfDirty())
        assertEquals(0, enqueueCount)

        // Sync configured + dirty > 0 -> enqueues catch-up sync.
        crypto.selfHostedSyncEnabled = true
        crypto.cloudSyncEnabled = false
        crypto.syncEnabled = true
        crypto.serverUrl = "https://example.com"
        assertTrue(repo.enqueueCatchUpSyncIfDirty())
        assertEquals(1, enqueueCount)

        // Clean -> does not enqueue.
        dao.markNoteSynced("n1", 1)
        assertFalse(repo.enqueueCatchUpSyncIfDirty())
        assertEquals(1, enqueueCount)
    }

    @Test
    fun syncStatusTransitionsOnSuccessAndFailure() = runBlocking {
        assertEquals(SyncStatus.Idle, repo.syncStatus.value)
        assertNull(repo.lastSyncError.value)

        var sawSyncingOnSuccess = false
        val ok = repo.runTrackedSync {
            sawSyncingOnSuccess = repo.syncStatus.value == SyncStatus.Syncing
            Result.success(Unit)
        }
        assertTrue(ok.isSuccess)
        assertTrue(sawSyncingOnSuccess)
        assertEquals(SyncStatus.Idle, repo.syncStatus.value)
        assertNull(repo.lastSyncError.value)
        assertTrue(repo.lastSyncAt.value > 0L)

        var sawSyncingOnFailure = false
        val fail = repo.runTrackedSync {
            sawSyncingOnFailure = repo.syncStatus.value == SyncStatus.Syncing
            Result.failure(IllegalStateException("network down"))
        }
        assertTrue(fail.isFailure)
        assertTrue(sawSyncingOnFailure)
        assertEquals(SyncStatus.Error("network down"), repo.syncStatus.value)
        assertEquals("network down", repo.lastSyncError.value)

        // Recovery clears error back to Idle.
        repo.runTrackedSync { Result.success(Unit) }
        assertEquals(SyncStatus.Idle, repo.syncStatus.value)
        assertNull(repo.lastSyncError.value)
    }
}
