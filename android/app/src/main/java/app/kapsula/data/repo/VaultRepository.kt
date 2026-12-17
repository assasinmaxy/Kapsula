package app.kapsula.data.repo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import app.kapsula.R
import app.kapsula.crypto.CryptoManager
import app.kapsula.crypto.OpenSslCrypto
import app.kapsula.data.db.AttachmentEntity
import app.kapsula.data.db.BackupEntity
import app.kapsula.data.db.BlockLockEntity
import app.kapsula.data.db.FolderEntity
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.db.NoteEntity
import app.kapsula.sync.SyncWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

data class FolderItem(
    val id: String,
    val parentId: String?,
    val name: String,
    val depth: Int,
    val createdAt: Long,
    val updatedAt: Long
)

data class NoteItem(
    val id: String,
    val folderId: String?,
    val title: String,
    val content: String,
    val createdAt: Long,
    val updatedAt: Long,
    val version: Int,
    val pinned: Boolean = false,
    val favorite: Boolean = false,
    val readOnly: Boolean = false
)

data class BackupItem(
    val id: String,
    val noteId: String,
    val title: String,
    val content: String,
    val createdAt: Long
)

data class AttachmentItem(
    val id: String,
    val noteId: String,
    val mimeType: String,
    val fileName: String,
    val createdAt: Long
)

data class ImportSnapshotResult(
    val foldersImported: Int,
    val notesImported: Int,
    val backupsImported: Int,
    val attachmentsImported: Int
)

class LimitExceededException(message: String) : IllegalStateException(message)
class SnapshotPasswordRequiredException(message: String) : IllegalStateException(message)
class SnapshotDecryptionException(message: String) : IllegalArgumentException(message)

