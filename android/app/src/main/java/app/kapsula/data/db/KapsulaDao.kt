package app.kapsula.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface KapsulaDao {

    @Query("SELECT * FROM folders WHERE deleted = 0 AND parentId IS NULL ORDER BY updatedAt DESC")
    fun observeRootFolders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders WHERE deleted = 0 AND parentId = :parentId ORDER BY updatedAt DESC")
    fun observeChildFolders(parentId: String): Flow<List<FolderEntity>>

    @Query("SELECT * FROM notes WHERE deleted = 0 AND folderId IS NULL ORDER BY pinned DESC, updatedAt DESC")
    fun observeRootNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE deleted = 0 AND folderId = :folderId ORDER BY pinned DESC, updatedAt DESC")
    fun observeFolderNotes(folderId: String): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE deleted = 0 AND favorite = 1 ORDER BY pinned DESC, updatedAt DESC")
    fun observeFavoriteNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM folders WHERE deleted = 0")
    suspend fun getAllActiveFolders(): List<FolderEntity>

    @Query("SELECT * FROM notes WHERE deleted = 0")
    suspend fun getAllActiveNotes(): List<NoteEntity>

    @Query("SELECT * FROM note_backups WHERE deleted = 0")
    suspend fun getAllActiveBackups(): List<BackupEntity>

    @Query("SELECT * FROM attachments WHERE deleted = 0")
    suspend fun getAllActiveAttachments(): List<AttachmentEntity>

    @Query("SELECT * FROM folders WHERE id = :id")
    suspend fun getFolderById(id: String): FolderEntity?

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun getNoteById(id: String): NoteEntity?

    @Query("SELECT COUNT(*) FROM notes WHERE deleted = 0 AND folderId IS NULL")
    suspend fun countRootNotes(): Int

    @Query("SELECT COUNT(*) FROM notes WHERE deleted = 0 AND folderId = :folderId")
    suspend fun countNotesInFolder(folderId: String): Int

    @Query("SELECT COUNT(*) FROM folders WHERE deleted = 0 AND parentId IS NULL")
    suspend fun countRootFolders(): Int

    @Query("SELECT COUNT(*) FROM folders WHERE deleted = 0 AND parentId = :parentId")
    suspend fun countSubfolders(parentId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFolder(folder: FolderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFolders(folders: List<FolderEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNote(note: NoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNotes(notes: List<NoteEntity>)

    // Backups
    @Query("SELECT * FROM note_backups WHERE noteId = :noteId AND deleted = 0 ORDER BY createdAt DESC")
    suspend fun getBackupsForNote(noteId: String): List<BackupEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBackup(backup: BackupEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBackups(backups: List<BackupEntity>)

    @Query("UPDATE note_backups SET deleted = 1, dirty = 1 WHERE id IN (:ids)")
    suspend fun markBackupsDeleted(ids: List<String>)

    // Attachments
    @Query("SELECT * FROM attachments WHERE noteId = :noteId AND deleted = 0 ORDER BY createdAt ASC")
    suspend fun getAttachmentsForNote(noteId: String): List<AttachmentEntity>

    @Query("SELECT * FROM attachments WHERE id = :id")
    suspend fun getAttachmentById(id: String): AttachmentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAttachment(attachment: AttachmentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAttachments(attachments: List<AttachmentEntity>)

    @Query("UPDATE attachments SET deleted = 1, dirty = 1 WHERE id = :id")
    suspend fun markAttachmentDeleted(id: String)

    // Sync
    @Query("SELECT * FROM folders WHERE dirty = 1")
    suspend fun getDirtyFolders(): List<FolderEntity>

    @Query("SELECT * FROM notes WHERE dirty = 1")
    suspend fun getDirtyNotes(): List<NoteEntity>

    @Query("SELECT * FROM note_backups WHERE dirty = 1")
    suspend fun getDirtyBackups(): List<BackupEntity>

    @Query("SELECT * FROM attachments WHERE dirty = 1")
    suspend fun getDirtyAttachments(): List<AttachmentEntity>

    @Query("UPDATE folders SET dirty = 0, version = :version, baseVersion = :version WHERE id = :id")
    suspend fun markFolderSynced(id: String, version: Int)

    @Query("UPDATE notes SET dirty = 0, version = :version, baseVersion = :version WHERE id = :id")
    suspend fun markNoteSynced(id: String, version: Int)

    // Block read-only locks
    @Query("SELECT * FROM block_locks WHERE noteId = :noteId")
    suspend fun getBlockLocks(noteId: String): List<BlockLockEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBlockLock(lock: BlockLockEntity)

    @Query("DELETE FROM block_locks WHERE noteId = :noteId AND blockHash = :blockHash")
    suspend fun deleteBlockLock(noteId: String, blockHash: String)

    @Query("DELETE FROM block_locks WHERE noteId = :noteId")
    suspend fun deleteBlockLocks(noteId: String)

    @Query("UPDATE note_backups SET dirty = 0 WHERE id IN (:ids)")
    suspend fun markBackupsSynced(ids: List<String>)

    @Query("UPDATE attachments SET dirty = 0 WHERE id IN (:ids)")
    suspend fun markAttachmentsSynced(ids: List<String>)
}
