package app.kapsula.export

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import app.kapsula.R
import app.kapsula.data.repo.AttachmentItem
import app.kapsula.data.repo.NoteItem
import app.kapsula.data.repo.VaultRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

class ImportExportManager(
    private val context: Context,
    private val repo: VaultRepository
) {
    suspend fun exportNoteToUri(note: NoteItem, targetUri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val content = formatPlainTextExport(note.title, note.content)
            context.contentResolver.openOutputStream(targetUri)?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
            } ?: error(context.getString(R.string.err_open_file_write))
        }
    }

    suspend fun exportFolderToTree(folderId: String?, treeUri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
                ?: error(context.getString(R.string.err_open_dir))
            exportFolderToDocumentTree(folderId, rootDoc).getOrThrow()
        }
    }

    internal suspend fun exportFolderToDocumentTree(
        folderId: String?,
        rootDoc: DocumentFile
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val folders = repo.getAllFoldersDecrypted()
            val notes = repo.getAllNotesDecrypted()

            val folderMap = folders.groupBy { it.parentId }
            val notesMap = notes.groupBy { it.folderId }

            val exportRootDoc = if (folderId == null) {
                rootDoc
            } else {
                val targetFolder = folders.firstOrNull { it.id == folderId }
                    ?: error(context.getString(R.string.err_folder_not_found))
                val safeDir = sanitizeFileName(targetFolder.name)
                rootDoc.findFile(safeDir)?.takeIf { it.isDirectory }
                    ?: rootDoc.createDirectory(safeDir)
                    ?: error(context.getString(R.string.err_create_export_folder))
            }

            var exportedCount = 0
            var attachmentsDir: DocumentFile? = null
            val usedAttachmentNames = mutableSetOf<String>()
            val exportedAttachmentNames = mutableMapOf<String, String>()

            suspend fun getOrCreateAttachmentsDir(): DocumentFile? {
                attachmentsDir?.let { return it }
                val dir = exportRootDoc.findFile(ATTACHMENTS_DIR)?.takeIf { it.isDirectory }
                    ?: exportRootDoc.createDirectory(ATTACHMENTS_DIR)
                attachmentsDir = dir
                return dir
            }

            suspend fun exportAttachmentFile(
                attachmentId: String,
                meta: AttachmentItem?,
                fallbackAlt: String,
                isAudio: Boolean
            ): String? {
                exportedAttachmentNames[attachmentId]?.let { return it }
                val bytes = repo.loadAttachmentBytes(attachmentId) ?: return null
                val dir = getOrCreateAttachmentsDir() ?: return null

                val defaultExt = if (isAudio) "m4a" else "jpg"
                val rawName = meta?.fileName?.takeIf { it.isNotBlank() }
                    ?: fallbackAlt.takeIf { it.isNotBlank() }
                    ?: attachmentId
                val sanitized = sanitizeFileName(rawName)
                val withExt = ensureExtension(sanitized, meta?.mimeType, defaultExt)
                val uniqueName = allocateUniqueFileName(withExt, usedAttachmentNames)

                dir.findFile(uniqueName)?.delete()
                val mime = meta?.mimeType ?: if (isAudio) "audio/mp4" else "image/jpeg"
                val fileDoc = createDocFile(dir, mime, uniqueName) ?: return null
                openDocOutputStream(fileDoc)?.use { out ->
                    out.write(bytes)
                } ?: return null

                exportedAttachmentNames[attachmentId] = uniqueName
                return uniqueName
            }

            suspend fun rewriteNoteAttachments(
                note: NoteItem,
                depth: Int
            ): String {
                if (!note.content.contains(KAPSULA_ATTACHMENT_PREFIX)) {
                    return note.content
                }
                val attachmentsById = repo.getAttachmentsForNote(note.id).associateBy { it.id }
                val relPrefix = "../".repeat(depth) + "$ATTACHMENTS_DIR/"

                val sb = StringBuilder(note.content.length)
                var lastIndex = 0
                for (match in KAPSULA_ATTACHMENT_LINK_REGEX.findAll(note.content)) {
                    sb.append(note.content, lastIndex, match.range.first)
                    val prefix = match.groupValues[1]
                    val alt = match.groupValues[2]
                    val attId = match.groupValues[3]
                    val isAudio = prefix == "!audio"
                    val exportedName = exportAttachmentFile(
                        attachmentId = attId,
                        meta = attachmentsById[attId],
                        fallbackAlt = alt,
                        isAudio = isAudio
                    )
                    if (exportedName != null) {
                        val relPath = "$relPrefix$exportedName"
                        if (isAudio) {
                            val label = alt.ifBlank { exportedName }
                            sb.append("[$label]($relPath)")
                        } else {
                            sb.append("![$alt]($relPath)")
                        }
                    } else {
                        sb.append(match.value)
                    }
                    lastIndex = match.range.last + 1
                }
                sb.append(note.content, lastIndex, note.content.length)
                return sb.toString()
            }

            suspend fun exportRecursive(
                currentFolderId: String?,
                currentDoc: DocumentFile,
                depth: Int
            ) {
                val currentNotes = notesMap[currentFolderId].orEmpty()
                val usedNames = mutableSetOf<String>()
                for (note in currentNotes) {
                    val baseName = sanitizeFileName(note.title)
                    var candidate = "$baseName.md"
                    var suffix = 2
                    while (!usedNames.add(candidate.lowercase())) {
                        candidate = "$baseName ($suffix).md"
                        suffix++
                    }
                    currentDoc.findFile(candidate)?.delete()
                    val fileDoc = createDocFile(currentDoc, "text/markdown", candidate)
                    if (fileDoc != null) {
                        val rewrittenContent = rewriteNoteAttachments(note, depth)
                        val content = formatPlainTextExport(note.title, rewrittenContent)
                        openDocOutputStream(fileDoc)?.use { out ->
                            out.write(content.toByteArray(Charsets.UTF_8))
                        }
                        exportedCount++
                    }
                }
                val subFolders = folderMap[currentFolderId].orEmpty()
                for (sub in subFolders) {
                    val safeDir = sanitizeFileName(sub.name)
                    val subDoc = currentDoc.findFile(safeDir)?.takeIf { it.isDirectory }
                        ?: currentDoc.createDirectory(safeDir)
                    if (subDoc != null) {
                        exportRecursive(sub.id, subDoc, depth + 1)
                    }
                }
            }

            exportRecursive(folderId, exportRootDoc, 0)
            exportedCount
        }
    }

    suspend fun importFileToFolder(fileUri: Uri, targetFolderId: String?): Result<NoteItem> = withContext(Dispatchers.IO) {
        runCatching {
            val doc = DocumentFile.fromSingleUri(context, fileUri)
            val rawName = doc?.name ?: "${context.getString(R.string.imported_note_default)}.md"
            val title = rawName.substringBeforeLast('.').ifBlank { rawName }
            val rawText = context.contentResolver.openInputStream(fileUri)?.use { input ->
                input.bufferedReader(Charsets.UTF_8).readText()
            } ?: error(context.getString(R.string.err_read_file))
            val text = stripLeadingTitleIfMatching(title, stripYamlFrontmatter(rawText))
            repo.createNote(targetFolderId, title, text)
        }
    }

    suspend fun importTreeToFolder(treeUri: Uri, targetFolderId: String?): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
                ?: error(context.getString(R.string.err_open_dir))
            importDocumentTreeToFolder(rootDoc, targetFolderId).getOrThrow()
        }
    }

    internal suspend fun importDocumentTreeToFolder(
        rootDoc: DocumentFile,
        targetFolderId: String?
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val treeIndex = buildTreeIndex(rootDoc)
            var importedCount = 0

            suspend fun importRecursive(
                doc: DocumentFile,
                parentFolderId: String?,
                currentRelDir: List<String>
            ) {
                for (child in doc.listFiles()) {
                    if (child.isDirectory) {
                        val dirName = child.name ?: context.getString(R.string.folder_default_name)
                        if (dirName.startsWith(".")) continue
                        if (dirName.equals(ATTACHMENTS_DIR, ignoreCase = true) && !containsImportableNotes(child)) {
                            continue
                        }
                        val created = repo.createFolder(parentFolderId, dirName)
                        importRecursive(child, created.id, currentRelDir + dirName)
                    } else if (child.isFile) {
                        val name = child.name ?: continue
                        val lower = name.lowercase()
                        if (lower.endsWith(".md") || lower.endsWith(".txt")) {
                            val title = name.substringBeforeLast('.').ifBlank { name }
                            val rawText = openDocInputStream(child)?.use {
                                it.bufferedReader(Charsets.UTF_8).readText()
                            } ?: ""
                            val withoutFrontmatter = stripYamlFrontmatter(rawText)
                            val initialBody = stripLeadingTitleIfMatching(title, withoutFrontmatter)
                            val createdNote = repo.createNote(parentFolderId, title, initialBody)
                            val resolvedBody = resolveAndImportAttachments(
                                noteId = createdNote.id,
                                content = initialBody,
                                currentRelDir = currentRelDir,
                                index = treeIndex
                            )
                            if (resolvedBody != initialBody) {
                                repo.updateNote(createdNote.id, createdNote.title, resolvedBody)
                            }
                            importedCount++
                        }
                    }
                }
            }

            importRecursive(rootDoc, targetFolderId, emptyList())
            importedCount
        }
    }

    private class TreeIndex(
        val byLowerPath: Map<String, DocumentFile>,
        val byLowerName: Map<String, List<DocumentFile>>
    ) {
        fun resolve(rawTarget: String, currentRelDir: List<String>): DocumentFile? {
            val candidates = linkedSetOf(rawTarget)
            val decoded = runCatching { Uri.decode(rawTarget) }.getOrNull()
            if (!decoded.isNullOrBlank()) candidates.add(decoded)

            for (candidate in candidates) {
                val cleaned = candidate.replace('\\', '/').trim()
                if (cleaned.isEmpty()) continue

                // 1. Relative to note's current directory
                if (!cleaned.startsWith("/")) {
                    val resolvedParts = normalizeRelativeParts(currentRelDir, cleaned)
                    if (resolvedParts != null) {
                        val key = resolvedParts.joinToString("/").lowercase()
                        byLowerPath[key]?.let { return it }
                    }
                }

                // 2. Relative to imported tree root
                val rootParts = normalizeRelativeParts(emptyList(), cleaned.trimStart('/'))
                if (rootParts != null) {
                    val key = rootParts.joinToString("/").lowercase()
                    byLowerPath[key]?.let { return it }
                }

                // 3. Fallback by filename (Obsidian shortest-path embeds like ![[photo.png]])
                val fileName = cleaned.substringAfterLast('/')
                if (fileName.isNotEmpty()) {
                    byLowerName[fileName.lowercase()]?.firstOrNull()?.let { return it }
                }
            }
            return null
        }

        private fun normalizeRelativeParts(base: List<String>, relPath: String): List<String>? {
            val stack = base.toMutableList()
            for (segment in relPath.split('/')) {
                when (segment) {
                    "", "." -> continue
                    ".." -> {
                        if (stack.isEmpty()) return null
                        stack.removeAt(stack.lastIndex)
                    }
                    else -> stack.add(segment)
                }
            }
            return stack
        }
    }

    private fun buildTreeIndex(rootDoc: DocumentFile): TreeIndex {
        val byLowerPath = linkedMapOf<String, DocumentFile>()
        val byLowerName = linkedMapOf<String, MutableList<DocumentFile>>()

        fun walk(dir: DocumentFile, relParts: List<String>) {
            for (child in dir.listFiles()) {
                val name = child.name ?: continue
                if (child.isDirectory) {
                    if (name.startsWith(".")) continue
                    walk(child, relParts + name)
                } else if (child.isFile) {
                    val relPath = (relParts + name).joinToString("/").lowercase()
                    byLowerPath[relPath] = child
                    byLowerName.getOrPut(name.lowercase()) { mutableListOf() }.add(child)
                }
            }
        }

        walk(rootDoc, emptyList())
        return TreeIndex(byLowerPath, byLowerName)
    }

    private fun containsImportableNotes(dir: DocumentFile): Boolean {
        for (child in dir.listFiles()) {
            val name = child.name ?: continue
            if (child.isDirectory) {
                if (!name.startsWith(".") && containsImportableNotes(child)) return true
            } else if (child.isFile) {
                val lower = name.lowercase()
                if (lower.endsWith(".md") || lower.endsWith(".txt")) return true
            }
        }
        return false
    }

    private suspend fun resolveAndImportAttachments(
        noteId: String,
        content: String,
        currentRelDir: List<String>,
        index: TreeIndex
    ): String {
        val importedCache = mutableMapOf<String, Pair<AttachmentItem, Boolean>>()

        suspend fun importResolvedFile(doc: DocumentFile, fileName: String): Pair<AttachmentItem, Boolean>? {
            val cacheKey = doc.uri.toString()
            importedCache[cacheKey]?.let { return it }

            val ext = fileName.substringAfterLast('.', "").lowercase()
            val imageMime = IMAGE_MIME_BY_EXT[ext]
            val audioMime = AUDIO_MIME_BY_EXT[ext]
            if (imageMime == null && audioMime == null) return null

            val bytes = runCatching {
                openDocInputStream(doc)?.use { it.readBytes() }
            }.getOrNull() ?: return null

            val isAudio = audioMime != null
            val item = runCatching {
                if (isAudio) {
                    repo.addAudioAttachment(noteId, bytes, fileName, audioMime!!)
                } else {
                    repo.addImageAttachment(noteId, bytes, fileName, imageMime!!)
                }
            }.getOrNull() ?: return null

            val result = item to isAudio
            importedCache[cacheKey] = result
            return result
        }

        // Pass 1: Obsidian wiki-embeds ![[target]] or ![[target|alt]]
        val afterEmbedsSb = StringBuilder()
        var cursor = 0
        for (match in OBSIDIAN_EMBED_REGEX.findAll(content)) {
            if (match.range.first > cursor) {
                afterEmbedsSb.append(content, cursor, match.range.first)
            }
            cursor = match.range.last + 1
            val inner = match.groupValues[1]
            val hasPipe = inner.contains('|')
            val rawTargetWithAnchor = if (hasPipe) inner.substringBefore('|').trim() else inner.trim()
            val alias = if (hasPipe) inner.substringAfter('|').trim() else ""
            val rawPath = rawTargetWithAnchor.substringBefore('#').trim()

            val replacement = if (rawPath.isEmpty() || isExternalUri(rawPath)) {
                null
            } else {
                val resolvedDoc = index.resolve(rawPath, currentRelDir)
                val fileName = resolvedDoc?.name ?: rawPath.substringAfterLast('/')
                val imported = resolvedDoc?.let { importResolvedFile(it, fileName) }
                if (imported == null) {
                    null
                } else {
                    val (att, isAudio) = imported
                    val displayAlt = if (alias.isNotEmpty() && alias.toIntOrNull() == null) alias else fileName
                    if (isAudio) {
                        "!audio[$displayAlt]($KAPSULA_ATTACHMENT_PREFIX${att.id})"
                    } else {
                        "![$displayAlt]($KAPSULA_ATTACHMENT_PREFIX${att.id})"
                    }
                }
            }
            afterEmbedsSb.append(replacement ?: match.value)
        }
        if (cursor < content.length) {
            afterEmbedsSb.append(content, cursor, content.length)
        }
        val afterEmbeds = afterEmbedsSb.toString()

        // Pass 2: Standard Markdown image links ![alt](target) and audio links [alt](target)
        val resultSb = StringBuilder()
        var cursor2 = 0
        for (match in MARKDOWN_MEDIA_LINK_REGEX.findAll(afterEmbeds)) {
            if (match.range.first > cursor2) {
                resultSb.append(afterEmbeds, cursor2, match.range.first)
            }
            cursor2 = match.range.last + 1
            val prefix = match.groupValues[1]
            val alt = match.groupValues[2]
            val rawLink = match.groupValues[3]
            val cleanPath = extractLinkPath(rawLink)

            val replacement = if (cleanPath.isEmpty() || isExternalUri(cleanPath)) {
                null
            } else {
                val resolvedDoc = index.resolve(cleanPath, currentRelDir)
                val fileName = resolvedDoc?.name ?: cleanPath.substringAfterLast('/')
                val ext = fileName.substringAfterLast('.', "").lowercase()
                val isKnownAudio = AUDIO_MIME_BY_EXT.containsKey(ext)
                if (resolvedDoc == null || (prefix.isEmpty() && !isKnownAudio)) {
                    null
                } else {
                    val imported = importResolvedFile(resolvedDoc, fileName)
                    if (imported == null) {
                        null
                    } else {
                        val (att, isAudio) = imported
                        if (isAudio) {
                            "!audio[$alt]($KAPSULA_ATTACHMENT_PREFIX${att.id})"
                        } else {
                            "![$alt]($KAPSULA_ATTACHMENT_PREFIX${att.id})"
                        }
                    }
                }
            }
            resultSb.append(replacement ?: match.value)
        }
        if (cursor2 < afterEmbeds.length) {
            resultSb.append(afterEmbeds, cursor2, afterEmbeds.length)
        }
        return resultSb.toString()
    }

    private fun extractLinkPath(rawLink: String): String {
        val trimmed = rawLink.trim()
        if (trimmed.startsWith("<") && trimmed.contains(">")) {
            return trimmed.substring(1, trimmed.indexOf('>')).trim()
        }
        // Strip optional Markdown link title: path "title" or path 'title'
        val quoteIdx = trimmed.indexOfAny(charArrayOf('"', '\''))
        return if (quoteIdx > 0 && trimmed[quoteIdx - 1].isWhitespace()) {
            trimmed.substring(0, quoteIdx).trim()
        } else {
            trimmed
        }
    }

    private fun isExternalUri(target: String): Boolean {
        val lower = target.lowercase()
        return lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("kapsula-attachment://") ||
            lower.startsWith("data:") ||
            lower.startsWith("mailto:") ||
            lower.startsWith("file:") ||
            lower.startsWith("content:") ||
            lower.startsWith("#")
    }

    /**
     * Strips leading YAML frontmatter (`---\n...\n---`) from imported Obsidian notes
     * so frontmatter metadata does not render as raw divider/paragraph blocks and
     * leading `# Title` header matching continues to work.
     */
    private fun stripYamlFrontmatter(rawText: String): String {
        val normalized = rawText.removePrefix("\uFEFF")
        val lines = normalized.lines()
        if (lines.isEmpty() || lines[0].trim() != "---") {
            return normalized
        }
        var closingIdx = -1
        for (i in 1 until lines.size) {
            val trimmed = lines[i].trim()
            if (trimmed == "---" || trimmed == "...") {
                closingIdx = i
                break
            }
        }
        if (closingIdx == -1) {
            return normalized
        }
        val remaining = lines.drop(closingIdx + 1)
            .dropWhile { it.isBlank() }
        return remaining.joinToString("\n")
    }

    private fun stripLeadingTitleIfMatching(title: String, rawText: String): String {
        val header = "# $title\n\n"
        return if (rawText.startsWith(header)) rawText.removePrefix(header) else rawText
    }

    private fun formatPlainTextExport(title: String, content: String): String {
        val convertedBullets = content.lines().joinToString("\n") { line ->
            val trimmed = line.trimStart()
            val indent = line.substring(0, line.length - trimmed.length)
            when {
                trimmed.startsWith("• ") -> "$indent* ${trimmed.removePrefix("• ")}"
                trimmed.startsWith("☐ ") -> "$indent- [ ] ${trimmed.removePrefix("☐ ")}"
                trimmed.startsWith("☑ ") -> "$indent- [x] ${trimmed.removePrefix("☑ ")}"
                else -> line
            }
        }
        return if (convertedBullets.startsWith("# ")) {
            convertedBullets
        } else {
            "# $title\n\n$convertedBullets"
        }
    }

    private fun sanitizeFileName(name: String): String {
        return name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "untitled" }
    }

    private fun ensureExtension(fileName: String, mimeType: String?, defaultExt: String): String {
        val dotIdx = fileName.lastIndexOf('.')
        if (dotIdx > 0 && dotIdx < fileName.length - 1) {
            return fileName
        }
        val ext = EXT_BY_MIME[mimeType?.lowercase()] ?: defaultExt
        val stem = fileName.trimEnd('.')
        return "$stem.$ext"
    }

    private fun allocateUniqueFileName(fileName: String, usedLower: MutableSet<String>): String {
        if (usedLower.add(fileName.lowercase())) {
            return fileName
        }
        val dotIdx = fileName.lastIndexOf('.')
        val stem = if (dotIdx > 0) fileName.substring(0, dotIdx) else fileName
        val ext = if (dotIdx > 0) fileName.substring(dotIdx) else ""
        var suffix = 2
        while (true) {
            val candidate = "$stem ($suffix)$ext"
            if (usedLower.add(candidate.lowercase())) {
                return candidate
            }
            suffix++
        }
    }

    private fun createDocFile(parent: DocumentFile, mimeType: String, fileName: String): DocumentFile? {
        if (parent.uri.scheme == "file") {
            val dirPath = parent.uri.path ?: return null
            val target = File(dirPath, fileName)
            target.parentFile?.mkdirs()
            if (!target.exists()) {
                target.createNewFile()
            }
            return DocumentFile.fromFile(target)
        }
        return parent.createFile(mimeType, fileName)
    }

    private fun openDocOutputStream(doc: DocumentFile): OutputStream? {
        if (doc.uri.scheme == "file") {
            val path = doc.uri.path ?: return null
            return FileOutputStream(File(path))
        }
        return context.contentResolver.openOutputStream(doc.uri)
    }

    private fun openDocInputStream(doc: DocumentFile): InputStream? {
        if (doc.uri.scheme == "file") {
            val path = doc.uri.path ?: return null
            return FileInputStream(File(path))
        }
        return context.contentResolver.openInputStream(doc.uri)
    }

    companion object {
        private const val ATTACHMENTS_DIR = "attachments"
        private const val KAPSULA_ATTACHMENT_PREFIX = "kapsula-attachment://"

        private val KAPSULA_ATTACHMENT_LINK_REGEX =
            Regex("(!audio|!)\\[([^\\]]*)\\]\\(kapsula-attachment://([A-Za-z0-9_-]+)\\)")

        private val OBSIDIAN_EMBED_REGEX =
            Regex("!\\[\\[([^\\]\\n]+)\\]\\]")

        private val MARKDOWN_MEDIA_LINK_REGEX =
            Regex("(!?)\\[([^\\]]*)\\]\\(([^)\\n]+)\\)")

        private val IMAGE_MIME_BY_EXT = mapOf(
            "jpg" to "image/jpeg",
            "jpeg" to "image/jpeg",
            "png" to "image/png",
            "webp" to "image/webp",
            "gif" to "image/gif",
            "bmp" to "image/bmp",
            "heic" to "image/heic",
            "heif" to "image/heif"
        )

        private val AUDIO_MIME_BY_EXT = mapOf(
            "m4a" to "audio/mp4",
            "mp4" to "audio/mp4",
            "mp3" to "audio/mpeg",
            "ogg" to "audio/ogg",
            "oga" to "audio/ogg",
            "wav" to "audio/wav",
            "aac" to "audio/aac",
            "opus" to "audio/opus",
            "flac" to "audio/flac",
            "webm" to "audio/webm"
        )

        private val EXT_BY_MIME = mapOf(
            "image/jpeg" to "jpg",
            "image/png" to "png",
            "image/webp" to "webp",
            "image/gif" to "gif",
            "image/bmp" to "bmp",
            "image/heic" to "heic",
            "image/heif" to "heif",
            "audio/mp4" to "m4a",
            "audio/mpeg" to "mp3",
            "audio/ogg" to "ogg",
            "audio/wav" to "wav",
            "audio/aac" to "aac",
            "audio/opus" to "opus",
            "audio/flac" to "flac",
            "audio/webm" to "webm"
        )
    }
}
