package app.kapsula.export

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import app.kapsula.data.repo.FolderItem
import app.kapsula.data.repo.NoteItem
import app.kapsula.data.repo.VaultRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ImportExportManager(
    private val context: Context,
    private val repo: VaultRepository
) {
    suspend fun exportNoteToUri(note: NoteItem, targetUri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val content = formatPlainTextExport(note.title, note.content)
            context.contentResolver.openOutputStream(targetUri)?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
            } ?: error("Не удалось открыть файл для записи")
        }
    }

    suspend fun exportFolderToTree(folderId: String?, treeUri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
                ?: error("Не удалось открыть выбранную директорию")
            val folders = repo.getAllFoldersDecrypted()
            val notes = repo.getAllNotesDecrypted()

            val folderMap = folders.groupBy { it.parentId }
            val notesMap = notes.groupBy { it.folderId }

            var exportedCount = 0

            fun exportRecursive(currentFolderId: String?, currentDoc: DocumentFile) {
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
                    val fileDoc = currentDoc.createFile("text/markdown", candidate)
                    if (fileDoc != null) {
                        val content = formatPlainTextExport(note.title, note.content)
                        context.contentResolver.openOutputStream(fileDoc.uri)?.use { out ->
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
                        exportRecursive(sub.id, subDoc)
                    }
                }
            }

            if (folderId == null) {
                exportRecursive(null, rootDoc)
            } else {
                val targetFolder = folders.firstOrNull { it.id == folderId }
                    ?: error("Папка не найдена")
                val safeDir = sanitizeFileName(targetFolder.name)
                val targetDoc = rootDoc.findFile(safeDir)?.takeIf { it.isDirectory }
                    ?: rootDoc.createDirectory(safeDir)
                    ?: error("Не удалось создать папку для экспорта")
                exportRecursive(targetFolder.id, targetDoc)
            }
            exportedCount
        }
    }

    suspend fun importFileToFolder(fileUri: Uri, targetFolderId: String?): Result<NoteItem> = withContext(Dispatchers.IO) {
        runCatching {
            val doc = DocumentFile.fromSingleUri(context, fileUri)
            val rawName = doc?.name ?: "Импортированная заметка.md"
            val title = rawName.substringBeforeLast('.').ifBlank { rawName }
            val rawText = context.contentResolver.openInputStream(fileUri)?.use { input ->
                input.bufferedReader(Charsets.UTF_8).readText()
            } ?: error("Не удалось прочитать файл")
            val text = stripLeadingTitleIfMatching(title, rawText)
            repo.createNote(targetFolderId, title, text)
        }
    }

    suspend fun importTreeToFolder(treeUri: Uri, targetFolderId: String?): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
                ?: error("Не удалось открыть выбранную директорию")
            var importedCount = 0

            suspend fun importRecursive(doc: DocumentFile, parentFolderId: String?) {
                for (child in doc.listFiles()) {
                    if (child.isDirectory) {
                        val dirName = child.name ?: "Папка"
                        val created = repo.createFolder(parentFolderId, dirName)
                        importRecursive(child, created.id)
                    } else if (child.isFile) {
                        val name = child.name ?: continue
                        val lower = name.lowercase()
                        if (lower.endsWith(".md") || lower.endsWith(".txt") || !name.contains('.')) {
                            val title = name.substringBeforeLast('.').ifBlank { name }
                            val rawText = context.contentResolver.openInputStream(child.uri)?.use {
                                it.bufferedReader(Charsets.UTF_8).readText()
                            } ?: ""
                            val text = stripLeadingTitleIfMatching(title, rawText)
                            repo.createNote(parentFolderId, title, text)
                            importedCount++
                        }
                    }
                }
            }

            importRecursive(rootDoc, targetFolderId)
            importedCount
        }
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
}
