package app.kapsula.data.repo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.room.withTransaction
import app.kapsula.R
import app.kapsula.crypto.CryptoManager
import app.kapsula.crypto.OpenSslCrypto
import app.kapsula.data.db.AttachmentEntity
import app.kapsula.data.db.BackupEntity
import app.kapsula.data.db.BlockLockEntity
import app.kapsula.data.db.FolderEntity
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.db.NoteEntity
import app.kapsula.data.db.TemplateEntity
import app.kapsula.data.ServerUrlPolicy
import app.kapsula.data.TemplatePlaceholders
import app.kapsula.data.applyImageOrientation
import app.kapsula.data.compressWithQualitySteps
import app.kapsula.data.computeScaledDimensions
import app.kapsula.data.readExifOrientation
import app.kapsula.sync.SyncThrottle
import app.kapsula.sync.SyncWorker
import app.kapsula.ui.InlineMarkdown
import app.kapsula.ui.SyncIndicatorInput
import app.kapsula.ui.SyncIndicatorState
import app.kapsula.ui.resolveSyncIndicatorState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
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
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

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

data class TagInfo(
    val tag: String,
    val count: Int
)

data class TemplateItem(
    val id: String,
    val name: String,
    val titlePattern: String,
    val content: String,
    val createdAt: Long,
    val updatedAt: Long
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

sealed class SyncStatus {
    data object Idle : SyncStatus()
    data object Syncing : SyncStatus()
    data class Error(val message: String) : SyncStatus()
}

class VaultRepository(
    private val context: Context,
    private val crypto: CryptoManager,
    private val db: KapsulaDatabase,
    private val syncThrottle: SyncThrottle = SyncThrottle(),
    private val enqueueKeepSync: () -> Unit = { SyncWorker.enqueueKeep(context) }
) {
    private val dao = db.dao()
    private val syncMutex = Mutex()
    private val _syncStatus = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()
    private val _selfHostedSyncStatus = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val selfHostedSyncStatus: StateFlow<SyncStatus> = _selfHostedSyncStatus.asStateFlow()
    private val _cloudSyncStatus = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val cloudSyncStatus: StateFlow<SyncStatus> = _cloudSyncStatus.asStateFlow()
    private val _lastSyncError = MutableStateFlow<String?>(null)
    val lastSyncError: StateFlow<String?> = _lastSyncError.asStateFlow()
    private val _selfHostedLastSyncError = MutableStateFlow<String?>(null)
    val selfHostedLastSyncError: StateFlow<String?> = _selfHostedLastSyncError.asStateFlow()
    private val _cloudLastSyncError = MutableStateFlow<String?>(null)
    val cloudLastSyncError: StateFlow<String?> = _cloudLastSyncError.asStateFlow()
    private val _lastSyncAt = MutableStateFlow(maxOf(crypto.cloudLastSyncAt, crypto.selfHostedLastSuccessAt))
    val lastSyncAt: StateFlow<Long> = _lastSyncAt.asStateFlow()
    @Volatile
    private var cachedCloudPlans: CloudPlansResponse? = null
    private val http = createHttpClient()

    private fun attachmentsDir(): File {
        return File(context.filesDir, "attachments").apply { mkdirs() }
    }

    private fun attachmentFile(id: String): File = File(attachmentsDir(), "$id.enc")

    /** Applies X-Vault-Id and, when a server token is configured, the same
     *  Bearer credential the server requires for protected endpoints. */
    private fun Request.Builder.protected(vaultId: String, token: String = crypto.serverToken): Request.Builder {
        header("X-Vault-Id", vaultId)
        if (token.isNotBlank()) header("Authorization", "Bearer $token")
        return this
    }

    fun observeAllFolders(): Flow<List<FolderItem>> {
        val untitled = context.getString(R.string.untitled)
        return dao.observeAllActiveFolders().map { list ->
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

    /** Returns a note decrypted regardless of its deleted flag (for read-only viewing in Trash). */
    suspend fun getNoteIncludingDeleted(id: String): NoteItem? = withContext(Dispatchers.IO) {
        val untitled = context.getString(R.string.untitled)
        dao.getNoteById(id)?.let {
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
        val existing = dao.getFolderById(folderId)?.takeIf { !it.deleted } ?: return@withContext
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

    suspend fun deleteFolderRecursive(folderId: String): Int = withContext(Dispatchers.IO) {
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

        val updatedFolders = allFolders.filter { it.id in toDeleteFolders }.map {
            it.copy(
                deleted = true,
                deletedAt = now,
                updatedAt = now,
                baseVersion = it.baseVersion ?: it.version,
                version = it.version + 1,
                dirty = true
            )
        }
        val updatedNotes = allNotes.filter { it.id in notesToDelete }.map {
            it.copy(
                deleted = true,
                deletedAt = now,
                favorite = false,
                updatedAt = now,
                baseVersion = it.baseVersion ?: it.version,
                version = it.version + 1,
                dirty = true
            )
        }
        val favoritesRemoved = allNotes.filter { it.id in notesToDelete }.count { it.favorite }
        dao.upsertFolders(updatedFolders)
        dao.upsertNotes(updatedNotes)
        notesToDelete.forEach { noteId ->
            dao.markBackupsDeleted(dao.getBackupsForNote(noteId).map { it.id })
            dao.markNoteAttachmentsDeleted(noteId, now)
        }
        scheduleSync()
        favoritesRemoved
    }

    /**
     * Restores a folder subtree from trash. The top folder returns to its original
     * parent only when the whole ancestor path still exists and is active; otherwise
     * it is restored into the root. Trashed descendants are restored with it.
     */
    suspend fun restoreDeletedFolder(folderId: String): Boolean = withContext(Dispatchers.IO) {
        val top = dao.getFolderById(folderId) ?: return@withContext false
        if (!top.deleted) return@withContext false
        val now = System.currentTimeMillis()

        val trashedFolders = dao.getAllTrashedFolders()
        val trashedNotes = dao.getAllTrashedNotes()

        val toRestore = mutableSetOf(top.id)
        var changed = true
        while (changed) {
            changed = false
            trashedFolders.forEach { f ->
                if (f.parentId in toRestore && f.id !in toRestore) {
                    toRestore.add(f.id)
                    changed = true
                }
            }
        }

        // Parent path check: any missing or trashed ancestor sends the subtree to root.
        var newParentId: String? = top.parentId
        var walk = top.parentId
        while (walk != null) {
            val ancestor = dao.getFolderById(walk)
            if (ancestor == null || ancestor.deleted) {
                newParentId = null
                break
            }
            walk = ancestor.parentId
        }
        val parentDepth = newParentId?.let { pid -> dao.getFolderById(pid)?.depth ?: 0 } ?: 0

        val depthById = mutableMapOf(top.id to parentDepth)
        // Assign depths level by level inside the restored subtree.
        var frontier = listOf(top.id)
        while (frontier.isNotEmpty()) {
            val next = mutableListOf<String>()
            trashedFolders.filter { it.parentId in frontier && it.id in toRestore }.forEach { child ->
                depthById[child.id] = (depthById[child.parentId] ?: parentDepth) + 1
                next.add(child.id)
            }
            frontier = next
        }

        val restoredFolders = trashedFolders.filter { it.id in toRestore }.map {
            it.copy(
                deleted = false,
                deletedAt = null,
                parentId = if (it.id == top.id) newParentId else it.parentId,
                depth = depthById[it.id] ?: it.depth,
                updatedAt = now,
                baseVersion = it.baseVersion ?: it.version,
                version = it.version + 1,
                dirty = true
            )
        }
        val restoredNotes = trashedNotes.filter { it.folderId in toRestore }.map {
            it.copy(
                deleted = false,
                deletedAt = null,
                updatedAt = now,
                baseVersion = it.baseVersion ?: it.version,
                version = it.version + 1,
                dirty = true
            )
        }
        dao.upsertFolders(restoredFolders)
        dao.upsertNotes(restoredNotes)
        restoredNotes.forEach { dao.restoreNoteAttachments(it.id) }
        scheduleSync()
        true
    }

    private suspend fun ensureUniqueNoteTitle(
        folderId: String?,
        desiredTitle: String,
        excludeNoteId: String? = null
    ): String {
        val siblings = if (folderId == null) {
            dao.getActiveRootNotes()
        } else {
            dao.getActiveFolderNotes(folderId)
        }
        val existingTitles = siblings
            .asSequence()
            .filter { it.id != excludeNoteId }
            .map { safeDecrypt(it.encryptedTitle, "") }
            .toSet()
        return pickUniqueTitle(desiredTitle, existingTitles)
    }

    suspend fun createNote(folderId: String?, title: String, content: String): NoteItem = withContext(Dispatchers.IO) {
        val count = if (folderId == null) dao.countRootNotes() else dao.countNotesInFolder(folderId)
        if (count >= MAX_ITEMS_PER_FOLDER) {
            throw LimitExceededException(context.getString(R.string.err_notes_limit, MAX_ITEMS_PER_FOLDER))
        }
        val baseTitle = title.trim().ifEmpty { context.getString(R.string.new_note) }
        val cleanTitle = ensureUniqueNoteTitle(folderId, baseTitle)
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

    // ---- Note Templates (local-only, encrypted at rest) ----

    fun observeTemplates(): Flow<List<TemplateItem>> {
        val untitled = context.getString(R.string.untitled)
        return dao.observeTemplates().map { list ->
            list.map {
                TemplateItem(
                    id = it.id,
                    name = safeDecrypt(it.encryptedName, untitled),
                    titlePattern = safeDecrypt(it.encryptedTitlePattern, ""),
                    content = safeDecrypt(it.encryptedContent, ""),
                    createdAt = it.createdAt,
                    updatedAt = it.updatedAt
                )
            }
        }
    }

    suspend fun getAllTemplates(): List<TemplateItem> = withContext(Dispatchers.IO) {
        val untitled = context.getString(R.string.untitled)
        dao.getAllTemplates().map {
            TemplateItem(
                id = it.id,
                name = safeDecrypt(it.encryptedName, untitled),
                titlePattern = safeDecrypt(it.encryptedTitlePattern, ""),
                content = safeDecrypt(it.encryptedContent, ""),
                createdAt = it.createdAt,
                updatedAt = it.updatedAt
            )
        }
    }

    suspend fun getTemplate(id: String): TemplateItem? = withContext(Dispatchers.IO) {
        val untitled = context.getString(R.string.untitled)
        dao.getTemplateById(id)?.let {
            TemplateItem(
                id = it.id,
                name = safeDecrypt(it.encryptedName, untitled),
                titlePattern = safeDecrypt(it.encryptedTitlePattern, ""),
                content = safeDecrypt(it.encryptedContent, ""),
                createdAt = it.createdAt,
                updatedAt = it.updatedAt
            )
        }
    }

    suspend fun saveTemplate(
        name: String,
        titlePattern: String,
        content: String
    ): TemplateItem = withContext(Dispatchers.IO) {
        val cleanName = name.trim().ifEmpty { context.getString(R.string.untitled) }
        val cleanPattern = titlePattern.trim()
        val now = System.currentTimeMillis()
        val entity = TemplateEntity(
            id = UUID.randomUUID().toString(),
            encryptedName = crypto.encrypt(cleanName),
            encryptedTitlePattern = crypto.encrypt(cleanPattern),
            encryptedContent = crypto.encrypt(content),
            createdAt = now,
            updatedAt = now
        )
        dao.upsertTemplate(entity)
        TemplateItem(
            id = entity.id,
            name = cleanName,
            titlePattern = cleanPattern,
            content = content,
            createdAt = now,
            updatedAt = now
        )
    }

    suspend fun saveNoteAsTemplate(
        noteId: String,
        templateName: String? = null,
        titlePattern: String? = null
    ): TemplateItem? = withContext(Dispatchers.IO) {
        val note = getNote(noteId) ?: return@withContext null
        val resolvedName = templateName?.trim()?.takeIf { it.isNotEmpty() } ?: note.title
        val resolvedPattern = (titlePattern ?: note.title).trim()
        saveTemplate(
            name = resolvedName,
            titlePattern = resolvedPattern,
            content = note.content
        )
    }

    suspend fun deleteTemplate(templateId: String) = withContext(Dispatchers.IO) {
        dao.deleteTemplate(templateId)
    }

    suspend fun createNoteFromTemplate(
        folderId: String?,
        templateId: String,
        title: String? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): NoteItem = withContext(Dispatchers.IO) {
        val count = if (folderId == null) dao.countRootNotes() else dao.countNotesInFolder(folderId)
        if (count >= MAX_ITEMS_PER_FOLDER) {
            throw LimitExceededException(context.getString(R.string.err_notes_limit, MAX_ITEMS_PER_FOLDER))
        }
        val template = getTemplate(templateId)
            ?: throw IllegalArgumentException("Template not found: $templateId")
        val rawTitle = title?.trim()?.ifEmpty { null }
            ?: TemplatePlaceholders.resolveDefaultTitle(template.name, template.titlePattern, nowMillis)
        val expandedTitle = TemplatePlaceholders.substitute(rawTitle, "", nowMillis)
            .trim()
            .ifEmpty { context.getString(R.string.new_note) }
        val cleanTitle = ensureUniqueNoteTitle(folderId, expandedTitle)
        val substitutedContent = TemplatePlaceholders.substitute(
            input = template.content,
            title = cleanTitle,
            nowMillis = nowMillis
        )
        val now = System.currentTimeMillis()
        val entity = NoteEntity(
            id = UUID.randomUUID().toString(),
            folderId = folderId,
            encryptedTitle = crypto.encrypt(cleanTitle),
            encryptedContent = crypto.encrypt(substitutedContent),
            createdAt = now,
            updatedAt = now,
            deleted = false,
            version = 1,
            baseVersion = null,
            dirty = true
        )
        dao.upsertNote(entity)
        scheduleSync()
        NoteItem(entity.id, folderId, cleanTitle, substitutedContent, now, now, 1)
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
        val baseTitle = title.trim().ifEmpty { context.getString(R.string.untitled) }
        val cleanTitle = ensureUniqueNoteTitle(existing.folderId, baseTitle, excludeNoteId = noteId)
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

    /** Moves a note to trash: hides it, clears favorite, erases backups from listings. Returns favorites removed. */
    suspend fun deleteNote(noteId: String): Int = withContext(Dispatchers.IO) {
        val existing = dao.getNoteById(noteId) ?: return@withContext 0
        if (existing.deleted) return@withContext 0
        val now = System.currentTimeMillis()
        dao.upsertNote(
            existing.copy(
                deleted = true,
                deletedAt = now,
                favorite = false,
                updatedAt = now,
                baseVersion = existing.baseVersion ?: existing.version,
                version = existing.version + 1,
                dirty = true
            )
        )
        dao.markBackupsDeleted(dao.getBackupsForNote(noteId).map { it.id })
        dao.markNoteAttachmentsDeleted(noteId, now)
        scheduleSync()
        if (existing.favorite) 1 else 0
    }

    /** Restores a trashed note; falls back to the root when its folder path is gone. */
    suspend fun restoreNote(noteId: String): Boolean = withContext(Dispatchers.IO) {
        val existing = dao.getNoteById(noteId) ?: return@withContext false
        if (!existing.deleted) return@withContext false
        val now = System.currentTimeMillis()
        var target: String? = existing.folderId
        var walk = existing.folderId
        while (walk != null) {
            val ancestor = dao.getFolderById(walk)
            if (ancestor == null || ancestor.deleted) {
                target = null
                break
            }
            walk = ancestor.parentId
        }
        dao.upsertNote(
            existing.copy(
                deleted = false,
                deletedAt = null,
                folderId = target,
                updatedAt = now,
                baseVersion = existing.baseVersion ?: existing.version,
                version = existing.version + 1,
                dirty = true
            )
        )
        dao.restoreNoteAttachments(noteId)
        scheduleSync()
        true
    }

    /**
     * Moves the given active notes into [targetFolderId] (or root when `null`),
     * resolving title collisions in the target folder. Returns the number of
     * notes actually moved.
     */
    suspend fun moveNotes(noteIds: List<String>, targetFolderId: String?): Int = withContext(Dispatchers.IO) {
        val uniqueIds = noteIds.distinct()
        if (uniqueIds.isEmpty()) return@withContext 0

        if (targetFolderId != null) {
            dao.getFolderById(targetFolderId)?.takeIf { !it.deleted } ?: return@withContext 0
        }

        val untitled = context.getString(R.string.untitled)
        val now = System.currentTimeMillis()
        val movedCount = db.withTransaction {
            var count = 0
            for (noteId in uniqueIds) {
                val existing = dao.getNoteById(noteId) ?: continue
                if (existing.deleted) continue
                if (existing.folderId == targetFolderId) continue

                val currentTitle = safeDecrypt(existing.encryptedTitle, untitled)
                val resolvedTitle = ensureUniqueNoteTitle(
                    folderId = targetFolderId,
                    desiredTitle = currentTitle,
                    excludeNoteId = existing.id
                )
                dao.upsertNote(
                    existing.copy(
                        folderId = targetFolderId,
                        encryptedTitle = crypto.encrypt(resolvedTitle),
                        updatedAt = now,
                        baseVersion = existing.baseVersion ?: existing.version,
                        version = existing.version + 1,
                        dirty = true
                    )
                )
                count += 1
            }
            count
        }

        if (movedCount > 0) {
            scheduleSync()
        }
        movedCount
    }

    /**
     * Moves the given active folders under [targetParentId] (or root when `null`),
     * preventing cycles and recursively recalculating descendant `depth` values.
     * Returns the number of top-level requested folders actually moved.
     */
    suspend fun moveFolders(folderIds: List<String>, targetParentId: String?): Int = withContext(Dispatchers.IO) {
        val requestedIds = folderIds.distinct()
        if (requestedIds.isEmpty()) return@withContext 0

        val requestedSet = requestedIds.toSet()
        val movedCount = db.withTransaction {
            val targetParent = if (targetParentId != null) {
                dao.getFolderById(targetParentId)?.takeIf { !it.deleted } ?: return@withTransaction 0
            } else {
                null
            }

            if (targetParentId != null) {
                var walk: String? = targetParentId
                val visitedChain = mutableSetOf<String>()
                while (walk != null && visitedChain.add(walk)) {
                    if (walk in requestedSet) return@withTransaction 0
                    walk = dao.getFolderById(walk)?.parentId
                }
            }

            val allActiveFolders = dao.getAllActiveFolders()
            val folderById = allActiveFolders.associateBy { it.id }

            val movingIds = requestedIds.filter { id ->
                val folder = folderById[id]
                folder != null && folder.parentId != targetParentId
            }.toSet()

            if (movingIds.isEmpty()) return@withTransaction 0

            val effectiveChildren = mutableMapOf<String?, MutableList<FolderEntity>>()
            for (folder in allActiveFolders) {
                val effectiveParent = if (folder.id in movingIds) targetParentId else folder.parentId
                effectiveChildren.getOrPut(effectiveParent) { mutableListOf() }.add(folder)
            }

            val newMovedDepth = if (targetParent == null) 0 else targetParent.depth + 1
            val now = System.currentTimeMillis()
            val updates = mutableListOf<FolderEntity>()
            val visited = mutableSetOf<String>()
            val queue = ArrayDeque<Pair<FolderEntity, Int>>()

            for (id in requestedIds) {
                if (id !in movingIds) continue
                val folder = folderById[id] ?: continue
                if (visited.add(id)) {
                    queue.addLast(folder to newMovedDepth)
                }
            }

            while (queue.isNotEmpty()) {
                val (folder, depth) = queue.removeFirst()
                val isTopMoved = folder.id in movingIds
                updates.add(
                    folder.copy(
                        parentId = if (isTopMoved) targetParentId else folder.parentId,
                        depth = depth,
                        updatedAt = now,
                        baseVersion = folder.baseVersion ?: folder.version,
                        version = folder.version + 1,
                        dirty = true
                    )
                )
                val children = effectiveChildren[folder.id].orEmpty()
                for (child in children) {
                    if (visited.add(child.id)) {
                        queue.addLast(child to (depth + 1))
                    }
                }
            }

            if (updates.isNotEmpty()) {
                dao.upsertFolders(updates)
            }
            movingIds.size
        }

        if (movedCount > 0) {
            scheduleSync()
        }
        movedCount
    }

    // --- Trash ---

    data class TrashEntry(
        val id: String,
        val isFolder: Boolean,
        val title: String,
        val deletedAt: Long,
        val childCount: Int = 0
    )

    data class TrashFolderCrumb(
        val id: String,
        val name: String
    )

    /** Top-level trash entries: trashed folders and notes not nested in a trashed folder. */
    fun observeTrash(): Flow<List<TrashEntry>> {
        val untitled = context.getString(R.string.untitled)
        return kotlinx.coroutines.flow.combine(
            dao.observeAllTrashedFolders(),
            dao.observeAllTrashedNotes()
        ) { allFolders, allNotes ->
            val trashedFolderIds = allFolders.map { it.id }.toSet()
            val topFolders = allFolders.filter { it.parentId == null || it.parentId !in trashedFolderIds }
            val topNotes = allNotes.filter { it.folderId == null || it.folderId !in trashedFolderIds }
            val folderEntries = topFolders.map { f ->
                val childCount = allNotes.count { it.folderId == f.id } + allFolders.count { it.parentId == f.id }
                TrashEntry(f.id, true, safeDecrypt(f.encryptedName, untitled), f.deletedAt ?: f.updatedAt, childCount)
            }
            val noteEntries = topNotes.map { n ->
                TrashEntry(n.id, false, safeDecrypt(n.encryptedTitle, untitled), n.deletedAt ?: n.updatedAt)
            }
            (folderEntries + noteEntries).sortedByDescending { it.deletedAt }
        }
    }

    /** Contents of a trashed folder: its trashed subfolders and notes. */
    fun observeTrashFolderContents(folderId: String): Flow<List<TrashEntry>> {
        val untitled = context.getString(R.string.untitled)
        return kotlinx.coroutines.flow.combine(
            dao.observeAllTrashedFolders(),
            dao.observeAllTrashedNotes()
        ) { allFolders, allNotes ->
            val childFolders = allFolders.filter { it.parentId == folderId }
            val childNotes = allNotes.filter { it.folderId == folderId }
            val folderEntries = childFolders.map { f ->
                val childCount = allNotes.count { it.folderId == f.id } + allFolders.count { it.parentId == f.id }
                TrashEntry(f.id, true, safeDecrypt(f.encryptedName, untitled), f.deletedAt ?: f.updatedAt, childCount)
            }
            val noteEntries = childNotes.map { n ->
                TrashEntry(n.id, false, safeDecrypt(n.encryptedTitle, untitled), n.deletedAt ?: n.updatedAt)
            }
            (folderEntries + noteEntries).sortedByDescending { it.deletedAt }
        }
    }

    /**
     * Returns the immediate parent folder id of a trashed folder when that parent
     * is itself in the trash; otherwise returns null (meaning back goes to trash root).
     */
    suspend fun trashFolderParentId(folderId: String): String? = withContext(Dispatchers.IO) {
        val folder = dao.getFolderById(folderId) ?: return@withContext null
        val parentId = folder.parentId ?: return@withContext null
        val parent = dao.getFolderById(parentId)
        if (parent != null && parent.deleted) parent.id else null
    }

    /**
     * Breadcrumb path of trashed folders from the top-most trashed ancestor down to [folderId].
     */
    suspend fun trashFolderBreadcrumbs(folderId: String): List<TrashFolderCrumb> = withContext(Dispatchers.IO) {
        val untitled = context.getString(R.string.untitled)
        val path = mutableListOf<TrashFolderCrumb>()
        val visited = mutableSetOf<String>()
        var currentId: String? = folderId
        while (currentId != null && visited.add(currentId)) {
            val folder = dao.getFolderById(currentId) ?: break
            if (!folder.deleted) break
            path.add(TrashFolderCrumb(folder.id, safeDecrypt(folder.encryptedName, untitled)))
            currentId = folder.parentId
        }
        path.reversed()
    }

    /** Restores a trashed note or folder subtree by id; returns true when something was restored. */
    suspend fun restoreFromTrash(id: String): Boolean = withContext(Dispatchers.IO) {
        val folder = dao.getFolderById(id)
        if (folder != null && folder.deleted) {
            return@withContext restoreDeletedFolder(id)
        }
        restoreNote(id)
    }

    /** Display name of a trashed folder for the nested trash view. */
    suspend fun trashFolderName(folderId: String): String = withContext(Dispatchers.IO) {
        val untitled = context.getString(R.string.untitled)
        dao.getFolderById(folderId)?.let { safeDecrypt(it.encryptedName, untitled) } ?: ""
    }

    /** Permanently deletes a trashed entry with its data (note: backups, attachments, locks; folder: subtree). */
    suspend fun purgeFromTrash(id: String): Boolean = withContext(Dispatchers.IO) {
        val folder = dao.getFolderById(id)
        if (folder != null && folder.deleted) {
            val trashedFolders = dao.getAllTrashedFolders()
            val toPurge = mutableSetOf(folder.id)
            var changed = true
            while (changed) {
                changed = false
                trashedFolders.forEach { f ->
                    if (f.parentId in toPurge && f.id !in toPurge) {
                        toPurge.add(f.id)
                        changed = true
                    }
                }
            }
            val notesToPurge = dao.getAllTrashedNotes().filter { it.folderId in toPurge }.map { it.id }
            notesToPurge.forEach { hardDeleteNoteData(it) }
            toPurge.forEach { dao.hardDeleteFolder(it) }
            scheduleSync()
            return@withContext true
        }
        val note = dao.getNoteById(id)
        if (note != null && note.deleted) {
            hardDeleteNoteData(note.id)
            scheduleSync()
            return@withContext true
        }
        false
    }

    /** Empties the trash: permanently purges every trashed top-level entry. */
    suspend fun emptyTrash(): Int = withContext(Dispatchers.IO) {
        val ids = mutableListOf<String>()
        dao.getAllTrashedFolders()
            .filter { it.parentId == null || dao.getFolderById(it.parentId)?.deleted != true }
            .forEach { ids.add(it.id) }
        dao.getAllTrashedNotes()
            .filter { it.folderId == null || dao.getFolderById(it.folderId)?.deleted != true }
            .forEach { ids.add(it.id) }
        var count = 0
        ids.forEach { if (purgeFromTrash(it)) count += 1 }
        count
    }

    private suspend fun hardDeleteNoteData(noteId: String) {
        dao.getAllAttachmentsForNote(noteId).forEach { att ->
            attachmentFile(att.id).delete()
        }
        dao.hardDeleteAttachmentsForNote(noteId)
        dao.hardDeleteBackupsForNote(noteId)
        dao.deleteBlockLocks(noteId)
        dao.hardDeleteNote(noteId)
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
        require(rawBytes.size <= MAX_ATTACHMENT_BYTES) {
            context.getString(R.string.err_attachment_too_large, MAX_ATTACHMENT_BYTES / (1024 * 1024))
        }
        val processed = if (normalizeImage) normalizeImageBytes(rawBytes) else ProcessedImage(rawBytes, false)
        val finalMime = if (normalizeImage && processed.wasRecompressed) "image/jpeg" else mimeType
        val id = UUID.randomUUID().toString()
        val encryptedBytes = crypto.encryptBytes(processed.bytes)
        attachmentFile(id).writeBytes(encryptedBytes)

        val now = System.currentTimeMillis()
        val entity = AttachmentEntity(
            id = id,
            noteId = noteId,
            mimeType = crypto.encrypt(finalMime),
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
                mimeType = decryptMimeType(it.mimeType),
                fileName = safeDecrypt(it.encryptedFileName, "image.jpg"),
                createdAt = it.createdAt
            )
        }
    }

    /** Returns all attachments for a note including soft-deleted ones (for read-only Trash preview). */
    suspend fun getAllAttachmentsForNote(noteId: String): List<AttachmentItem> = withContext(Dispatchers.IO) {
        dao.getAllAttachmentsForNote(noteId)
            .sortedBy { it.createdAt }
            .map {
                AttachmentItem(
                    id = it.id,
                    noteId = it.noteId,
                    mimeType = decryptMimeType(it.mimeType),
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
        dao.markAttachmentDeleted(attachmentId, System.currentTimeMillis())
        attachmentFile(attachmentId).delete()
        scheduleSync()
    }

    /**
     * Handles removal of an attachment reference from a note's content.
     * If any backup of the note still references `kapsula-attachment://<attachmentId>`,
     * the attachment record and encrypted file are preserved (hidden from the note's UI)
     * so restoring that backup can still display it. Otherwise the attachment is deleted.
     *
     * @return `true` if kept for backups, `false` if deleted.
     */
    suspend fun onAttachmentRemovedFromNote(noteId: String, attachmentId: String): Boolean =
        withContext(Dispatchers.IO) {
            val ref = "kapsula-attachment://$attachmentId"
            val referencedInBackups = getBackups(noteId).any { backup ->
                backup.content.contains(ref)
            }
            if (referencedInBackups) {
                true
            } else {
                deleteAttachment(attachmentId)
                false
            }
        }

    /** Renames an attachment (its file name shown in blocks); marks it dirty for sync. */
    suspend fun renameAttachment(attachmentId: String, newName: String) = withContext(Dispatchers.IO) {
        val clean = newName.trim().ifEmpty { "audio.m4a" }
        dao.renameAttachment(attachmentId, crypto.encrypt(clean))
        scheduleSync()
    }

    private data class ProcessedImage(val bytes: ByteArray, val wasRecompressed: Boolean)

    private fun normalizeImageBytes(rawBytes: ByteArray): ProcessedImage {
        return try {
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
                ?: return ProcessedImage(rawBytes, false)
            val orientation = readExifOrientation(rawBytes)
            val bitmap = applyImageOrientation(decoded, orientation)
            if (bitmap !== decoded) decoded.recycle()
            val (targetW, targetH) = computeScaledDimensions(bitmap.width, bitmap.height)
            val scaled = if (targetW != bitmap.width || targetH != bitmap.height) {
                Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
            } else {
                bitmap
            }
            val result = compressWithQualitySteps { quality ->
                ByteArrayOutputStream().use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    out.toByteArray()
                }
            }
            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()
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

    suspend fun findNoteByTitle(title: String): NoteItem? = withContext(Dispatchers.IO) {
        val normalized = title.trim().lowercase()
        if (normalized.isEmpty()) return@withContext null
        getAllNotesDecrypted()
            .sortedByDescending { it.updatedAt }
            .firstOrNull { it.title.trim().lowercase() == normalized }
    }

    suspend fun findBacklinks(title: String, excludeNoteId: String? = null): List<NoteItem> =
        withContext(Dispatchers.IO) {
            val normalized = title.trim().lowercase()
            if (normalized.isEmpty()) return@withContext emptyList()
            getAllNotesDecrypted()
                .filter { note ->
                    note.id != excludeNoteId &&
                        normalized in InlineMarkdown.extractWikiLinkTargets(note.content)
                }
                .sortedByDescending { it.updatedAt }
        }

    suspend fun getAllTags(): List<TagInfo> = withContext(Dispatchers.IO) {
        val counts = linkedMapOf<String, Int>()
        for (note in getAllNotesDecrypted()) {
            for (tag in InlineMarkdown.extractTags(note.content)) {
                counts[tag] = (counts[tag] ?: 0) + 1
            }
        }
        counts.entries
            .map { TagInfo(tag = it.key, count = it.value) }
            .sortedWith(compareByDescending<TagInfo> { it.count }.thenBy { it.tag })
    }

    suspend fun findNotesByTag(tag: String): List<NoteItem> = withContext(Dispatchers.IO) {
        val normalized = tag.trim().removePrefix("#").lowercase()
        if (normalized.isEmpty()) return@withContext emptyList()
        getAllNotesDecrypted()
            .filter { note -> normalized in InlineMarkdown.extractTags(note.content) }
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
                            put("mime_type", decryptMimeType(a.mimeType, "image/jpeg"))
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

            require(bytes.size <= MAX_SNAPSHOT_BYTES) {
                context.getString(R.string.err_snapshot_too_large, MAX_SNAPSHOT_BYTES / (1024 * 1024))
            }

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

            val pendingAttachmentWrites = mutableListOf<Pair<String, String>>()
            val (foldersImported, notesImported, backupsImported, attachmentsImported) = db.withTransaction {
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
                        pendingAttachmentWrites.add(id to dataB64)
                    }
                    attEntities.add(
                        AttachmentEntity(
                            id = id,
                            noteId = noteId,
                            mimeType = ensureEncryptedMimeType(a.optString("mime_type", "image/jpeg")),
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
                ImportSnapshotResult(
                    foldersImported = foldersImported,
                    notesImported = notesImported,
                    backupsImported = backupEntities.size,
                    attachmentsImported = attEntities.size
                )
            }

            // Attachment files are written only after the DB transaction commits,
            // so a failed import never leaves orphaned encrypted files behind.
            for ((attId, dataB64) in pendingAttachmentWrites) {
                val plainBytes = Base64.decode(dataB64, Base64.DEFAULT)
                attachmentFile(attId).writeBytes(crypto.encryptBytes(plainBytes))
            }

            crypto.snapshotNeedsUpload = true
            scheduleSync()

            ImportSnapshotResult(
                foldersImported = foldersImported,
                notesImported = notesImported,
                backupsImported = backupsImported,
                attachmentsImported = attachmentsImported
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
        if (crypto.isSyncConfigured()) {
            SyncWorker.enqueue(context)
        }
    }

    /**
     * Non-disruptive sync request (ExistingWorkPolicy.KEEP).
     * Does nothing when sync is disabled or not configured.
     */
    fun requestSyncIfConfigured(): Boolean {
        if (!crypto.isSyncConfigured()) return false
        enqueueKeepSync()
        return true
    }

    /**
     * Throttled non-disruptive sync request for app resume / returning to browser.
     * Skips without consuming the throttle window when sync is off.
     */
    fun requestSyncThrottled(): Boolean {
        if (!crypto.isSyncConfigured()) return false
        if (!syncThrottle.shouldRun()) return false
        enqueueKeepSync()
        return true
    }

    suspend fun getUnsyncedCount(): Int = withContext(Dispatchers.IO) {
        dao.getDirtyItemCount()
    }

    fun observeUnsyncedCount(): Flow<Int> = combine(
        dao.observeDirtyFolderCount(),
        dao.observeDirtyNoteCount(),
        dao.observeDirtyBackupCount(),
        dao.observeDirtyAttachmentCount()
    ) { folders, notes, backups, attachments ->
        folders + notes + backups + attachments
    }

    /**
     * Immediately enqueues a catch-up sync if sync is configured and there are
     * unsynced dirty records waiting in the local database.
     */
    suspend fun enqueueCatchUpSyncIfDirty(): Boolean {
        if (!crypto.isSyncConfigured()) return false
        if (getUnsyncedCount() <= 0) return false
        enqueueKeepSync()
        return true
    }

    fun formatHttpError(code: Int): String = when (code) {
        401 -> context.getString(R.string.err_server_http_401)
        403 -> context.getString(R.string.err_server_http_403)
        404 -> context.getString(R.string.err_server_http_404)
        429 -> context.getString(R.string.err_server_http_429)
        in 500..599 -> context.getString(R.string.err_server_http_5xx, code)
        else -> context.getString(R.string.err_server_http, code)
    }

    fun formatConnectionError(throwable: Throwable): String {
        val chain = generateSequence(throwable) { it.cause }.take(10).toList()
        for (t in chain) {
            when (t) {
                is SSLException -> return context.getString(R.string.err_conn_tls)
                is UnknownHostException -> return context.getString(R.string.err_conn_unknown_host)
                is SocketTimeoutException -> return context.getString(R.string.err_conn_timeout)
                is ConnectException -> return context.getString(R.string.err_conn_refused)
            }
        }
        if (chain.any { it is IOException }) {
            return context.getString(R.string.err_conn_network)
        }
        val msg = throwable.message?.trim().orEmpty()
        if (msg.isNotEmpty() && !isTechnicalNetworkMessage(msg)) {
            return msg
        }
        return context.getString(R.string.err_conn_network)
    }

    private fun isTechnicalNetworkMessage(message: String): Boolean {
        val lower = message.lowercase(Locale.ROOT)
        return "ssl=0x" in lower ||
            "boringssl" in lower ||
            "javax.net." in lower ||
            "java.net." in lower
    }

    private fun mapConnectionFailure(throwable: Throwable): Throwable {
        val friendly = formatConnectionError(throwable)
        return if (throwable.message == friendly) throwable else IllegalStateException(friendly, throwable)
    }

    suspend fun testConnection(serverUrl: String, serverToken: String = crypto.serverToken): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = normalizeServerUrl(serverUrl)
            if (cleanUrl.isEmpty()) error(context.getString(R.string.err_enter_server_url))
            serverPolicyError(cleanUrl)?.let { error(it) }
            val req = Request.Builder()
                .url("$cleanUrl/health")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error(formatHttpError(resp.code))
            }

            val vaultId = crypto.getVaultId().ifEmpty { "ping-check-00000000" }
            val syncReq = Request.Builder()
                .url("$cleanUrl/api/v1/sync?since=9999999999999")
                .protected(vaultId, serverToken)
                .get()
                .build()
            http.newCall(syncReq).execute().use { resp ->
                if (!resp.isSuccessful) error(formatHttpError(resp.code))
            }
            context.getString(R.string.connection_ok)
        }.fold(
            onSuccess = { Result.success(it) },
            onFailure = { Result.failure(mapConnectionFailure(it)) }
        )
    }

    suspend fun downloadEncryptedDbFromServer(serverUrlOverride: String? = null, serverTokenOverride: String? = null): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            runCatching {
                val baseUrl = normalizeServerUrl(serverUrlOverride ?: crypto.serverUrl)
                if (baseUrl.isEmpty()) error(context.getString(R.string.err_enter_server_url))
                serverPolicyError(baseUrl)?.let { error(it) }
                val vaultId = crypto.getVaultId()
                require(vaultId.isNotEmpty()) { "Master key is not initialized" }

                val req = Request.Builder()
                    .url("$baseUrl/api/v1/vault/snapshot")
                    .protected(vaultId, serverTokenOverride ?: crypto.serverToken)
                    .get()
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error(formatHttpError(resp.code))
                    val bytes = resp.body?.bytes() ?: error("Empty response from server")
                    require(bytes.size <= MAX_SNAPSHOT_BYTES) {
                        context.getString(R.string.err_snapshot_too_large, MAX_SNAPSHOT_BYTES / (1024 * 1024))
                    }
                    bytes
                }
            }.fold(
                onSuccess = { Result.success(it) },
                onFailure = { Result.failure(mapConnectionFailure(it)) }
            )
        }

    private fun normalizeServerUrl(raw: String): String =
        ServerUrlPolicy.normalizeSelfHostedUrl(raw)

    /** Returns null when the URL satisfies the strict HTTPS-only policy, otherwise a
     *  user-facing error. Guards every sync/download request against cleartext HTTP. */
    private fun serverPolicyError(url: String): String? =
        ServerUrlPolicy.policyError(url)?.let { context.getString(R.string.err_http_non_local) }

    /** Public policy check for the settings screen: null = allowed. */
    fun serverUrlPolicyError(url: String): String? =
        ServerUrlPolicy.policyError(url)?.let { context.getString(R.string.err_http_non_local) }

    /** Cloud server URL policy: requires non-empty https:// URL with a non-empty host. */
    fun cloudServerUrlPolicyError(url: String): String? {
        val clean = url.trim()
        val valid = clean.isNotEmpty() && ServerUrlPolicy.policyError(clean) == null
        return if (valid) null else context.getString(R.string.cloud_err_invalid_server_url)
    }

    /** Returns the cloud base URL and enforces [cloudServerUrlPolicyError] unless a test override is set. */
    private fun requireCloudBaseUrl(): String {
        val baseUrl = cloudBaseUrl()
        if (testCloudBaseUrlOverride == null) {
            cloudServerUrlPolicyError(baseUrl)?.let { error(it) }
        }
        return baseUrl
    }

    internal data class SyncBatchResult(
        val selfHostedResult: Result<Unit>? = null,
        val cloudResult: Result<Unit>? = null
    ) {
        val anyAttempted: Boolean get() = selfHostedResult != null || cloudResult != null
        val anySuccess: Boolean get() = selfHostedResult?.isSuccess == true || cloudResult?.isSuccess == true
        val anyFailure: Boolean get() = selfHostedResult?.isFailure == true || cloudResult?.isFailure == true
        val firstFailure: Throwable?
            get() = selfHostedResult?.exceptionOrNull() ?: cloudResult?.exceptionOrNull()
    }

    suspend fun syncNow(): Result<Unit> {
        val batch = syncNowForWorker()
        val failure = batch.firstFailure
        return if (failure != null) Result.failure(failure) else Result.success(Unit)
    }

    internal suspend fun syncNowForWorker(): SyncBatchResult = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val selfActive = crypto.isSelfHostedSyncConfigured()
            val cloudActive = crypto.isCloudSyncConfigured()
            if (!selfActive && !cloudActive) {
                refreshAggregateSyncStatus()
                return@withContext SyncBatchResult()
            }
            var selfRes: Result<Unit>? = null
            var cloudRes: Result<Unit>? = null
            if (selfActive && crypto.hasMasterKey()) {
                selfRes = runTrackedSync(source = SyncSource.SELF_HOSTED) { syncSelfHostedV1() }
            }
            if (cloudActive && crypto.hasMasterKey()) {
                cloudRes = runTrackedSync(source = SyncSource.CLOUD) { syncCloudV2() }
            }
            refreshAggregateSyncStatus()
            SyncBatchResult(selfHostedResult = selfRes, cloudResult = cloudRes)
        }
    }

    /** Runs only self-hosted v1 sync without touching or failing on cloud sync state. */
    suspend fun syncSelfHostedNow(): Result<Unit> = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            if (!crypto.isSelfHostedSyncConfigured() || !crypto.hasMasterKey()) {
                return@withContext Result.success(Unit)
            }
            val res = runTrackedSync(source = SyncSource.SELF_HOSTED) { syncSelfHostedV1() }
            refreshAggregateSyncStatus()
            res
        }
    }

    /** Runs only Kapsula Cloud v2 sync without touching or failing on self-hosted sync state. */
    suspend fun syncCloudNow(): Result<Unit> = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            if (!crypto.isCloudSyncConfigured() || !crypto.hasMasterKey()) {
                return@withContext Result.success(Unit)
            }
            val res = runTrackedSync(source = SyncSource.CLOUD) { syncCloudV2() }
            refreshAggregateSyncStatus()
            res
        }
    }

    fun clearCloudSyncStatus() {
        _cloudLastSyncError.value = null
        _cloudSyncStatus.value = SyncStatus.Idle
        refreshAggregateSyncStatus()
    }

    fun clearSelfHostedSyncStatus() {
        _selfHostedLastSyncError.value = null
        _selfHostedSyncStatus.value = SyncStatus.Idle
        refreshAggregateSyncStatus()
    }

    internal enum class SyncSource { SELF_HOSTED, CLOUD }

    internal suspend fun runTrackedSync(
        source: SyncSource? = null,
        action: suspend () -> Result<Unit>
    ): Result<Unit> {
        when (source) {
            SyncSource.SELF_HOSTED -> _selfHostedSyncStatus.value = SyncStatus.Syncing
            SyncSource.CLOUD -> _cloudSyncStatus.value = SyncStatus.Syncing
            null -> Unit
        }
        _syncStatus.value = SyncStatus.Syncing
        val result = try {
            action()
        } catch (t: Throwable) {
            Result.failure(t)
        }
        val now = System.currentTimeMillis()
        result.fold(
            onSuccess = {
                recordSyncSuccess(source, now)
                when (source) {
                    SyncSource.SELF_HOSTED -> {
                        _selfHostedLastSyncError.value = null
                        _selfHostedSyncStatus.value = SyncStatus.Idle
                    }
                    SyncSource.CLOUD -> {
                        _cloudLastSyncError.value = null
                        _cloudSyncStatus.value = SyncStatus.Idle
                    }
                    null -> Unit
                }
                _lastSyncError.value = null
                _lastSyncAt.value = maxOf(crypto.cloudLastSyncAt, crypto.selfHostedLastSuccessAt, now)
                _syncStatus.value = SyncStatus.Idle
            },
            onFailure = { err ->
                val message = err.message?.takeIf { it.isNotBlank() } ?: "Sync failed"
                recordSyncFailure(source, now)
                when (source) {
                    SyncSource.SELF_HOSTED -> {
                        _selfHostedLastSyncError.value = message
                        _selfHostedSyncStatus.value = SyncStatus.Error(message)
                    }
                    SyncSource.CLOUD -> {
                        _cloudLastSyncError.value = message
                        _cloudSyncStatus.value = SyncStatus.Error(message)
                    }
                    null -> Unit
                }
                _lastSyncError.value = message
                _syncStatus.value = SyncStatus.Error(message)
            }
        )
        return result
    }

    private fun refreshAggregateSyncStatus() {
        val selfErr = if (crypto.isSelfHostedSyncConfigured()) {
            (_selfHostedSyncStatus.value as? SyncStatus.Error)
        } else {
            null
        }
        val cloudErr = if (crypto.isCloudSyncConfigured()) {
            (_cloudSyncStatus.value as? SyncStatus.Error)
        } else {
            null
        }
        val activeErr = selfErr ?: cloudErr
        if (activeErr != null) {
            _lastSyncError.value = activeErr.message
            _syncStatus.value = activeErr
        } else {
            _lastSyncError.value = null
            _syncStatus.value = SyncStatus.Idle
        }
        val latest = maxOf(crypto.cloudLastSyncAt, crypto.selfHostedLastSuccessAt)
        if (latest > 0L) {
            _lastSyncAt.value = maxOf(_lastSyncAt.value, latest)
        }
    }

    private fun recordSyncSuccess(source: SyncSource?, nowMs: Long) {
        when (source) {
            SyncSource.SELF_HOSTED -> {
                crypto.selfHostedLastSuccessAt = nowMs
                crypto.selfHostedConsecutiveFailures = 0
            }
            SyncSource.CLOUD -> {
                crypto.cloudLastSuccessAt = nowMs
                crypto.cloudConsecutiveFailures = 0
            }
            null -> {
                // Untracked/legacy call: update whichever sources are configured
                if (crypto.isSelfHostedSyncConfigured()) {
                    crypto.selfHostedLastSuccessAt = nowMs
                    crypto.selfHostedConsecutiveFailures = 0
                }
                if (crypto.isCloudSyncConfigured()) {
                    crypto.cloudLastSuccessAt = nowMs
                    crypto.cloudConsecutiveFailures = 0
                }
            }
        }
    }

    private fun recordSyncFailure(source: SyncSource?, nowMs: Long) {
        when (source) {
            SyncSource.SELF_HOSTED -> {
                crypto.selfHostedLastErrorAt = nowMs
                crypto.selfHostedConsecutiveFailures = crypto.selfHostedConsecutiveFailures + 1
            }
            SyncSource.CLOUD -> {
                crypto.cloudLastErrorAt = nowMs
                crypto.cloudConsecutiveFailures = crypto.cloudConsecutiveFailures + 1
            }
            null -> {
                if (crypto.isSelfHostedSyncConfigured()) {
                    crypto.selfHostedLastErrorAt = nowMs
                    crypto.selfHostedConsecutiveFailures = crypto.selfHostedConsecutiveFailures + 1
                }
                if (crypto.isCloudSyncConfigured()) {
                    crypto.cloudLastErrorAt = nowMs
                    crypto.cloudConsecutiveFailures = crypto.cloudConsecutiveFailures + 1
                }
            }
        }
    }

    /**
     * Computes per-source indicator states for the "Kapsula" title letters.
     * Uses the persisted per-source sync history and current configuration.
     */
    internal suspend fun syncIndicatorStates(
        nowMs: Long = System.currentTimeMillis()
    ): Pair<SyncIndicatorState, SyncIndicatorState> {
        val unsynced = runCatching { dao.getDirtyItemCount() }.getOrDefault(0) > 0
        val cloud = resolveSyncIndicatorState(
            SyncIndicatorInput(
                enabledAndConfigured = crypto.isCloudSyncConfigured(),
                lastSuccessAt = crypto.cloudLastSuccessAt,
                lastErrorAt = crypto.cloudLastErrorAt,
                consecutiveFailures = crypto.cloudConsecutiveFailures,
                enabledAt = crypto.cloudEnabledAt,
                hasUnsyncedChanges = unsynced
            ),
            nowMs
        )
        val selfHosted = resolveSyncIndicatorState(
            SyncIndicatorInput(
                enabledAndConfigured = crypto.isSelfHostedSyncConfigured(),
                lastSuccessAt = crypto.selfHostedLastSuccessAt,
                lastErrorAt = crypto.selfHostedLastErrorAt,
                consecutiveFailures = crypto.selfHostedConsecutiveFailures,
                enabledAt = crypto.selfHostedEnabledAt,
                hasUnsyncedChanges = unsynced
            ),
            nowMs
        )
        return cloud to selfHosted
    }

    @androidx.annotation.VisibleForTesting
    internal var testSelfHostedBaseUrlOverride: String? = null

    @androidx.annotation.VisibleForTesting
    internal var testCloudBaseUrlOverride: String? = null

    private fun cloudBaseUrl(): String = testCloudBaseUrlOverride ?: CryptoManager.DEFAULT_CLOUD_SERVER_URL

    private suspend fun syncSelfHostedV1(): Result<Unit> {
        if (!crypto.isSelfHostedSyncConfigured() || !crypto.hasMasterKey()) {
            return Result.success(Unit)
        }
        return runCatching {
            val baseUrl = testSelfHostedBaseUrlOverride ?: normalizeServerUrl(crypto.serverUrl)
            if (baseUrl.isEmpty()) error(context.getString(R.string.err_enter_server_url))
            if (testSelfHostedBaseUrlOverride == null) {
                serverPolicyError(baseUrl)?.let { error(it) }
            }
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
                                put("mime_type", ensureEncryptedMimeType(a.mimeType))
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
                    .protected(vaultId)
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

                    // Folder conflicts: keep both names, rebase onto the server version
                    val folderConflicts = json.optJSONArray("folder_conflicts") ?: JSONArray()
                    for (i in 0 until folderConflicts.length()) {
                        val c = folderConflicts.getJSONObject(i)
                        val folderId = c.getString("folder_id")
                        val serverFolder = c.getJSONObject("server_folder")
                        val local = dao.getFolderById(folderId) ?: continue
                        val merged = mergeConflictingFolder(local, serverFolder)
                        dao.upsertFolder(merged)
                    }
                }
            }

            // 2. Pull remote changes
            val since = crypto.lastSyncTime
            val pullReq = Request.Builder()
                .url("$baseUrl/api/v1/sync?since=$since")
                .protected(vaultId)
                .get()
                .build()

            http.newCall(pullReq).execute().use { resp ->
                if (!resp.isSuccessful) error("Pull failed: HTTP ${resp.code}")
                val json = JSONObject(resp.body?.string() ?: "{}")

                db.withTransaction {
                    val folders = json.optJSONArray("folders") ?: JSONArray()
                    for (i in 0 until folders.length()) {
                        val f = folders.getJSONObject(i)
                        val id = f.getString("id")
                        val existing = dao.getFolderById(id)
                        if (existing == null || !existing.dirty) {
                            val isDeleted = f.getBoolean("deleted")
                            val updatedAt = f.getLong("updated_at")
                            dao.upsertFolder(
                                FolderEntity(
                                    id = id,
                                    parentId = f.optString("parent_id").takeIf { it.isNotEmpty() && it != "null" },
                                    encryptedName = f.getString("encrypted_name"),
                                    depth = f.getInt("depth"),
                                    createdAt = f.getLong("created_at"),
                                    updatedAt = updatedAt,
                                    deleted = isDeleted,
                                    version = f.getInt("version"),
                                    baseVersion = f.getInt("version"),
                                    dirty = false,
                                    deletedAt = if (isDeleted) existing?.deletedAt ?: updatedAt else null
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
                                    readOnly = existing?.readOnly ?: false,
                                    deletedAt = existing?.deletedAt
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
                        val existingAtt = dao.getAttachmentById(id)
                        if (!deleted && dataB64.isNotEmpty()) {
                            attachmentFile(id).writeBytes(Base64.decode(dataB64, Base64.DEFAULT))
                        } else if (deleted) {
                            attachmentFile(id).delete()
                        }
                        attEntities.add(
                            AttachmentEntity(
                                id = id,
                                noteId = a.getString("note_id"),
                                mimeType = ensureEncryptedMimeType(a.getString("mime_type")),
                                encryptedFileName = a.getString("encrypted_file_name"),
                                createdAt = a.getLong("created_at"),
                                deleted = deleted,
                                dirty = false,
                                deletedAt = existingAtt?.deletedAt
                            )
                        )
                    }
                    if (attEntities.isNotEmpty()) {
                        dao.upsertAttachments(attEntities)
                    }
                }

                // Advance the cursor only after the whole pull was applied.
                val syncCursor = json.optLong("sync_cursor", 0L)
                val serverTime = json.optLong("server_time", System.currentTimeMillis())
                crypto.lastSyncTime = if (syncCursor > 0L) syncCursor else serverTime
            }
            // 3. Upload two-factor OpenSSL-encrypted vault database snapshot
            //    so user can easily download & decrypt offline with BOTH password and key.
            if ((hadLocalChanges || since == 0L || crypto.snapshotNeedsUpload) && crypto.hasVaultPassword()) {
                runCatching {
                    val snapshotBytes = buildOpenSslEncryptedSnapshot()
                    val snapReq = Request.Builder()
                        .url("$baseUrl/api/v1/vault/snapshot")
                        .protected(vaultId)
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

    // --- Kapsula Cloud v2 Sync & Account ---

    private fun Request.Builder.cloudProtected(vaultId: String?, token: String = crypto.cloudDeviceToken): Request.Builder {
        if (!vaultId.isNullOrBlank()) header("X-Vault-Id", vaultId)
        if (token.isNotBlank()) header("Authorization", "Bearer $token")
        return this
    }

    private fun executeCloudJson(request: Request): JSONObject {
        val resp = try {
            http.newCall(request).execute()
        } catch (e: java.io.IOException) {
            throw CloudSyncException(
                code = CloudErrorCode.SERVER_UNREACHABLE,
                message = e.message ?: "Server unreachable",
                cause = e
            )
        }
        return resp.use { r ->
            val bodyStr = r.body?.string()
            if (!r.isSuccessful) {
                throw parseCloudError(r.code, bodyStr)
            }
            if (bodyStr.isNullOrBlank()) JSONObject() else JSONObject(bodyStr)
        }
    }

    suspend fun cloudRegister(
        email: String,
        password: String,
        consentAccepted: Boolean = true,
        consentVersion: String = "2026-12-28"
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = requireCloudBaseUrl()
            val body = JSONObject().apply {
                put("email", email.trim())
                put("password", password)
                put("consent_accepted", consentAccepted)
                put("consent_version", consentVersion)
            }.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder()
                .url("$baseUrl/api/v2/auth/register")
                .post(body)
                .build()
            executeCloudJson(req)
            Unit
        }
    }

    suspend fun cloudVerify(email: String, code: String, password: String): Result<CloudAccountInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = requireCloudBaseUrl()
            val body = JSONObject().apply {
                put("email", email.trim())
                put("code", code.trim())
            }.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder()
                .url("$baseUrl/api/v2/auth/verify-email")
                .post(body)
                .build()
            executeCloudJson(req)
            cloudLogin(email, password).getOrThrow()
        }
    }

    suspend fun cloudLogin(email: String, password: String): Result<CloudAccountInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = requireCloudBaseUrl()
            val body = JSONObject().apply {
                put("email", email.trim())
                put("password", password)
                put("device_name", crypto.cloudDeviceName)
            }.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder()
                .url("$baseUrl/api/v2/auth/login")
                .post(body)
                .build()
            val json = executeCloudJson(req)
            saveCloudSessionFromAuthJson(json)
        }
    }

    private suspend fun saveCloudSessionFromAuthJson(json: JSONObject): CloudAccountInfo {
        val token = json.optString("token").takeIf { it.isNotBlank() }
            ?: json.getString("device_token")
        val deviceId = json.getString("device_id")
        val accountJson = json.optJSONObject("account") ?: json
        val account = parseAccountInfoJson(accountJson)
        val cachedPlans = cachedCloudPlans
        if (cachedPlans != null && plansAreStaleForPricing(cachedPlans, account.pricing)) {
            cachedCloudPlans = null
        }
        crypto.cloudDeviceToken = token
        crypto.cloudDeviceId = deviceId
        crypto.cloudEmail = account.email
        val newIdentity = "${cloudBaseUrl().trim()}#${account.email.trim().lowercase()}"
        val storedIdentity = crypto.cloudSyncIdentity
        if (storedIdentity.isBlank() || storedIdentity != newIdentity) {
            dao.markAllDirtyForCloudResync()
            crypto.cloudCursor = ""
            crypto.cloudSyncIdentity = newIdentity
        }
        crypto.cloudSyncEnabled = true
        SyncWorker.schedulePeriodic(context)
        scheduleSync()
        return account
    }

    suspend fun cloudResendCode(email: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = requireCloudBaseUrl()
            val body = JSONObject().apply {
                put("email", email.trim())
            }.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder()
                .url("$baseUrl/api/v2/auth/resend-code")
                .post(body)
                .build()
            executeCloudJson(req)
            Unit
        }
    }

    suspend fun cloudResetRequest(email: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = requireCloudBaseUrl()
            val body = JSONObject().apply {
                put("email", email.trim())
            }.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder()
                .url("$baseUrl/api/v2/auth/password-reset/request")
                .post(body)
                .build()
            executeCloudJson(req)
            Unit
        }
    }

    suspend fun cloudResetPassword(email: String, code: String, newPassword: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = requireCloudBaseUrl()
            val body = JSONObject().apply {
                put("email", email.trim())
                put("code", code.trim())
                put("new_password", newPassword)
            }.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder()
                .url("$baseUrl/api/v2/auth/password-reset/confirm")
                .post(body)
                .build()
            executeCloudJson(req)
            Unit
        }
    }

    suspend fun cloudGetAccount(): Result<CloudAccountInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = requireCloudBaseUrl()
            val token = crypto.cloudDeviceToken
            require(token.isNotBlank()) { "Not signed in" }
            val req = Request.Builder()
                .url("$baseUrl/api/v2/account")
                .cloudProtected(null, token)
                .get()
                .build()
            val json = executeCloudJson(req)
            val account = parseAccountInfoJson(json, json)
            // The in-memory plans cache can predate a server plan change (e.g. a
            // Pro plan added after the app cached the old free+basic response).
            // Invalidate it as soon as the account prices a plan the cache does
            // not describe, so the next cloudGetPlans() refetches the full list.
            val cached = cachedCloudPlans
            if (cached != null && plansAreStaleForPricing(cached, account.pricing)) {
                cachedCloudPlans = null
            }
            account
        }
    }

    suspend fun cloudRevokeDevice(deviceId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = requireCloudBaseUrl()
            val token = crypto.cloudDeviceToken
            require(token.isNotBlank()) { "Not signed in" }
            val req = Request.Builder()
                .url("$baseUrl/api/v2/devices/$deviceId/revoke")
                .cloudProtected(null, token)
                .post(ByteArray(0).toRequestBody(null))
                .build()
            executeCloudJson(req)
            Unit
        }
    }

    suspend fun cloudGetPlans(forceRefresh: Boolean = false): Result<CloudPlansResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val cached = cachedCloudPlans
            if (!forceRefresh && cached != null) {
                return@runCatching cached
            }
            val baseUrl = requireCloudBaseUrl()
            val req = Request.Builder()
                .url("$baseUrl/api/v2/plans")
                .get()
                .build()
            val json = executeCloudJson(req)
            val parsed = parsePlansResponseJson(json)
            cachedCloudPlans = parsed
            parsed
        }
    }

    suspend fun cloudCreatePayment(
        plan: String,
        period: CloudBillingPeriod
    ): Result<CloudBillingPaymentResult> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = requireCloudBaseUrl()
            val token = crypto.cloudDeviceToken
            require(token.isNotBlank()) { "Not signed in" }
            val body = JSONObject().apply {
                put("plan", plan.trim().lowercase())
                put("period", period.apiValue)
            }.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder()
                .url("$baseUrl/api/v2/billing/payment")
                .cloudProtected(null, token)
                .post(body)
                .build()
            val json = executeCloudJson(req)
            parseBillingPaymentJson(json)
        }
    }

    fun cloudLogout() {
        crypto.clearCloudAuth()
        clearCloudSyncStatus()
        cachedCloudPlans = null
    }

    suspend fun cloudDeleteAccount(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = requireCloudBaseUrl()
            val token = crypto.cloudDeviceToken
            require(token.isNotBlank()) { "Not signed in" }
            val req = Request.Builder()
                .url("$baseUrl/api/v2/account")
                .cloudProtected(null, token)
                .delete()
                .build()
            executeCloudJson(req)
            crypto.clearCloudAuth()
            clearCloudSyncStatus()
            Unit
        }
    }

    fun formatCloudError(error: Throwable): String {
        val cloudErr = error as? CloudSyncException
            ?: return error.message ?: context.getString(R.string.cloud_err_unknown)
        return when (cloudErr.code) {
            CloudErrorCode.INVALID_CREDENTIALS -> context.getString(R.string.cloud_err_invalid_credentials)
            CloudErrorCode.EMAIL_NOT_VERIFIED -> context.getString(R.string.cloud_err_email_not_verified)
            CloudErrorCode.ACCOUNT_BLOCKED -> context.getString(R.string.cloud_err_account_blocked)
            CloudErrorCode.STORAGE_LIMIT_EXCEEDED -> context.getString(R.string.cloud_err_storage_limit)
            CloudErrorCode.TRAFFIC_LIMIT_EXCEEDED -> context.getString(
                R.string.cloud_err_traffic_limit,
                cloudErr.windowDays ?: app.kapsula.data.repo.DEFAULT_TRAFFIC_WINDOW_DAYS
            )
            CloudErrorCode.SUBSCRIPTION_EXPIRED -> context.getString(R.string.cloud_err_subscription_expired)
            CloudErrorCode.CANNOT_REVOKE_CURRENT_DEVICE -> context.getString(R.string.cloud_err_cannot_revoke_current)
            CloudErrorCode.WEAK_PASSWORD -> context.getString(R.string.cloud_err_weak_password)
            CloudErrorCode.CONSENT_REQUIRED -> context.getString(R.string.cloud_err_consent_required)
            CloudErrorCode.INVALID_EMAIL -> context.getString(R.string.cloud_err_invalid_email)
            CloudErrorCode.INVALID_OR_EXPIRED_CODE -> context.getString(R.string.cloud_err_invalid_code)
            CloudErrorCode.ALREADY_VERIFIED -> context.getString(R.string.cloud_err_already_verified)
            CloudErrorCode.EMAIL_ALREADY_REGISTERED -> context.getString(R.string.cloud_err_email_taken)
            CloudErrorCode.TOO_MANY_REQUESTS -> context.getString(R.string.cloud_err_too_many_requests)
            CloudErrorCode.EMAIL_NOT_CONFIGURED -> context.getString(R.string.cloud_err_email_not_configured)
            CloudErrorCode.BILLING_DISABLED -> context.getString(R.string.cloud_plan_billing_unavailable)
            CloudErrorCode.DEVICE_NOT_FOUND -> context.getString(R.string.cloud_err_device_not_found)
            CloudErrorCode.SERVER_UNREACHABLE -> context.getString(R.string.cloud_err_server_unreachable)
            CloudErrorCode.HTTP_ERROR -> cloudErr.serverMessage?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.err_server_http, cloudErr.httpCode)
        }
    }

    private suspend fun syncCloudV2(): Result<Unit> {
        val token = crypto.cloudDeviceToken
        if (token.isBlank() || !crypto.hasMasterKey()) {
            return Result.success(Unit)
        }
        return runCatching {
            val baseUrl = requireCloudBaseUrl()
            val vaultId = crypto.getVaultId()

            // 1. Push dirty changes in batches (folders sorted by depth so parents go first)
            val dirtyFolders = dao.getDirtyFolders().sortedBy { it.depth }
            val dirtyNotes = dao.getDirtyNotes()
            val dirtyBackups = dao.getDirtyBackups()
            val dirtyAttachments = dao.getDirtyAttachments()

            val batchSize = CLOUD_PUSH_BATCH_SIZE
            val folderBatches = dirtyFolders.chunked(batchSize)
            val noteBatches = dirtyNotes.chunked(batchSize)
            val backupBatches = dirtyBackups.chunked(batchSize)
            val attBatches = dirtyAttachments.chunked(batchSize)
            val totalBatches = maxOf(
                folderBatches.size,
                noteBatches.size,
                backupBatches.size,
                attBatches.size
            )

            for (batchIdx in 0 until totalBatches) {
                val fBatch = folderBatches.getOrElse(batchIdx) { emptyList() }
                val nBatch = noteBatches.getOrElse(batchIdx) { emptyList() }
                val bBatch = backupBatches.getOrElse(batchIdx) { emptyList() }
                val aBatch = attBatches.getOrElse(batchIdx) { emptyList() }

                val payload = JSONObject().apply {
                    put("folders", JSONArray().apply {
                        fBatch.forEach { f ->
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
                        nBatch.forEach { n ->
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
                        bBatch.forEach { b ->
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
                        aBatch.forEach { a ->
                            val encFile = attachmentFile(a.id)
                            val sizeBytes = if (!a.deleted && encFile.exists()) encFile.length() else 0L
                            put(JSONObject().apply {
                                put("id", a.id)
                                put("note_id", a.noteId)
                                put("mime_type", ensureEncryptedMimeType(a.mimeType))
                                put("encrypted_file_name", a.encryptedFileName)
                                put("size_bytes", sizeBytes)
                                put("created_at", a.createdAt)
                                put("deleted", a.deleted)
                            })
                        }
                    })
                }

                val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
                val pushReq = Request.Builder()
                    .url("$baseUrl/api/v2/sync/push")
                    .cloudProtected(vaultId, token)
                    .post(body)
                    .build()

                val json = executeCloudJson(pushReq)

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
                val appliedAttSet = mutableSetOf<String>()
                for (i in 0 until appliedAttachments.length()) {
                    appliedAttSet.add(appliedAttachments.getString(i))
                }

                // Upload attachment bodies for non-deleted dirty attachments in this batch,
                // and only mark an attachment synced once its body (if any) is also uploaded.
                val attById = aBatch.associateBy { it.id }
                val syncedAttIds = mutableListOf<String>()
                for (attId in appliedAttSet) {
                    val att = attById[attId]
                    val encFile = attachmentFile(attId)
                    if (att != null && !att.deleted && encFile.exists()) {
                        val putReq = Request.Builder()
                            .url("$baseUrl/api/v2/attachments/$attId")
                            .cloudProtected(vaultId, token)
                            .put(encFile.readBytes().toRequestBody("application/octet-stream".toMediaType()))
                            .build()
                        executeCloudJson(putReq)
                    }
                    syncedAttIds.add(attId)
                }
                if (syncedAttIds.isNotEmpty()) {
                    dao.markAttachmentsSynced(syncedAttIds)
                }

                val conflicts = json.optJSONArray("conflicts") ?: JSONArray()
                for (i in 0 until conflicts.length()) {
                    val c = conflicts.getJSONObject(i)
                    val noteId = c.getString("note_id")
                    val serverNote = c.getJSONObject("server_note")
                    val local = dao.getNoteById(noteId) ?: continue
                    dao.upsertNote(mergeConflictingNote(local, serverNote))
                }

                val folderConflicts = json.optJSONArray("folder_conflicts") ?: JSONArray()
                for (i in 0 until folderConflicts.length()) {
                    val c = folderConflicts.getJSONObject(i)
                    val folderId = c.getString("folder_id")
                    val serverFolder = c.getJSONObject("server_folder")
                    val local = dao.getFolderById(folderId) ?: continue
                    dao.upsertFolder(mergeConflictingFolder(local, serverFolder))
                }
            }

            // 2. Pull remote changes in a loop while has_more
            var cursor = crypto.cloudCursor
            var hasMore: Boolean
            do {
                val pullUrl = buildSyncV2Url(baseUrl, cursor, CLOUD_PULL_LIMIT)
                val pullReq = Request.Builder()
                    .url(pullUrl)
                    .cloudProtected(vaultId, token)
                    .get()
                    .build()

                val json = executeCloudJson(pullReq)
                val attachmentsToDownload = mutableListOf<String>()

                db.withTransaction {
                    val folders = json.optJSONArray("folders") ?: JSONArray()
                    for (i in 0 until folders.length()) {
                        val f = folders.getJSONObject(i)
                        val id = f.getString("id")
                        val existing = dao.getFolderById(id)
                        if (existing == null || !existing.dirty) {
                            val isDeleted = f.getBoolean("deleted")
                            val updatedAt = f.getLong("updated_at")
                            dao.upsertFolder(
                                FolderEntity(
                                    id = id,
                                    parentId = f.optString("parent_id").takeIf { it.isNotEmpty() && it != "null" },
                                    encryptedName = f.getString("encrypted_name"),
                                    depth = f.getInt("depth"),
                                    createdAt = f.getLong("created_at"),
                                    updatedAt = updatedAt,
                                    deleted = isDeleted,
                                    version = f.getInt("version"),
                                    baseVersion = f.getInt("version"),
                                    dirty = false,
                                    deletedAt = if (isDeleted) existing?.deletedAt ?: updatedAt else null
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
                                    readOnly = existing?.readOnly ?: false,
                                    deletedAt = existing?.deletedAt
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
                        val existingAtt = dao.getAttachmentById(id)
                        if (deleted) {
                            attachmentFile(id).delete()
                        } else if (!attachmentFile(id).exists()) {
                            attachmentsToDownload.add(id)
                        }
                        attEntities.add(
                            AttachmentEntity(
                                id = id,
                                noteId = a.getString("note_id"),
                                mimeType = ensureEncryptedMimeType(a.getString("mime_type")),
                                encryptedFileName = a.getString("encrypted_file_name"),
                                createdAt = a.getLong("created_at"),
                                deleted = deleted,
                                dirty = false,
                                deletedAt = existingAtt?.deletedAt
                            )
                        )
                    }
                    if (attEntities.isNotEmpty()) {
                        dao.upsertAttachments(attEntities)
                    }
                }

                // Download missing attachment bodies for this page before advancing cursor
                for (attId in attachmentsToDownload) {
                    val getAttReq = Request.Builder()
                        .url("$baseUrl/api/v2/attachments/$attId")
                        .cloudProtected(vaultId, token)
                        .get()
                        .build()
                    val resp = try {
                        http.newCall(getAttReq).execute()
                    } catch (e: java.io.IOException) {
                        throw CloudSyncException(
                            code = CloudErrorCode.SERVER_UNREACHABLE,
                            message = e.message ?: "Server unreachable",
                            cause = e
                        )
                    }
                    resp.use { r ->
                        when {
                            r.isSuccessful -> {
                                val bytes = r.body?.bytes()
                                if (bytes != null) {
                                    attachmentFile(attId).writeBytes(bytes)
                                }
                            }
                            r.code == 404 -> {
                                attachmentFile(attId).delete()
                            }
                            else -> {
                                throw parseCloudError(r.code, r.body?.string())
                            }
                        }
                    }
                }

                val nextCursor = if (json.has("next_cursor") && !json.isNull("next_cursor")) {
                    val raw = json.opt("next_cursor")
                    when (raw) {
                        is Number -> raw.toLong().toString()
                        is String -> raw.trim()
                        else -> ""
                    }
                } else {
                    ""
                }
                val serverHasMore = json.optBoolean("has_more", false)
                if (nextCursor.isNotEmpty()) {
                    crypto.cloudCursor = nextCursor
                }
                hasMore = serverHasMore && nextCursor.isNotEmpty() && nextCursor != cursor
                cursor = nextCursor
            } while (hasMore)

            crypto.cloudLastSyncAt = System.currentTimeMillis()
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
            deletedAt = null,
            baseVersion = serverVer,
            version = serverVer + 1,
            dirty = true
        )
    }

    /** Merges a folder whose push was rejected by the server (stale
     *  base_version). Both names are kept so no rename is lost. */
    private fun mergeConflictingFolder(local: FolderEntity, serverJson: JSONObject): FolderEntity {
        val untitled = context.getString(R.string.untitled)
        val localName = safeDecrypt(local.encryptedName, untitled)
        val serverName = safeDecrypt(serverJson.getString("encrypted_name"), untitled)
        val mergedName = if (localName == serverName) localName else "$localName / $serverName"
        val serverVer = serverJson.getInt("version")
        return local.copy(
            encryptedName = crypto.encrypt(mergedName),
            updatedAt = System.currentTimeMillis(),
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

    private fun decryptMimeType(storedOrWire: String, fallback: String = "application/octet-stream"): String {
        if (storedOrWire.isBlank()) return fallback
        return try {
            crypto.decrypt(storedOrWire).takeIf { it.isNotBlank() } ?: storedOrWire
        } catch (_: Exception) {
            // Legacy unencrypted MIME type (e.g. "image/jpeg", "audio/mp4")
            storedOrWire
        }
    }

    private fun ensureEncryptedMimeType(storedOrWire: String): String {
        if (storedOrWire.isBlank()) return crypto.encrypt("application/octet-stream")
        return try {
            val decrypted = crypto.decrypt(storedOrWire)
            if (decrypted.isNotBlank()) storedOrWire else crypto.encrypt(storedOrWire)
        } catch (_: Exception) {
            crypto.encrypt(storedOrWire)
        }
    }

    /** Registers an FCM push token with the configured v1 self-hosted or v2 cloud server. */
    suspend fun registerPushToken(token: String): Result<Unit> =
        postPushToken(endpoint = "register", token = token)

    /** Unregisters an FCM push token from the configured v1 self-hosted or v2 cloud server. */
    suspend fun unregisterPushToken(token: String): Result<Unit> =
        postPushToken(endpoint = "unregister", token = token)

    private suspend fun postPushToken(endpoint: String, token: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val trimmed = token.trim()
                require(trimmed.isNotEmpty()) { "Push token must not be blank" }
                val body = JSONObject()
                    .apply { put("token", trimmed) }
                    .toString()
                    .toRequestBody("application/json; charset=utf-8".toMediaType())

                val request = when {
                    crypto.isSelfHostedSyncConfigured() -> {
                        check(crypto.isSelfHostedSyncConfigured() && crypto.serverUrl.isNotBlank() && crypto.hasMasterKey()) {
                            "Sync is not configured"
                        }
                        val baseUrl = testSelfHostedBaseUrlOverride ?: normalizeServerUrl(crypto.serverUrl)
                        if (baseUrl.isEmpty()) error(context.getString(R.string.err_enter_server_url))
                        if (testSelfHostedBaseUrlOverride == null) {
                            serverPolicyError(baseUrl)?.let { error(it) }
                        }
                        val vaultId = crypto.getVaultId()
                        Request.Builder()
                            .url("$baseUrl/api/v1/push/$endpoint")
                            .protected(vaultId)
                            .post(body)
                            .build()
                    }
                    crypto.isCloudSyncConfigured() -> {
                        val baseUrl = requireCloudBaseUrl()
                        val deviceToken = crypto.cloudDeviceToken
                        check(deviceToken.isNotBlank()) { "Cloud device token is missing" }
                        val vaultId = crypto.getVaultId()
                        Request.Builder()
                            .url("$baseUrl/api/v2/push/$endpoint")
                            .cloudProtected(vaultId, deviceToken)
                            .post(body)
                            .build()
                    }
                    else -> error("Sync is disabled")
                }

                http.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        error("Push $endpoint failed: HTTP ${resp.code}")
                    }
                }
            }
        }

    companion object {
        internal fun createHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

        const val MAX_ITEMS_PER_FOLDER = 1000
        const val MAX_FOLDER_DEPTH = 100
        const val MAX_ATTACHMENT_BYTES = 24 * 1024 * 1024
        const val MAX_SNAPSHOT_BYTES = 64 * 1024 * 1024
        const val CLOUD_PUSH_BATCH_SIZE = 200
        const val CLOUD_PULL_LIMIT = 500

        /**
         * Returns [desiredTitle] when not present in [existingTitles], otherwise
         * appends the lowest positive integer suffix (`Title1`, `Title2`, …)
         * that is not already in [existingTitles].
         */
        fun pickUniqueTitle(desiredTitle: String, existingTitles: Set<String>): String {
            if (desiredTitle !in existingTitles) return desiredTitle
            var index = 1
            while ("$desiredTitle$index" in existingTitles) {
                index += 1
            }
            return "$desiredTitle$index"
        }
    }
}
