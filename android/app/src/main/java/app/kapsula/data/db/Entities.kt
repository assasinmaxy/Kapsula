package app.kapsula.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "folders",
    indices = [Index("parentId"), Index("dirty")]
)
data class FolderEntity(
    @PrimaryKey val id: String,
    val parentId: String?,
    val encryptedName: String,
    val depth: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean = false,
    val version: Int = 1,
    val baseVersion: Int? = null,
    val dirty: Boolean = true,
    /** Local timestamp when the row was moved to trash; null while active. */
    val deletedAt: Long? = null
)

@Entity(
    tableName = "notes",
    indices = [Index("folderId"), Index("dirty")]
)
data class NoteEntity(
    @PrimaryKey val id: String,
    val folderId: String?,
    val encryptedTitle: String,
    val encryptedContent: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean = false,
    val version: Int = 1,
    val baseVersion: Int? = null,
    val dirty: Boolean = true,
    val pinned: Boolean = false,
    val favorite: Boolean = false,
    val readOnly: Boolean = false,
    /** Local timestamp when the row was moved to trash; null while active. */
    val deletedAt: Long? = null
)

@Entity(
    tableName = "block_locks",
    primaryKeys = ["noteId", "blockHash"]
)
data class BlockLockEntity(
    val noteId: String,
    val blockHash: String,
    val createdAt: Long
)

@Entity(
    tableName = "note_backups",
    indices = [Index("noteId"), Index("dirty")]
)
data class BackupEntity(
    @PrimaryKey val id: String,
    val noteId: String,
    val encryptedTitle: String,
    val encryptedContent: String,
    val createdAt: Long,
    val deleted: Boolean = false,
    val dirty: Boolean = true
)

@Entity(
    tableName = "attachments",
    indices = [Index("noteId"), Index("dirty")]
)
data class AttachmentEntity(
    @PrimaryKey val id: String,
    val noteId: String,
    val mimeType: String,
    val encryptedFileName: String,
    val createdAt: Long,
    val deleted: Boolean = false,
    val dirty: Boolean = true,
    /** Local timestamp when the row was moved to trash; null while active. */
    val deletedAt: Long? = null
)

@Entity(tableName = "note_templates")
data class TemplateEntity(
    @PrimaryKey val id: String,
    val encryptedName: String,
    val encryptedTitlePattern: String,
    val encryptedContent: String,
    val createdAt: Long,
    val updatedAt: Long
)
