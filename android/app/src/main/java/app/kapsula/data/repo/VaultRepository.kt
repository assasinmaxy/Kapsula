package app.kapsula.data.repo

import android.content.Context
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.BackupEntity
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
    val version: Int
)

data class BackupItem(
    val id: String,
    val noteId: String,
    val title: String,
    val content: String,
    val createdAt: Long
)

class LimitExceededException(message: String) : IllegalStateException(message)

class VaultRepository(
    private val context: Context,
    private val crypto: CryptoManager,
    private val db: KapsulaDatabase
) {
    private val dao = db.dao()
    private val syncMutex = Mutex()
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    fun observeFolders(parentId: String?): Flow<List<FolderItem>> {
        val source = if (parentId == null) dao.observeRootFolders() else dao.observeChildFolders(parentId)
        return source.map { list ->
            list.map {
                FolderItem(
                    id = it.id,
                    parentId = it.parentId,
                    name = safeDecrypt(it.encryptedName, "Без названия"),
                    depth = it.depth,
                    createdAt = it.createdAt,
                    updatedAt = it.updatedAt
                )
            }
        }
    }

    fun observeNotes(folderId: String?): Flow<List<NoteItem>> {
        val source = if (folderId == null) dao.observeRootNotes() else dao.observeFolderNotes(folderId)
        return source.map { list ->
            list.map {
                NoteItem(
                    id = it.id,
                    folderId = it.folderId,
                    title = safeDecrypt(it.encryptedTitle, "Без названия"),
                    content = safeDecrypt(it.encryptedContent, ""),
                    createdAt = it.createdAt,
                    updatedAt = it.updatedAt,
                    version = it.version
                )
            }
        }
    }

    suspend fun getFolder(id: String): FolderItem? = withContext(Dispatchers.IO) {
        dao.getFolderById(id)?.takeIf { !it.deleted }?.let {
            FolderItem(
                id = it.id,
                parentId = it.parentId,
                name = safeDecrypt(it.encryptedName, "Без названия"),
                depth = it.depth,
                createdAt = it.createdAt,
                updatedAt = it.updatedAt
            )
        }
    }

    suspend fun getNote(id: String): NoteItem? = withContext(Dispatchers.IO) {
        dao.getNoteById(id)?.takeIf { !it.deleted }?.let {
            NoteItem(
                id = it.id,
                folderId = it.folderId,
                title = safeDecrypt(it.encryptedTitle, "Без названия"),
                content = safeDecrypt(it.encryptedContent, ""),
                createdAt = it.createdAt,
                updatedAt = it.updatedAt,
                version = it.version
            )
        }
    }

    suspend fun createFolder(parentId: String?, name: String): FolderItem = withContext(Dispatchers.IO) {
        val trimmed = name.trim().ifEmpty { "Новая папка" }
        val depth = if (parentId == null) {
            val count = dao.countRootFolders()
            if (count >= MAX_ITEMS_PER_FOLDER) {
                throw LimitExceededException("Достигнут лимит папок в корне ($MAX_ITEMS_PER_FOLDER)")
            }
            0
        } else {
            val parent = dao.getFolderById(parentId)
                ?: throw IllegalArgumentException("Родительская папка не найдена")
            val nextDepth = parent.depth + 1
            if (nextDepth >= MAX_FOLDER_DEPTH) {
                throw LimitExceededException("Достигнута максимальная глубина вложенности ($MAX_FOLDER_DEPTH)")
            }
            val count = dao.countSubfolders(parentId)
            if (count >= MAX_ITEMS_PER_FOLDER) {
                throw LimitExceededException("Достигнут лимит подпапок ($MAX_ITEMS_PER_FOLDER)")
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

    suspend fun createNote(folderId: String?, title: String, content: String): NoteItem = withContext(Dispatchers.IO) {
        val count = if (folderId == null) dao.countRootNotes() else dao.countNotesInFolder(folderId)
        if (count >= MAX_ITEMS_PER_FOLDER) {
            throw LimitExceededException("Достигнут лимит заметок в директории ($MAX_ITEMS_PER_FOLDER)")
        }
        val cleanTitle = title.trim().ifEmpty { "Новая заметка" }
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
        val cleanTitle = title.trim().ifEmpty { "Без названия" }
        if (oldTitle == cleanTitle && oldContent == content) {
            return@withContext NoteItem(
                id = existing.id,
                folderId = existing.folderId,
                title = oldTitle,
                content = oldContent,
                createdAt = existing.createdAt,
                updatedAt = existing.updatedAt,
                version = existing.version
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
        NoteItem(updated.id, updated.folderId, cleanTitle, content, updated.createdAt, now, updated.version)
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

    suspend fun getBackups(noteId: String): List<BackupItem> = withContext(Dispatchers.IO) {
        dao.getBackupsForNote(noteId).map {
            BackupItem(
                id = it.id,
                noteId = it.noteId,
                title = safeDecrypt(it.encryptedTitle, "Без названия"),
                content = safeDecrypt(it.encryptedContent, ""),
                createdAt = it.createdAt
            )
        }
    }

    suspend fun restoreBackup(noteId: String, backupId: String): NoteItem? = withContext(Dispatchers.IO) {
        val backup = dao.getBackupsForNote(noteId).firstOrNull { it.id == backupId } ?: return@withContext null
        createBackupSnapshotIfNeeded(noteId)
        val title = safeDecrypt(backup.encryptedTitle, "Без названия")
        val content = safeDecrypt(backup.encryptedContent, "")
        updateNote(noteId, title, content)
    }

    suspend fun getAllFoldersDecrypted(): List<FolderItem> = withContext(Dispatchers.IO) {
        dao.getAllActiveFolders().map {
            FolderItem(
                id = it.id,
                parentId = it.parentId,
                name = safeDecrypt(it.encryptedName, "Без названия"),
                depth = it.depth,
                createdAt = it.createdAt,
                updatedAt = it.updatedAt
            )
        }
    }

    suspend fun getAllNotesDecrypted(): List<NoteItem> = withContext(Dispatchers.IO) {
        dao.getAllActiveNotes().map {
            NoteItem(
                id = it.id,
                folderId = it.folderId,
                title = safeDecrypt(it.encryptedTitle, "Без названия"),
                content = safeDecrypt(it.encryptedContent, ""),
                createdAt = it.createdAt,
                updatedAt = it.updatedAt,
                version = it.version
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

    fun scheduleSync() {
        if (crypto.syncEnabled && crypto.serverUrl.isNotBlank() && crypto.serverToken.isNotBlank()) {
            SyncWorker.enqueue(context)
        }
    }

    suspend fun testConnection(serverUrl: String, token: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = normalizeServerUrl(serverUrl)
            if (cleanUrl.isEmpty()) error("Укажите адрес сервера")
            val req = Request.Builder()
                .url("$cleanUrl/health")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Сервер вернул HTTP ${resp.code}")
            }

            val vaultId = crypto.getVaultId().ifEmpty { "ping-check-000000" }
            val authReq = Request.Builder()
                .url("$cleanUrl/api/v1/sync?since=9999999999999")
                .header("Authorization", "Bearer ${token.trim()}")
                .header("X-Vault-Id", vaultId)
                .get()
                .build()
            http.newCall(authReq).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) error("Неверный токен сервера (${resp.code})")
                if (!resp.isSuccessful) error("Ошибка авторизации: HTTP ${resp.code}")
            }
            "Подключение успешно"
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
        if (!crypto.syncEnabled || crypto.serverUrl.isBlank() || crypto.serverToken.isBlank() || !crypto.hasMasterKey()) {
            return@withContext Result.success(Unit)
        }
        runCatching {
            val baseUrl = crypto.serverUrl
            val token = crypto.serverToken
            val vaultId = crypto.getVaultId()

            // 1. Push dirty changes
            val dirtyFolders = dao.getDirtyFolders()
            val dirtyNotes = dao.getDirtyNotes()
            val dirtyBackups = dao.getDirtyBackups()

            if (dirtyFolders.isNotEmpty() || dirtyNotes.isNotEmpty() || dirtyBackups.isNotEmpty()) {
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
                }

                val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
                val pushReq = Request.Builder()
                    .url("$baseUrl/api/v1/sync/push")
                    .header("Authorization", "Bearer $token")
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
                .header("Authorization", "Bearer $token")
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
                    if (existing == null) {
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
                                dirty = false
                            )
                        )
                    } else if (!existing.dirty) {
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
                                dirty = false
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

                val serverTime = json.optLong("server_time", System.currentTimeMillis())
                crypto.lastSyncTime = serverTime
            }
        }
        }
    }

    private fun mergeConflictingNote(local: NoteEntity, serverJson: JSONObject): NoteEntity {
        val localTitle = safeDecrypt(local.encryptedTitle, "Без названия")
        val localContent = safeDecrypt(local.encryptedContent, "")
        val serverTitle = safeDecrypt(serverJson.getString("encrypted_title"), "Без названия")
        val serverContent = safeDecrypt(serverJson.getString("encrypted_content"), "")

        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        val localTimeStr = fmt.format(Date(local.updatedAt))
        val serverTimeStr = fmt.format(Date(serverJson.getLong("updated_at")))

        val mergedTitle = if (localTitle == serverTitle) localTitle else "$localTitle / $serverTitle"
        val mergedContent = if (localContent == serverContent) {
            localContent
        } else {
            buildString {
                appendLine("<<<<<<< Локальная версия ($localTimeStr)")
                appendLine(localContent)
                appendLine("=======")
                appendLine(serverContent)
                append(">>>>>>> Версия с сервера ($serverTimeStr)")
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
