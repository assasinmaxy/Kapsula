package app.kapsula.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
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

    @Query("SELECT * FROM notes WHERE deleted = 0 AND folderId IS NULL")
    suspend fun getActiveRootNotes(): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE deleted = 0 AND folderId = :folderId")
    suspend fun getActiveFolderNotes(folderId: String): List<NoteEntity>

    @Query("SELECT * FROM folders WHERE deleted = 0")
    suspend fun getAllActiveFolders(): List<FolderEntity>

    @Query("SELECT * FROM folders WHERE deleted = 0 ORDER BY updatedAt DESC")
    fun observeAllActiveFolders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM notes WHERE deleted = 0")
    suspend fun getAllActiveNotes(): List<NoteEntity>

    @Query("SELECT * FROM note_backups WHERE deleted = 0")
    suspend fun getAllActiveBackups(): List<BackupEntity>

    @Query("SELECT * FROM attachments WHERE deleted = 0")
    suspend fun getAllActiveAttachments(): List<AttachmentEntity>

    // Trash
    /** Top-level trash entries: trashed rows whose parent folder is not itself in the trash. */
    @Query(
        """
        SELECT * FROM folders
        WHERE deleted = 1
          AND (parentId IS NULL OR parentId NOT IN (SELECT id FROM folders WHERE deleted = 1))
        ORDER BY COALESCE(deletedAt, updatedAt) DESC
        """
    )
    fun observeTrashedFolders(): Flow<List<FolderEntity>>

    @Query(
        """
        SELECT * FROM notes
        WHERE deleted = 1
          AND (folderId IS NULL OR folderId NOT IN (SELECT id FROM folders WHERE deleted = 1))
        ORDER BY COALESCE(deletedAt, updatedAt) DESC
        """
    )
    fun observeTrashedNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM folders WHERE deleted = 1 ORDER BY COALESCE(deletedAt, updatedAt) DESC")
    fun observeAllTrashedFolders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM notes WHERE deleted = 1 ORDER BY COALESCE(deletedAt, updatedAt) DESC")
    fun observeAllTrashedNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM folders WHERE deleted = 1 ORDER BY COALESCE(deletedAt, updatedAt) DESC")
    suspend fun getAllTrashedFolders(): List<FolderEntity>

    @Query("SELECT * FROM notes WHERE deleted = 1 ORDER BY COALESCE(deletedAt, updatedAt) DESC")
    suspend fun getAllTrashedNotes(): List<NoteEntity>

    @Query("SELECT * FROM folders WHERE id = :id")
    suspend fun getFolderById(id: String): FolderEntity?

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun getNoteById(id: String): NoteEntity?

    /** Children (folders and notes) of trashed folders, for the flat trash listing. */
    @Query("SELECT * FROM notes WHERE deleted = 1 AND folderId IN (SELECT id FROM folders WHERE deleted = 1) ORDER BY deletedAt DESC")
    suspend fun getNotesInsideTrashedFolders(): List<NoteEntity>

    @Query("SELECT * FROM folders WHERE deleted = 1 AND parentId IN (SELECT id FROM folders WHERE deleted = 1) ORDER BY deletedAt DESC")
    suspend fun getFoldersInsideTrashedFolders(): List<FolderEntity>

    @Query("SELECT * FROM folders WHERE deleted = 1 AND parentId = :folderId ORDER BY COALESCE(deletedAt, updatedAt) DESC")
    fun observeTrashedChildFolders(folderId: String): Flow<List<FolderEntity>>

    @Query("SELECT * FROM notes WHERE deleted = 1 AND folderId = :folderId ORDER BY COALESCE(deletedAt, updatedAt) DESC")
    fun observeTrashedFolderNotesDirect(folderId: String): Flow<List<NoteEntity>>

    @Query("SELECT * FROM attachments WHERE noteId = :noteId")
    suspend fun getAllAttachmentsForNote(noteId: String): List<AttachmentEntity>

    /** Marks a note's attachments as deleted (visible in trash until purge). */
    @Query("UPDATE attachments SET deleted = 1, deletedAt = :deletedAt, dirty = 1 WHERE noteId = :noteId AND deleted = 0")
    suspend fun markNoteAttachmentsDeleted(noteId: String, deletedAt: Long)

    /** Restores a note's trashed attachments (undo of [markNoteAttachmentsDeleted]). */
    @Query("UPDATE attachments SET deleted = 0, deletedAt = NULL, dirty = 1 WHERE noteId = :noteId AND deleted = 1 AND deletedAt IS NOT NULL")
    suspend fun restoreNoteAttachments(noteId: String)

    @Query("DELETE FROM folders WHERE id = :id")
    suspend fun hardDeleteFolder(id: String)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun hardDeleteNote(id: String)

    @Query("DELETE FROM note_backups WHERE noteId = :noteId")
    suspend fun hardDeleteBackupsForNote(noteId: String)

    @Query("DELETE FROM attachments WHERE noteId = :noteId")
    suspend fun hardDeleteAttachmentsForNote(noteId: String)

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

    @Query("UPDATE attachments SET encryptedFileName = :encryptedName, dirty = 1 WHERE id = :id")
    suspend fun renameAttachment(id: String, encryptedName: String)

    @Query("UPDATE attachments SET deleted = 1, deletedAt = :deletedAt, dirty = 1 WHERE id = :id")
    suspend fun markAttachmentDeleted(id: String, deletedAt: Long)

    // Sync
    @Query("SELECT * FROM folders WHERE dirty = 1")
    suspend fun getDirtyFolders(): List<FolderEntity>

    @Query("SELECT * FROM notes WHERE dirty = 1")
    suspend fun getDirtyNotes(): List<NoteEntity>

    @Query("SELECT * FROM note_backups WHERE dirty = 1")
    suspend fun getDirtyBackups(): List<BackupEntity>

    @Query("SELECT * FROM attachments WHERE dirty = 1")
    suspend fun getDirtyAttachments(): List<AttachmentEntity>

    @Query("SELECT COUNT(*) FROM folders WHERE dirty = 1")
    fun observeDirtyFolderCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM notes WHERE dirty = 1")
    fun observeDirtyNoteCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM note_backups WHERE dirty = 1")
    fun observeDirtyBackupCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM attachments WHERE dirty = 1")
    fun observeDirtyAttachmentCount(): Flow<Int>

    @Query(
        "SELECT (SELECT COUNT(*) FROM folders WHERE dirty = 1) + " +
            "(SELECT COUNT(*) FROM notes WHERE dirty = 1) + " +
            "(SELECT COUNT(*) FROM note_backups WHERE dirty = 1) + " +
            "(SELECT COUNT(*) FROM attachments WHERE dirty = 1)"
    )
    suspend fun getDirtyItemCount(): Int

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

    @Query("UPDATE folders SET dirty = 1")
    suspend fun markAllFoldersDirty()

    @Query("UPDATE notes SET dirty = 1")
    suspend fun markAllNotesDirty()

    @Query("UPDATE note_backups SET dirty = 1")
    suspend fun markAllBackupsDirty()

    @Query("UPDATE attachments SET dirty = 1")
    suspend fun markAllAttachmentsDirty()

    @Transaction
    suspend fun markAllDirtyForCloudResync() {
        markAllFoldersDirty()
        markAllNotesDirty()
        markAllBackupsDirty()
        markAllAttachmentsDirty()
    }

    // Templates (local only)
    @Query("SELECT * FROM note_templates ORDER BY updatedAt DESC")
    fun observeTemplates(): Flow<List<TemplateEntity>>

    @Query("SELECT * FROM note_templates ORDER BY updatedAt DESC")
    suspend fun getAllTemplates(): List<TemplateEntity>

    @Query("SELECT * FROM note_templates WHERE id = :id")
    suspend fun getTemplateById(id: String): TemplateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTemplate(template: TemplateEntity)

    @Query("DELETE FROM note_templates WHERE id = :id")
    suspend fun deleteTemplate(id: String)
}