class VaultRepository(
    private val context: Context,
    private val crypto: CryptoManager,
    private val db: KapsulaDatabase
) {
    private val dao = db.dao()
    private val syncMutex = Mutex()
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private fun attachmentsDir(): File {
        return File(context.filesDir, "attachments").apply { mkdirs() }
    }

    private fun attachmentFile(id: String): File = File(attachmentsDir(), "$id.enc")

    fun observeFolders(parentId: String?): Flow<List<FolderItem>> {
        val source = if (parentId == null) dao.observeRootFolders() else dao.observeChildFolders(parentId)
        val untitled = context.getString(R.string.untitled)
        return source.map { list ->
            list.map {
                FolderItem(
                    id = it.id,
                    parentId = it.parentId,
                    name = safeDecrypt(it.encryptedName, untitled),
                    depth = it.depth,
                    createdAt = it.createdAt,
                    updatedAt = it.updatedAt
                )
            }
        }
    }

    fun observeNotes(folderId: String?): Flow<List<NoteItem>> {
        val source = if (folderId == null) dao.observeRootNotes() else dao.observeFolderNotes(folderId)
        val untitled = context.getString(R.string.untitled)
        return source.map { list ->
            list.map {
                NoteItem(
                    id = it.id,
                    folderId = it.folderId,
                    title = safeDecrypt(it.encryptedTitle, untitled),
                    content = safeDecrypt(it.encryptedContent, ""),
                    createdAt = it.createdAt,
                    updatedAt = it.updatedAt,
                    version = it.version,
                    pinned = it.pinned,
                    favorite = it.favorite,
                    readOnly = it.readOnly
                )
            }
        }
    }

    fun observeFavorites(): Flow<List<NoteItem>> {
        val untitled = context.getString(R.string.untitled)
        return dao.observeFavoriteNotes().map { list ->
            list.map {
                NoteItem(
                    id = it.id,
                    folderId = it.folderId,
                    title = safeDecrypt(it.encryptedTitle, untitled),
                    content = safeDecrypt(it.encryptedContent, ""),
                    createdAt = it.createdAt,
                    updatedAt = it.updatedAt,
                    version = it.version,
                    pinned = it.pinned,
                    favorite = it.favorite,
                    readOnly = it.readOnly
                )
            }
        }
    }

    suspend fun getFolder(id: String): FolderItem? = withContext(Dispatchers.IO) {
        val untitled = context.getString(R.string.untitled)
        dao.getFolderById(id)?.takeIf { !it.deleted }?.let {
            FolderItem(
                id = it.id,
                parentId = it.parentId,
                name = safeDecrypt(it.encryptedName, untitled),
                depth = it.depth,
                createdAt = it.createdAt,
                updatedAt = it.updatedAt
            )
        }
    }

    suspend fun getNote(id: String): NoteItem? = withContext(Dispatchers.IO) {
        val untitled = context.getString(R.string.untitled)
        dao.getNoteById(id)?.takeIf { !it.deleted }?.let {
            NoteItem(
                id = it.id,
                folderId = it.folderId,
                title = safeDecrypt(it.encryptedTitle, untitled),
                content = safeDecrypt(it.encryptedContent, ""),
                createdAt = it.createdAt,
                updatedAt = it.updatedAt,
                version = it.version,
                pinned = it.pinned,
                favorite = it.favorite,
                readOnly = it.readOnly
            )
        }
    }

    suspend fun createFolder(parentId: String?, name: String): FolderItem = withContext(Dispatchers.IO) {
        val trimmed = name.trim().ifEmpty { context.getString(R.string.new_folder) }
        val depth = if (parentId == null) {
            val count = dao.countRootFolders()
            if (count >= MAX_ITEMS_PER_FOLDER) {
                throw LimitExceededException(context.getString(R.string.err_root_folders_limit, MAX_ITEMS_PER_FOLDER))
            }
            0
        } else {
            val parent = dao.getFolderById(parentId)
                ?: throw IllegalArgumentException(context.getString(R.string.err_parent_folder_missing))
            val nextDepth = parent.depth + 1
            if (nextDepth >= MAX_FOLDER_DEPTH) {
                throw LimitExceededException(context.getString(R.string.err_max_depth, MAX_FOLDER_DEPTH))
            }
            val count = dao.countSubfolders(parentId)
            if (count >= MAX_ITEMS_PER_FOLDER) {
                throw LimitExceededException(context.getString(R.string.err_subfolders_limit, MAX_ITEMS_PER_FOLDER))
            }
            nextDepth
        }

        val now = System.currentTimeMillis()
        val entity = FolderEntity(
            id = UUID.randomUUID().toString(),
            parentId = parentId,
            encryptedName = crypto.encrypt(trimmed),
            depth = depth,
            createdAt = now,
            updatedAt = now,
            deleted = false,
            version = 1,
            baseVersion = null,
            dirty = true
        )
        dao.upsertFolder(entity)
        scheduleSync()
        FolderItem(entity.id, parentId, trimmed, depth, now, now)
    }

    suspend fun renameFolder(folderId: String, newName: String) = withContext(Dispatchers.IO) {
        val existing = dao.getFolderById(folderId) ?: return@withContext
        val trimmed = newName.trim().ifEmpty { return@withContext }
        dao.upsertFolder(
            existing.copy(
                encryptedName = crypto.encrypt(trimmed),
                updatedAt = System.currentTimeMillis(),
                baseVersion = existing.baseVersion ?: existing.version,
                version = existing.version + 1,
                dirty = true
            )
        )
        scheduleSync()
    }

    suspend fun deleteFolderRecursive(folderId: String) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val allFolders = dao.getAllActiveFolders()
        val allNotes = dao.getAllActiveNotes()

        val toDeleteFolders = mutableSetOf<String>()
        fun collect(fid: String) {
            toDeleteFolders.add(fid)
            allFolders.filter { it.parentId == fid }.forEach { collect(it.id) }
        }
        collect(folderId)

        val notesToDelete = allNotes.filter { it.folderId in toDeleteFolders }.map { it.id }.toSet()
        pendingDeletedFolders[folderId] = DeletedFolderSnapshot(toDeleteFolders, notesToDelete)

        val updatedFolders = allFolders.filter { it.id in toDeleteFolders }.map {
            it.copy(
                deleted = true,
                updatedAt = now,
                baseVersion = it.baseVersion ?: it.version,
                version = it.version + 1,
                dirty = true
            )
        }
        val updatedNotes = allNotes.filter { it.folderId in toDeleteFolders }.map {
            it.copy(
                deleted = true,
                updatedAt = now,
                baseVersion = it.baseVersion ?: it.version,
                version = it.version + 1,
                dirty = true
            )
        }
        dao.upsertFolders(updatedFolders)
        dao.upsertNotes(updatedNotes)
        scheduleSync()
    }

    /** Restores a folder subtree deleted by the most recent [deleteFolderRecursive] call. */
    suspend fun restoreDeletedFolder(folderId: String) = withContext(Dispatchers.IO) {
        val snapshot = pendingDeletedFolders.remove(folderId) ?: return@withContext
        val now = System.currentTimeMillis()
        val allFolders = dao.getAllActiveFolders()
        val allNotes = dao.getAllActiveNotes()
        // getAllActive* excludes deleted rows, so fetch deleted rows directly for restore.
        val foldersToRestore = snapshot.folderIds.mapNotNull { dao.getFolderById(it) }
            .filter { it.deleted }
            .map {
                it.copy(
                    deleted = false,
                    updatedAt = now,
                    baseVersion = it.baseVersion ?: it.version,
                    version = it.version + 1,
                    dirty = true
                )
            }
        val notesToRestore = snapshot.noteIds.mapNotNull { dao.getNoteById(it) }
            .filter { it.deleted }
            .map {
                it.copy(
                    deleted = false,
                    updatedAt = now,
                    baseVersion = it.baseVersion ?: it.version,
                    version = it.version + 1,
                    dirty = true
                )
            }
        dao.upsertFolders(foldersToRestore)
        dao.upsertNotes(notesToRestore)
        scheduleSync()
    }

    private data class DeletedFolderSnapshot(val folderIds: Set<String>, val noteIds: Set<String>)
    private val pendingDeletedFolders = java.util.concurrent.ConcurrentHashMap<String, DeletedFolderSnapshot>()

    suspend fun createNote(folderId: String?, title: String, content: String): NoteItem = withContext(Dispatchers.IO) {
        val count = if (folderId == null) dao.countRootNotes() else dao.countNotesInFolder(folderId)
        if (count >= MAX_ITEMS_PER_FOLDER) {
            throw LimitExceededException(context.getString(R.string.err_notes_limit, MAX_ITEMS_PER_FOLDER))
        }
        val cleanTitle = title.trim().ifEmpty { context.getString(R.string.new_note) }
        val now = System.currentTimeMillis()
        val entity = NoteEntity(
            id = UUID.randomUUID().toString(),
            folderId = folderId,
            encryptedTitle = crypto.encrypt(cleanTitle),
            encryptedContent = crypto.encrypt(content),
            createdAt = now,
            updatedAt = now,
            deleted = false,
            version = 1,
            baseVersion = null,
            dirty = true
        )
        dao.upsertNote(entity)
        scheduleSync()
        NoteItem(entity.id, folderId, cleanTitle, content, now, now, 1)
    }

    suspend fun createBackupSnapshotIfNeeded(noteId: String) = withContext(Dispatchers.IO) {
        val existing = dao.getNoteById(noteId) ?: return@withContext
        if (existing.deleted) return@withContext

        val currentTitle = safeDecrypt(existing.encryptedTitle, "")
        val currentContent = safeDecrypt(existing.encryptedContent, "")
        val existingBackups = dao.getBackupsForNote(noteId)
        val latest = existingBackups.firstOrNull()
        if (latest != null) {
            val latestTitle = safeDecrypt(latest.encryptedTitle, "")
            val latestContent = safeDecrypt(latest.encryptedContent, "")
            if (latestTitle == currentTitle && latestContent == currentContent) {
                return@withContext
            }
        }

        val backup = BackupEntity(
            id = UUID.randomUUID().toString(),
            noteId = noteId,
            encryptedTitle = existing.encryptedTitle,
            encryptedContent = existing.encryptedContent,
            createdAt = System.currentTimeMillis(),
            deleted = false,
            dirty = true
        )
        dao.upsertBackup(backup)

        val limit = crypto.backupLimit
        val updatedList = dao.getBackupsForNote(noteId)
        if (updatedList.size > limit) {
            val toDelete = updatedList.drop(limit).map { it.id }
            dao.markBackupsDeleted(toDelete)
        }
    }

    suspend fun updateNote(noteId: String, title: String, content: String): NoteItem? = withContext(Dispatchers.IO) {
        val existing = dao.getNoteById(noteId) ?: return@withContext null
        val oldTitle = safeDecrypt(existing.encryptedTitle, "")
        val oldContent = safeDecrypt(existing.encryptedContent, "")
        val cleanTitle = title.trim().ifEmpty { context.getString(R.string.untitled) }
        if (oldTitle == cleanTitle && oldContent == content) {
            return@withContext NoteItem(
                id = existing.id,
                folderId = existing.folderId,
                title = oldTitle,
                content = oldContent,
                createdAt = existing.createdAt,
                updatedAt = existing.updatedAt,
                version = existing.version,
                pinned = existing.pinned,
                favorite = existing.favorite,
                readOnly = existing.readOnly
            )
        }

        val now = System.currentTimeMillis()
        val updated = existing.copy(
            encryptedTitle = crypto.encrypt(cleanTitle),
            encryptedContent = crypto.encrypt(content),
            updatedAt = now,
            baseVersion = existing.baseVersion ?: existing.version,
            version = existing.version + 1,
            dirty = true
        )
        dao.upsertNote(updated)
        scheduleSync()
        NoteItem(
            updated.id, updated.folderId, cleanTitle, content, updated.createdAt, now, updated.version,
            pinned = existing.pinned, favorite = existing.favorite, readOnly = existing.readOnly
        )
    }

    suspend fun deleteNote(noteId: String) = withContext(Dispatchers.IO) {
        val existing = dao.getNoteById(noteId) ?: return@withContext
        dao.upsertNote(
            existing.copy(
                deleted = true,
                updatedAt = System.currentTimeMillis(),
                baseVersion = existing.baseVersion ?: existing.version,
                version = existing.version + 1,
                dirty = true
            )
        )
        scheduleSync()
    }

    suspend fun restoreNote(noteId: String) = withContext(Dispatchers.IO) {
        val existing = dao.getNoteById(noteId) ?: return@withContext
        if (!existing.deleted) return@withContext
        dao.upsertNote(
            existing.copy(
                deleted = false,
                updatedAt = System.currentTimeMillis(),
                baseVersion = existing.baseVersion ?: existing.version,
                version = existing.version + 1,
                dirty = true
            )
        )
        scheduleSync()
    }

    // --- Local-only note flags ---

    suspend fun setPinned(noteId: String, pinned: Boolean) = withContext(Dispatchers.IO) {
        val existing = dao.getNoteById(noteId) ?: return@withContext
        dao.upsertNote(existing.copy(pinned = pinned))
    }

    suspend fun setFavorite(noteId: String, favorite: Boolean) = withContext(Dispatchers.IO) {
        val existing = dao.getNoteById(noteId) ?: return@withContext
        dao.upsertNote(existing.copy(favorite = favorite))
    }

    suspend fun setReadOnly(noteId: String, readOnly: Boolean) = withContext(Dispatchers.IO) {
        val existing = dao.getNoteById(noteId) ?: return@withContext
        dao.upsertNote(existing.copy(readOnly = readOnly))
    }

    // --- Per-block read-only locks ---

    suspend fun getBlockLockKeys(noteId: String): Set<String> = withContext(Dispatchers.IO) {
        dao.getBlockLocks(noteId).map { it.blockHash }.toSet()
    }

    suspend fun setBlockLock(noteId: String, blockKey: String, locked: Boolean) = withContext(Dispatchers.IO) {
        if (locked) {
            dao.upsertBlockLock(BlockLockEntity(noteId, blockKey, System.currentTimeMillis()))
        } else {
            dao.deleteBlockLock(noteId, blockKey)
        }
    }

    suspend fun clearBlockLocks(noteId: String) = withContext(Dispatchers.IO) {
        dao.deleteBlockLocks(noteId)
    }

    suspend fun getBackups(noteId: String): List<BackupItem> = withContext(Dispatchers.IO) {
        val untitled = context.getString(R.string.untitled)
        dao.getBackupsForNote(noteId).map {
            BackupItem(
                id = it.id,
                noteId = it.noteId,
                title = safeDecrypt(it.encryptedTitle, untitled),
                content = safeDecrypt(it.encryptedContent, ""),
                createdAt = it.createdAt
            )
        }
    }

    suspend fun restoreBackup(noteId: String, backupId: String): NoteItem? = withContext(Dispatchers.IO) {
        val backup = dao.getBackupsForNote(noteId).firstOrNull { it.id == backupId } ?: return@withContext null
        createBackupSnapshotIfNeeded(noteId)
        val untitled = context.getString(R.string.untitled)
        val title = safeDecrypt(backup.encryptedTitle, untitled)
        val content = safeDecrypt(backup.encryptedContent, "")
        updateNote(noteId, title, content)
    }

    // --- Encrypted Image Attachments ---

    suspend fun addImageAttachment(
        noteId: String,
        rawBytes: ByteArray,
        fileName: String = "image.jpg",
        mimeType: String = "image/jpeg"
    ): AttachmentItem = addAttachment(noteId, rawBytes, fileName, mimeType, normalizeImage = true)

    suspend fun addAudioAttachment(
        noteId: String,
        rawBytes: ByteArray,
        fileName: String = "audio.m4a",
        mimeType: String = "audio/mp4"
    ): AttachmentItem = addAttachment(noteId, rawBytes, fileName, mimeType, normalizeImage = false)

    private suspend fun addAttachment(
        noteId: String,
        rawBytes: ByteArray,
        fileName: String,
        mimeType: String,
        normalizeImage: Boolean
    ): AttachmentItem = withContext(Dispatchers.IO) {
        val processed = if (normalizeImage) normalizeImageBytes(rawBytes) else ProcessedImage(rawBytes, false)
        val finalMime = if (normalizeImage && processed.wasRecompressed) "image/jpeg" else mimeType
        val id = UUID.randomUUID().toString()
        val encryptedBytes = crypto.encryptBytes(processed.bytes)
        attachmentFile(id).writeBytes(encryptedBytes)

        val now = System.currentTimeMillis()
        val entity = AttachmentEntity(
            id = id,
            noteId = noteId,
            mimeType = finalMime,
            encryptedFileName = crypto.encrypt(fileName),
            createdAt = now,
            deleted = false,
            dirty = true
        )
        dao.upsertAttachment(entity)
        scheduleSync()
        AttachmentItem(id, noteId, finalMime, fileName, now)
    }

    suspend fun getAttachmentsForNote(noteId: String): List<AttachmentItem> = withContext(Dispatchers.IO) {
        dao.getAttachmentsForNote(noteId).map {
            AttachmentItem(
                id = it.id,
                noteId = it.noteId,
                mimeType = it.mimeType,
                fileName = safeDecrypt(it.encryptedFileName, "image.jpg"),
                createdAt = it.createdAt
            )
        }
    }

    /** Blocking variant used by the non-exported content provider on its worker thread. */
    fun loadAttachmentBytesBlocking(attachmentId: String): ByteArray? {
        val file = attachmentFile(attachmentId)
        if (!file.exists()) return null
        return runCatching { crypto.decryptBytes(file.readBytes()) }.getOrNull()
    }

    suspend fun loadAttachmentBytes(attachmentId: String): ByteArray? = withContext(Dispatchers.IO) {
        val file = attachmentFile(attachmentId)
        if (!file.exists()) return@withContext null
        runCatching {
            crypto.decryptBytes(file.readBytes())
        }.getOrNull()
    }

    suspend fun deleteAttachment(attachmentId: String) = withContext(Dispatchers.IO) {
        dao.markAttachmentDeleted(attachmentId)
        attachmentFile(attachmentId).delete()
        scheduleSync()
    }

    private data class ProcessedImage(val bytes: ByteArray, val wasRecompressed: Boolean)

    private fun normalizeImageBytes(rawBytes: ByteArray): ProcessedImage {
        return try {
            val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
                ?: return ProcessedImage(rawBytes, false)
            val maxDim = 1600
            val w = bitmap.width
            val h = bitmap.height
            val scaled = if (w > maxDim || h > maxDim) {
                val scale = maxDim.toFloat() / maxOf(w, h).toFloat()
                Bitmap.createScaledBitmap(bitmap, (w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1), true)
            } else {
                bitmap
            }
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()
            val result = out.toByteArray()
            if (result.isNotEmpty()) ProcessedImage(result, true) else ProcessedImage(rawBytes, false)
        } catch (_: Throwable) {
            ProcessedImage(rawBytes, false)
        }
    }

    suspend fun getAllFoldersDecrypted(): List<FolderItem> = withContext(Dispatchers.IO) {
        val untitled = context.getString(R.string.untitled)
        dao.getAllActiveFolders().map {
            FolderItem(
                id = it.id,
                parentId = it.parentId,
                name = safeDecrypt(it.encryptedName, untitled),
                depth = it.depth,
                createdAt = it.createdAt,
                updatedAt = it.updatedAt
            )
        }
    }

    suspend fun getAllNotesDecrypted(): List<NoteItem> = withContext(Dispatchers.IO) {
        val untitled = context.getString(R.string.untitled)
        dao.getAllActiveNotes().map {
            NoteItem(
                id = it.id,
                folderId = it.folderId,
                title = safeDecrypt(it.encryptedTitle, untitled),
                content = safeDecrypt(it.encryptedContent, ""),
                createdAt = it.createdAt,
                updatedAt = it.updatedAt,
                version = it.version,
                pinned = it.pinned,
                favorite = it.favorite,
                readOnly = it.readOnly
            )
        }
    }

    suspend fun searchNotes(query: String): List<NoteItem> = withContext(Dispatchers.IO) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return@withContext emptyList()
        getAllNotesDecrypted()
            .filter { it.title.lowercase().contains(q) || it.content.lowercase().contains(q) }
            .sortedByDescending { it.updatedAt }
    }

    /**
     * Builds a complete JSON snapshot of the vault and encrypts it with two-layer OpenSSL-standard
     * AES-256-CBC + PBKDF2-HMAC-SHA256 (600,000 iterations):
     *   Layer 1 (inner): encrypted with the 256-bit master key (`KAPSULA-1-...`)
     *   Layer 2 (outer): encrypted with the mandatory user vault password
     *
     * Without BOTH the password AND the master key, the archive cannot be decrypted.
     *
     * Decrypt without the app:
     *   openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -md sha256 -in kapsula-vault.enc | \
     *     openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -md sha256 -pass pass:"$KEY" -out kapsula-vault.json
     */
    suspend fun buildOpenSslEncryptedSnapshot(passphraseOverride: String? = null): ByteArray =
        withContext(Dispatchers.IO) {
            val masterKey = crypto.exportMasterKey()
                ?: error("Master key is not initialized")
            val vaultPassword = passphraseOverride?.takeIf { it.isNotEmpty() }
                ?: crypto.getRequiredVaultPassword()
                ?: error(context.getString(R.string.err_vault_password_required))

            val folders = getAllFoldersDecrypted()
            val notes = getAllNotesDecrypted()
            val allBackups = dao.getAllActiveBackups()
            val allAttachments = dao.getAllActiveAttachments()
            val untitled = context.getString(R.string.untitled)

            val root = JSONObject().apply {
                put("format", "kapsula-vault-snapshot")
                put("schema_version", 2)
                put("encryption_mode", "two-factor-openssl-aes256cbc-pbkdf2-sha256")
                put("exported_at", System.currentTimeMillis())
                put("folders", JSONArray().apply {
                    folders.forEach { f ->
                        put(JSONObject().apply {
                            put("id", f.id)
                            put("parent_id", f.parentId ?: JSONObject.NULL)
                            put("name", f.name)
                            put("depth", f.depth)
                            put("created_at", f.createdAt)
                            put("updated_at", f.updatedAt)
                        })
                    }
                })
                put("notes", JSONArray().apply {
                    notes.forEach { n ->
                        put(JSONObject().apply {
                            put("id", n.id)
                            put("folder_id", n.folderId ?: JSONObject.NULL)
                            put("title", n.title)
                            put("content", n.content)
                            put("created_at", n.createdAt)
                            put("updated_at", n.updatedAt)
                            put("version", n.version)
                        })
                    }
                })
                put("backups", JSONArray().apply {
                    allBackups.forEach { b ->
                        put(JSONObject().apply {
                            put("id", b.id)
                            put("note_id", b.noteId)
                            put("title", safeDecrypt(b.encryptedTitle, untitled))
                            put("content", safeDecrypt(b.encryptedContent, ""))
                            put("created_at", b.createdAt)
                        })
                    }
                })
                put("attachments", JSONArray().apply {
                    allAttachments.forEach { a ->
                        val plainBytes = loadAttachmentBytes(a.id)
                        put(JSONObject().apply {
                            put("id", a.id)
                            put("note_id", a.noteId)
                            put("mime_type", a.mimeType)
                            put("file_name", safeDecrypt(a.encryptedFileName, "image.jpg"))
                            put("created_at", a.createdAt)
                            if (plainBytes != null) {
                                put("data_base64", Base64.encodeToString(plainBytes, Base64.NO_WRAP))
                            }
                        })
                    }
                })
            }

            val jsonBytes = root.toString(2).toByteArray(Charsets.UTF_8)
            // Layer 1 (inner): encrypt JSON with the 256-bit master key
            val innerEncrypted = OpenSslCrypto.encryptBytes(jsonBytes, masterKey)
            // Layer 2 (outer): encrypt inner ciphertext with the mandatory user password
            OpenSslCrypto.encryptBytes(innerEncrypted, vaultPassword)
        }

    /**
     * Reads an OpenSSL-encrypted `.enc` database snapshot from a content [uri]
     * and imports its folders, notes, backups, and attachments using the active
     * master key and vault password (or [passphraseOverride] if provided).
     */
    suspend fun importEncryptedDbFromUri(
        uri: Uri,
        passphraseOverride: String? = null
    ): Result<ImportSnapshotResult> = withContext(Dispatchers.IO) {
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error(context.getString(R.string.err_read_file))
        }.getOrElse { return@withContext Result.failure(it) }
        importOpenSslEncryptedSnapshot(bytes, passphraseOverride)
    }

    /**
     * Decrypts and imports an OpenSSL-encrypted `.enc` snapshot into the local vault.
     * Supports:
     * - Two-layer v1.1.1+ archives (outer: vault password, inner: master key)
     * - Legacy single-layer v1.1.0 archives (password-only or key-only)
     */
    suspend fun importOpenSslEncryptedSnapshot(
        bytes: ByteArray,
        passphraseOverride: String? = null
    ): Result<ImportSnapshotResult> = withContext(Dispatchers.IO) {
        runCatching {
            val masterKey = crypto.exportMasterKey()
                ?: error("Master key is not initialized")

            if (!hasOpenSslSaltedHeader(bytes)) {
                throw SnapshotDecryptionException(
                    context.getString(R.string.err_invalid_encrypted_db_file)
                )
            }

            val vaultPassword = passphraseOverride?.takeIf { it.isNotEmpty() }
                ?: crypto.getRequiredVaultPassword()

            val root = decryptSnapshotJson(bytes, masterKey, vaultPassword)
                ?: if (vaultPassword.isNullOrEmpty()) {
                    throw SnapshotPasswordRequiredException(
                        context.getString(R.string.err_import_db_password_required)
                    )
                } else {
                    throw SnapshotDecryptionException(
                        context.getString(R.string.err_import_db_decrypt_failed)
                    )
                }

            val now = System.currentTimeMillis()
            val untitled = context.getString(R.string.untitled)

            // 1. Folders (parents before children by depth)
            val foldersArr = root.optJSONArray("folders") ?: JSONArray()
            val parsedFolders = mutableListOf<JSONObject>()
            for (i in 0 until foldersArr.length()) {
                val obj = foldersArr.optJSONObject(i) ?: continue
                if (obj.optString("id").isNotEmpty()) {
                    parsedFolders.add(obj)
                }
            }
            parsedFolders.sortBy { it.optInt("depth", 0) }

            val validFolderIds = dao.getAllActiveFolders().map { it.id }.toMutableSet()
            var foldersImported = 0
            for (f in parsedFolders) {
                val id = f.getString("id")
                val rawParentId = f.optString("parent_id", "").takeIf { it.isNotEmpty() && it != "null" }
                val parentId = rawParentId?.takeIf { validFolderIds.contains(it) }
                val name = f.optString("name", context.getString(R.string.folder_default_name))
                val depth = if (parentId == null) 0 else f.optInt("depth", 1).coerceAtLeast(1)
                val createdAt = f.optLong("created_at", now)
                val updatedAt = f.optLong("updated_at", now)
                val existing = dao.getFolderById(id)
                val nextVersion = (existing?.version ?: 0) + 1

                dao.upsertFolder(
                    FolderEntity(
                        id = id,
                        parentId = parentId,
                        encryptedName = crypto.encrypt(name),
                        depth = depth,
                        createdAt = createdAt,
                        updatedAt = updatedAt,
                        deleted = false,
                        version = nextVersion,
                        baseVersion = existing?.baseVersion,
                        dirty = true
                    )
                )
                validFolderIds.add(id)
                foldersImported += 1
            }

            // 2. Notes
            val notesArr = root.optJSONArray("notes") ?: JSONArray()
            var notesImported = 0
            for (i in 0 until notesArr.length()) {
                val n = notesArr.optJSONObject(i) ?: continue
                val id = n.optString("id")
                if (id.isEmpty()) continue
                val rawFolderId = n.optString("folder_id", "").takeIf { it.isNotEmpty() && it != "null" }
                val folderId = rawFolderId?.takeIf { validFolderIds.contains(it) }
                val title = n.optString("title", untitled)
                val content = n.optString("content", "")
                val createdAt = n.optLong("created_at", now)
                val updatedAt = n.optLong("updated_at", now)
                val snapVersion = n.optInt("version", 1).coerceAtLeast(1)

                val existing = dao.getNoteById(id)
                if (existing != null && !existing.deleted) {
                    val existingTitle = safeDecrypt(existing.encryptedTitle, untitled)
                    val existingContent = safeDecrypt(existing.encryptedContent, "")
                    if (existingTitle != title || existingContent != content) {
                        createBackupSnapshotIfNeeded(id)
                    }
                }
                val nextVersion = maxOf(existing?.version ?: 0, snapVersion) + if (existing != null) 1 else 0

                dao.upsertNote(
                    NoteEntity(
                        id = id,
                        folderId = folderId,
                        encryptedTitle = crypto.encrypt(title),
                        encryptedContent = crypto.encrypt(content),
                        createdAt = createdAt,
                        updatedAt = updatedAt,
                        deleted = false,
                        version = nextVersion.coerceAtLeast(1),
                        baseVersion = existing?.baseVersion,
                        dirty = true
                    )
                )
                notesImported += 1
            }

            // 3. Backups
            val backupsArr = root.optJSONArray("backups") ?: JSONArray()
            val backupEntities = mutableListOf<BackupEntity>()
            for (i in 0 until backupsArr.length()) {
                val b = backupsArr.optJSONObject(i) ?: continue
                val id = b.optString("id")
                val noteId = b.optString("note_id")
                if (id.isEmpty() || noteId.isEmpty()) continue
                backupEntities.add(
                    BackupEntity(
                        id = id,
                        noteId = noteId,
                        encryptedTitle = crypto.encrypt(b.optString("title", untitled)),
                        encryptedContent = crypto.encrypt(b.optString("content", "")),
                        createdAt = b.optLong("created_at", now),
                        deleted = false,
                        dirty = true
                    )
                )
            }
            if (backupEntities.isNotEmpty()) {
                dao.upsertBackups(backupEntities)
            }

            // 4. Attachments
            val attachmentsArr = root.optJSONArray("attachments") ?: JSONArray()
            val attEntities = mutableListOf<AttachmentEntity>()
            for (i in 0 until attachmentsArr.length()) {
                val a = attachmentsArr.optJSONObject(i) ?: continue
                val id = a.optString("id")
                val noteId = a.optString("note_id")
                if (id.isEmpty() || noteId.isEmpty()) continue
                val dataB64 = a.optString("data_base64", "")
                if (dataB64.isNotEmpty()) {
                    val plainBytes = Base64.decode(dataB64, Base64.DEFAULT)
                    val encBytes = crypto.encryptBytes(plainBytes)
                    attachmentFile(id).writeBytes(encBytes)
                }
                attEntities.add(
                    AttachmentEntity(
                        id = id,
                        noteId = noteId,
                        mimeType = a.optString("mime_type", "image/jpeg"),
                        encryptedFileName = crypto.encrypt(a.optString("file_name", "image.jpg")),
                        createdAt = a.optLong("created_at", now),
                        deleted = false,
                        dirty = true
                    )
                )
            }
            if (attEntities.isNotEmpty()) {
                dao.upsertAttachments(attEntities)
            }

            crypto.snapshotNeedsUpload = true
            scheduleSync()

            ImportSnapshotResult(
                foldersImported = foldersImported,
                notesImported = notesImported,
                backupsImported = backupEntities.size,
                attachmentsImported = attEntities.size
            )
        }
    }

    private fun hasOpenSslSaltedHeader(bytes: ByteArray): Boolean {
        if (bytes.size <= 16) return false
        val header = "Salted__".toByteArray(Charsets.US_ASCII)
        for (i in header.indices) {
            if (bytes[i] != header[i]) return false
        }
        return true
    }

    private fun tryParseSnapshotJson(bytes: ByteArray): JSONObject? {
        return runCatching {
            val text = String(bytes, Charsets.UTF_8).trim()
            if (!text.startsWith("{")) return null
            val obj = JSONObject(text)
            if (obj.optString("format") == "kapsula-vault-snapshot") obj else null
        }.getOrNull()
    }

    private fun decryptSnapshotJson(
        bytes: ByteArray,
        masterKey: String,
        vaultPassword: String?
    ): JSONObject? {
        if (!vaultPassword.isNullOrEmpty()) {
            val outer = runCatching { OpenSslCrypto.decryptBytes(bytes, vaultPassword) }.getOrNull()
            if (outer != null) {
                // Legacy v1.1.0 single-layer archive encrypted with vault password only
                tryParseSnapshotJson(outer)?.let { return it }
                // Current v1.1.1+ two-layer archive: inner layer encrypted with master key
                if (hasOpenSslSaltedHeader(outer)) {
                    val inner = runCatching { OpenSslCrypto.decryptBytes(outer, masterKey) }.getOrNull()
                    if (inner != null) {
                        tryParseSnapshotJson(inner)?.let { return it }
                    }
                }
            }
        }
        // Legacy v1.1.0 single-layer archive encrypted with master key only
        val direct = runCatching { OpenSslCrypto.decryptBytes(bytes, masterKey) }.getOrNull()
        if (direct != null) {
            tryParseSnapshotJson(direct)?.let { return it }
        }
        return null
    }

    fun scheduleSync() {
        if (crypto.syncEnabled && crypto.serverUrl.isNotBlank()) {
            SyncWorker.enqueue(context)
        }
    }

    suspend fun testConnection(serverUrl: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = normalizeServerUrl(serverUrl)
            if (cleanUrl.isEmpty()) error(context.getString(R.string.err_enter_server_url))
            val req = Request.Builder()
                .url("$cleanUrl/health")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error(context.getString(R.string.err_server_http, resp.code))
            }

            val vaultId = crypto.getVaultId().ifEmpty { "ping-check-00000000" }
            val syncReq = Request.Builder()
                .url("$cleanUrl/api/v1/sync?since=9999999999999")
                .header("X-Vault-Id", vaultId)
                .get()
                .build()
            http.newCall(syncReq).execute().use { resp ->
                if (!resp.isSuccessful) error(context.getString(R.string.err_server_http, resp.code))
            }
            context.getString(R.string.connection_ok)
        }
    }

    suspend fun downloadEncryptedDbFromServer(serverUrlOverride: String? = null): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            runCatching {
                val baseUrl = normalizeServerUrl(serverUrlOverride ?: crypto.serverUrl)
                if (baseUrl.isEmpty()) error(context.getString(R.string.err_enter_server_url))
                val vaultId = crypto.getVaultId()
                require(vaultId.isNotEmpty()) { "Master key is not initialized" }

                val req = Request.Builder()
                    .url("$baseUrl/api/v1/vault/snapshot")
                    .header("X-Vault-Id", vaultId)
                    .get()
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error(context.getString(R.string.err_server_http, resp.code))
                    resp.body?.bytes() ?: error("Empty response from server")
                }
            }
        }

    private fun normalizeServerUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        return if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            "http://$trimmed"
        } else {
            trimmed
        }
    }

    suspend fun syncNow(): Result<Unit> = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            if (!crypto.syncEnabled || crypto.serverUrl.isBlank() || !crypto.hasMasterKey()) {
                return@withContext Result.success(Unit)
            }
            runCatching {
                val baseUrl = crypto.serverUrl
                val vaultId = crypto.getVaultId()

                // 1. Push dirty changes (only encrypted ciphertexts, never keys)
                val dirtyFolders = dao.getDirtyFolders()
                val dirtyNotes = dao.getDirtyNotes()
                val dirtyBackups = dao.getDirtyBackups()
                val dirtyAttachments = dao.getDirtyAttachments()
                val hadLocalChanges = dirtyFolders.isNotEmpty() || dirtyNotes.isNotEmpty() ||
                    dirtyBackups.isNotEmpty() || dirtyAttachments.isNotEmpty()

                if (hadLocalChanges) {
                    val payload = JSONObject().apply {
                        put("folders", JSONArray().apply {
                            dirtyFolders.forEach { f ->
                                put(JSONObject().apply {
                                    put("id", f.id)
                                    put("parent_id", f.parentId ?: JSONObject.NULL)
                                    put("encrypted_name", f.encryptedName)
                                    put("depth", f.depth)
                                    put("created_at", f.createdAt)
                                    put("updated_at", f.updatedAt)
                                    put("deleted", f.deleted)
                                    put("version", f.version)
                                    if (f.baseVersion != null) put("base_version", f.baseVersion)
                                })
                            }
                        })
                        put("notes", JSONArray().apply {
                            dirtyNotes.forEach { n ->
                                put(JSONObject().apply {
                                    put("id", n.id)
                                    put("folder_id", n.folderId ?: JSONObject.NULL)
                                    put("encrypted_title", n.encryptedTitle)
                                    put("encrypted_content", n.encryptedContent)
                                    put("created_at", n.createdAt)
                                    put("updated_at", n.updatedAt)
                                    put("deleted", n.deleted)
                                    put("version", n.version)
                                    if (n.baseVersion != null) put("base_version", n.baseVersion)
                                })
                            }
                        })
                        put("backups", JSONArray().apply {
                            dirtyBackups.forEach { b ->
                                put(JSONObject().apply {
                                    put("id", b.id)
                                    put("note_id", b.noteId)
                                    put("encrypted_title", b.encryptedTitle)
                                    put("encrypted_content", b.encryptedContent)
                                    put("created_at", b.createdAt)
                                    put("deleted", b.deleted)
                                })
                            }
                        })
                        put("attachments", JSONArray().apply {
                            dirtyAttachments.forEach { a ->
                                val encFile = attachmentFile(a.id)
                                val encDataB64 = if (!a.deleted && encFile.exists()) {
                                    Base64.encodeToString(encFile.readBytes(), Base64.NO_WRAP)
                                } else {
                                    ""
                                }
                                put(JSONObject().apply {
                                    put("id", a.id)
                                    put("note_id", a.noteId)
                                    put("mime_type", a.mimeType)
                                    put("encrypted_file_name", a.encryptedFileName)
                                    put("encrypted_data_b64", encDataB64)
                                    put("created_at", a.createdAt)
                                    put("deleted", a.deleted)
                                })
                            }
                        })
                    }

                    val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
                    val pushReq = Request.Builder()
                        .url("$baseUrl/api/v1/sync/push")
                        .header("X-Vault-Id", vaultId)
                        .post(body)
                        .build()

                    http.newCall(pushReq).execute().use { resp ->
                        if (!resp.isSuccessful) error("Push failed: HTTP ${resp.code}")
                        val json = JSONObject(resp.body?.string() ?: "{}")

                        val appliedFolders = json.optJSONArray("applied_folders") ?: JSONArray()
                        for (i in 0 until appliedFolders.length()) {
                            val item = appliedFolders.getJSONObject(i)
                            dao.markFolderSynced(item.getString("id"), item.getInt("version"))
                        }

                        val appliedNotes = json.optJSONArray("applied_notes") ?: JSONArray()
                        for (i in 0 until appliedNotes.length()) {
                            val item = appliedNotes.getJSONObject(i)
                            dao.markNoteSynced(item.getString("id"), item.getInt("version"))
                        }

                        val appliedBackups = json.optJSONArray("applied_backups") ?: JSONArray()
                        val syncedBackupIds = mutableListOf<String>()
                        for (i in 0 until appliedBackups.length()) {
                            syncedBackupIds.add(appliedBackups.getString(i))
                        }
                        if (syncedBackupIds.isNotEmpty()) {
                            dao.markBackupsSynced(syncedBackupIds)
                        }

                        val appliedAttachments = json.optJSONArray("applied_attachments") ?: JSONArray()
                        val syncedAttIds = mutableListOf<String>()
                        for (i in 0 until appliedAttachments.length()) {
                            syncedAttIds.add(appliedAttachments.getString(i))
                        }
                        if (syncedAttIds.isNotEmpty()) {
                            dao.markAttachmentsSynced(syncedAttIds)
                        }

                        // Git-style conflict resolution for notes
                        val conflicts = json.optJSONArray("conflicts") ?: JSONArray()
                        for (i in 0 until conflicts.length()) {
                            val c = conflicts.getJSONObject(i)
                            val noteId = c.getString("note_id")
                            val serverNote = c.getJSONObject("server_note")
                            val local = dao.getNoteById(noteId) ?: continue
                            val merged = mergeConflictingNote(local, serverNote)
                            dao.upsertNote(merged)
                        }
                    }
                }

                // 2. Pull remote changes
                val since = crypto.lastSyncTime
                val pullReq = Request.Builder()
                    .url("$baseUrl/api/v1/sync?since=$since")
                    .header("X-Vault-Id", vaultId)
                    .get()
                    .build()

                http.newCall(pullReq).execute().use { resp ->
                    if (!resp.isSuccessful) error("Pull failed: HTTP ${resp.code}")
                    val json = JSONObject(resp.body?.string() ?: "{}")

                    val folders = json.optJSONArray("folders") ?: JSONArray()
                    for (i in 0 until folders.length()) {
                        val f = folders.getJSONObject(i)
                        val id = f.getString("id")
                        val existing = dao.getFolderById(id)
                        if (existing == null || !existing.dirty) {
                            dao.upsertFolder(
                                FolderEntity(
                                    id = id,
                                    parentId = f.optString("parent_id").takeIf { it.isNotEmpty() && it != "null" },
                                    encryptedName = f.getString("encrypted_name"),
                                    depth = f.getInt("depth"),
                                    createdAt = f.getLong("created_at"),
                                    updatedAt = f.getLong("updated_at"),
                                    deleted = f.getBoolean("deleted"),
                                    version = f.getInt("version"),
                                    baseVersion = f.getInt("version"),
                                    dirty = false
                                )
                            )
                        }
                    }

                    val notes = json.optJSONArray("notes") ?: JSONArray()
                    for (i in 0 until notes.length()) {
                        val n = notes.getJSONObject(i)
                        val id = n.getString("id")
                        val existing = dao.getNoteById(id)
                        if (existing == null || !existing.dirty) {
                            dao.upsertNote(
                                NoteEntity(
                                    id = id,
                                    folderId = n.optString("folder_id").takeIf { it.isNotEmpty() && it != "null" },
                                    encryptedTitle = n.getString("encrypted_title"),
                                    encryptedContent = n.getString("encrypted_content"),
                                    createdAt = n.getLong("created_at"),
                                    updatedAt = n.getLong("updated_at"),
                                    deleted = n.getBoolean("deleted"),
                                    version = n.getInt("version"),
                                    baseVersion = n.getInt("version"),
                                    dirty = false,
                                    pinned = existing?.pinned ?: false,
                                    favorite = existing?.favorite ?: false,
                                    readOnly = existing?.readOnly ?: false
                                )
                            )
                        } else if (n.getInt("version") > existing.version) {
                            dao.upsertNote(mergeConflictingNote(existing, n))
                        }
                    }

                    val backups = json.optJSONArray("backups") ?: JSONArray()
                    val backupEntities = mutableListOf<BackupEntity>()
                    for (i in 0 until backups.length()) {
                        val b = backups.getJSONObject(i)
                        backupEntities.add(
                            BackupEntity(
                                id = b.getString("id"),
                                noteId = b.getString("note_id"),
                                encryptedTitle = b.getString("encrypted_title"),
                                encryptedContent = b.getString("encrypted_content"),
                                createdAt = b.getLong("created_at"),
                                deleted = b.getBoolean("deleted"),
                                dirty = false
                            )
                        )
                    }
                    if (backupEntities.isNotEmpty()) {
                        dao.upsertBackups(backupEntities)
                    }

                    val attachments = json.optJSONArray("attachments") ?: JSONArray()
                    val attEntities = mutableListOf<AttachmentEntity>()
                    for (i in 0 until attachments.length()) {
                        val a = attachments.getJSONObject(i)
                        val id = a.getString("id")
                        val deleted = a.getBoolean("deleted")
                        val dataB64 = a.optString("encrypted_data_b64", "")
                        if (!deleted && dataB64.isNotEmpty()) {
                            attachmentFile(id).writeBytes(Base64.decode(dataB64, Base64.DEFAULT))
                        } else if (deleted) {
                            attachmentFile(id).delete()
                        }
                        attEntities.add(
                            AttachmentEntity(
                                id = id,
                                noteId = a.getString("note_id"),
                                mimeType = a.getString("mime_type"),
                                encryptedFileName = a.getString("encrypted_file_name"),
                                createdAt = a.getLong("created_at"),
                                deleted = deleted,
                                dirty = false
                            )
                        )
                    }
                    if (attEntities.isNotEmpty()) {
                        dao.upsertAttachments(attEntities)
                    }

                    val serverTime = json.optLong("server_time", System.currentTimeMillis())
                    crypto.lastSyncTime = serverTime
                }

                // 3. Upload two-factor OpenSSL-encrypted vault database snapshot
                //    so user can easily download & decrypt offline with BOTH password and key.
                if ((hadLocalChanges || since == 0L || crypto.snapshotNeedsUpload) && crypto.hasVaultPassword()) {
                    runCatching {
                        val snapshotBytes = buildOpenSslEncryptedSnapshot()
                        val snapReq = Request.Builder()
                            .url("$baseUrl/api/v1/vault/snapshot")
                            .header("X-Vault-Id", vaultId)
                            .post(snapshotBytes.toRequestBody("application/octet-stream".toMediaType()))
                            .build()
                        http.newCall(snapReq).execute().use { resp ->
                            if (resp.isSuccessful) {
                                crypto.snapshotNeedsUpload = false
                            }
                        }
                    }
                }
            }
        }
    }

    private fun mergeConflictingNote(local: NoteEntity, serverJson: JSONObject): NoteEntity {
        val untitled = context.getString(R.string.untitled)
        val localTitle = safeDecrypt(local.encryptedTitle, untitled)
        val localContent = safeDecrypt(local.encryptedContent, "")
        val serverTitle = safeDecrypt(serverJson.getString("encrypted_title"), untitled)
        val serverContent = safeDecrypt(serverJson.getString("encrypted_content"), "")

        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        val localTimeStr = fmt.format(Date(local.updatedAt))
        val serverTimeStr = fmt.format(Date(serverJson.getLong("updated_at")))

        val mergedTitle = if (localTitle == serverTitle) localTitle else "$localTitle / $serverTitle"
        val mergedContent = if (localContent == serverContent) {
            localContent
        } else {
            buildString {
                appendLine("<<<<<<< ${context.getString(R.string.conflict_local_version, localTimeStr)}")
                appendLine(localContent)
                appendLine("=======")
                appendLine(serverContent)
                append(">>>>>>> ${context.getString(R.string.conflict_server_version, serverTimeStr)}")
            }
        }

        val serverVer = serverJson.getInt("version")
        return local.copy(
            encryptedTitle = crypto.encrypt(mergedTitle),
            encryptedContent = crypto.encrypt(mergedContent),
            updatedAt = System.currentTimeMillis(),
            deleted = false,
            baseVersion = serverVer,
            version = serverVer + 1,
            dirty = true
        )
    }

    private fun safeDecrypt(cipher: String, fallback: String): String {
        return try {
            crypto.decrypt(cipher)
        } catch (_: Exception) {
            fallback
        }
    }

    companion object {
        const val MAX_ITEMS_PER_FOLDER = 1000
        const val MAX_FOLDER_DEPTH = 100
    }
}
