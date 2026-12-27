package app.kapsula.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.kapsula.KapsulaApp
import app.kapsula.R
import app.kapsula.data.AppPreferences
import app.kapsula.data.DebouncedAutosaver
import app.kapsula.data.repo.AttachmentItem
import app.kapsula.data.repo.BackupItem
import app.kapsula.data.repo.NoteItem
import app.kapsula.data.repo.VaultRepository
import app.kapsula.export.ImportExportManager
import app.kapsula.export.SafeFileSaver
import app.kapsula.export.StreamingSafWriter
import app.kapsula.security.SecureSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal class TakePictureWithPermissionsContract : ActivityResultContracts.TakePicture() {
    override fun createIntent(context: Context, input: Uri): Intent {
        return super.createIntent(context, input).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            clipData = ClipData.newRawUri("photo", input)
        }
    }
}

private enum class EditorMode { PREVIEW, EDIT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    repo: VaultRepository,
    importExport: ImportExportManager,
    noteId: String,
    onBack: () -> Unit,
    onOpenNote: (String) -> Unit = {},
    onTagClick: (String) -> Unit = {},
    startInEdit: Boolean = false,
    initialScrollIndex: Int = 0,
    onScrollIndexChanged: (Int) -> Unit = {}
) {
    SecureWindowEffect()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    remember(context) {
        AppPreferences.refreshAllowChecklistToggleInPreview(context)
    }
    val allowChecklistToggleInPreview by AppPreferences.allowChecklistToggleInPreviewFlow.collectAsState()

    var note by remember { mutableStateOf<NoteItem?>(null) }
    var title by remember { mutableStateOf("") }
    var blocks by remember { mutableStateOf<List<MdBlock>>(emptyList()) }
    var linkDefs by remember { mutableStateOf<List<MdLinkDef>>(emptyList()) }
    val linkDefMap = remember(linkDefs) { InlineMarkdown.linkDefMap(linkDefs) }
    var sourceText by remember { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf(if (startInEdit) EditorMode.EDIT else EditorMode.PREVIEW) }
    var showSource by rememberSaveable { mutableStateOf(false) }
    var documentEpoch by remember { mutableIntStateOf(0) }
    var readOnly by remember { mutableStateOf(false) }
    var lockedBlockKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var activeBlockIndex by remember { mutableIntStateOf(-1) }

    var showMenu by remember { mutableStateOf(false) }
    var showProperties by remember { mutableStateOf(false) }
    var showSaveAsTemplateDialog by remember { mutableStateOf(false) }
    var backups by remember { mutableStateOf<List<BackupItem>>(emptyList()) }
    var selectedBackup by remember { mutableStateOf<BackupItem?>(null) }

    var attachments by remember { mutableStateOf<List<AttachmentItem>>(emptyList()) }
    val decodedBitmaps = remember { mutableStateMapOf<String, ImageBitmap>() }
    var viewerAttachments by remember { mutableStateOf<List<AttachmentItem>?>(null) }
    var viewerInitialId by remember { mutableStateOf<String?>(null) }
    var pendingPhotoPath by rememberSaveable { mutableStateOf<String?>(null) }
    var showAudioRecorder by remember { mutableStateOf(false) }
    var recordingActive by remember { mutableStateOf(false) }
    var recordingPaused by remember { mutableStateOf(false) }
    val audioRecorder = remember { AudioRecorder(context) }
    val undoHistory = remember(noteId) { EditorUndoHistory() }
    var canUndo by remember(noteId) { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    var backlinks by remember { mutableStateOf<List<NoteItem>>(emptyList()) }
    var allNoteTitles by remember { mutableStateOf<List<String>>(emptyList()) }
    // Debounced, serialized autosave (400 ms). New input cancels only the timer.
    val titleHolder = remember { arrayOf("") }
    val saver = remember(noteId) {
        DebouncedAutosaver(
            debounceMs = 400L,
            scope = scope,
            writer = { markdown ->
                repo.updateNote(noteId, titleHolder[0], markdown)?.let { updated ->
                    note = updated
                }
            }
        )
    }

    fun persistNow(markdown: String? = null) {
        val m = markdown ?: MarkdownDocument.serialize(blocks, linkDefs)
        scope.launch {
            repo.updateNote(noteId, titleHolder[0], m)?.let { note = it }
        }
    }

    fun scheduleSave() {
        titleHolder[0] = title
        saver.schedule(MarkdownDocument.serialize(blocks, linkDefs))
    }

    fun onTitleChanged(value: String) {
        title = value
        titleHolder[0] = value
        undoHistory.record(EditorSnapshot(value, blocks, linkDefs), groupKey = "title")
        canUndo = undoHistory.canUndo
        saver.schedule(sourceText.ifEmpty { MarkdownDocument.serialize(blocks, linkDefs) })
    }

    suspend fun reloadAttachments() {
        val list = repo.getAttachmentsForNote(noteId)
        attachments = list
        list.forEach { att ->
            if (!decodedBitmaps.containsKey(att.id)) {
                loadDecodedBitmap(repo, att.id)?.let { decodedBitmaps[att.id] = it }
            }
        }
    }

    fun handleRemovedAttachments(previousBlocks: List<MdBlock>, nextBlocks: List<MdBlock>) {
        val previousIds = previousBlocks
            .filter { it.kind == BlockKind.IMAGE || it.kind == BlockKind.AUDIO }
            .map { it.imageId }
            .filter { it.isNotEmpty() }
            .toSet()
        val nextIds = nextBlocks
            .filter { it.kind == BlockKind.IMAGE || it.kind == BlockKind.AUDIO }
            .map { it.imageId }
            .filter { it.isNotEmpty() }
            .toSet()
        val removedIds = previousIds - nextIds
        if (removedIds.isEmpty()) return
        scope.launch {
            var anyDeleted = false
            removedIds.forEach { attId ->
                val keptForBackups = repo.onAttachmentRemovedFromNote(noteId, attId)
                if (!keptForBackups) {
                    decodedBitmaps.remove(attId)
                    anyDeleted = true
                }
            }
            if (anyDeleted) {
                reloadAttachments()
            }
        }
    }

    fun onDocumentChanged(
        updated: List<MdBlock>,
        updatedLinkDefs: List<MdLinkDef> = linkDefs,
        groupKey: String? = null
    ) {
        val previousBlocks = blocks
        val normalized = MarkdownDocument.ensureTextBlocks(updated)
        blocks = normalized
        linkDefs = updatedLinkDefs
        sourceText = MarkdownDocument.serialize(normalized, updatedLinkDefs)
        titleHolder[0] = title
        undoHistory.record(EditorSnapshot(title, normalized, updatedLinkDefs), groupKey = groupKey)
        canUndo = undoHistory.canUndo
        saver.schedule(sourceText)
        handleRemovedAttachments(previousBlocks, normalized)
    }

    fun onBlocksChanged(updated: List<MdBlock>, groupKey: String? = null) {
        onDocumentChanged(updated, linkDefs, groupKey)
    }

    fun onSourceChanged(value: String) {
        sourceText = value
        val parsedDoc = MarkdownDocument.parseWithRefs(value)
        val normalized = MarkdownDocument.ensureTextBlocks(parsedDoc.blocks)
        blocks = normalized
        linkDefs = parsedDoc.linkDefs
        titleHolder[0] = title
        undoHistory.record(EditorSnapshot(title, normalized, parsedDoc.linkDefs), groupKey = "source")
        canUndo = undoHistory.canUndo
        saver.schedule(value)
    }

    fun performUndo() {
        val restored = undoHistory.undo() ?: return
        val normalized = MarkdownDocument.ensureTextBlocks(restored.blocks)
        title = restored.title
        titleHolder[0] = restored.title
        blocks = normalized
        linkDefs = restored.linkDefs
        sourceText = MarkdownDocument.serialize(normalized, restored.linkDefs)
        canUndo = undoHistory.canUndo
        saver.schedule(sourceText)
    }

    LaunchedEffect(noteId) {
        val loaded = repo.getNote(noteId)
        note = loaded
        if (loaded != null) {
            title = loaded.title
            titleHolder[0] = loaded.title
            readOnly = loaded.readOnly
            val parsedDoc = MarkdownDocument.parseWithRefs(loaded.content)
            var parsed = parsedDoc.blocks
            // Empty notes stay empty on disk: an empty paragraph serializes to "".
            // The in-editor placeholder block only gives the user a cursor to type into.
            if (parsed.isEmpty() && (startInEdit || loaded.content.isEmpty())) {
                parsed = listOf(MdBlock(kind = BlockKind.PARAGRAPH, text = ""))
            }
            val normalized = MarkdownDocument.ensureTextBlocks(parsed)
            blocks = normalized
            linkDefs = parsedDoc.linkDefs
            sourceText = loaded.content
            lockedBlockKeys = repo.getBlockLockKeys(noteId)
            undoHistory.reset(EditorSnapshot(loaded.title, normalized, parsedDoc.linkDefs))
            canUndo = undoHistory.canUndo
            documentEpoch += 1
        }
        reloadAttachments()
        allNoteTitles = runCatching {
            repo.getAllNotesDecrypted()
                .filter { it.id != noteId }
                .sortedByDescending { it.updatedAt }
                .map { it.title }
                .distinct()
        }.getOrDefault(emptyList())
    }

    LaunchedEffect(noteId, title, mode) {
        val effectiveTitle = title.trim()
        backlinks = if (effectiveTitle.isNotEmpty()) {
            runCatching { repo.findBacklinks(effectiveTitle, excludeNoteId = noteId) }
                .getOrDefault(emptyList())
        } else {
            emptyList()
        }
    }

    LaunchedEffect(noteId, mode) {
        if (mode == EditorMode.EDIT) {
            runCatching { repo.createBackupSnapshotIfNeeded(noteId) }
        }
    }

    // Force flush and request a non-disruptive sync on leaving the screen or backgrounding.
    // Use the application-level scope because rememberCoroutineScope() is cancelled in onDispose.
    val syncScope = remember(context) {
        (context.applicationContext as? KapsulaApp)?.appScope
            ?: CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
    DisposableEffect(noteId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                syncScope.launch {
                    saver.flush()
                    repo.requestSyncIfConfigured()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            audioRecorder.cancel()
            undoHistory.reset()
            canUndo = false
            syncScope.launch {
                saver.flush()
                repo.requestSyncIfConfigured()
            }
        }
    }

    // Migrate legacy attachment tags into block model on first edit.
    val currentMarkdown = MarkdownDocument.serialize(blocks, linkDefs)

    /**
     * Inserts a block before the block the cursor is currently in (or at the end
     * when no block is focused).
     */
    fun insertBlockAtCursor(block: MdBlock, cursorIndex: Int = activeBlockIndex) {
        val updated = blocks.toMutableList()
        val position = if (cursorIndex in updated.indices) cursorIndex else updated.size
        updated.add(position.coerceIn(0, updated.size), block)
        onBlocksChanged(updated)
    }

    fun insertBlock(block: MdBlock, afterIndex: Int = blocks.lastIndex) {
        val updated = blocks.toMutableList()
        val at = (afterIndex + 1).coerceIn(0, updated.size)
        updated.add(at, block)
        if (block.kind != BlockKind.PARAGRAPH) {
            val next = updated.getOrNull(at + 1)
            if (next == null || next.kind != BlockKind.PARAGRAPH) {
                updated.add(at + 1, MdBlock(BlockKind.PARAGRAPH))
            }
        }
        onBlocksChanged(updated)
    }

    /**
     * Inserts a non-text block at [index] and guarantees an editable text block
     * follows it, so text can always be entered between any blocks.
     */
    fun insertStructuredBlock(block: MdBlock, index: Int) {
        val updated = blocks.toMutableList()
        val clamped = index.coerceIn(0, updated.size)
        updated.add(clamped, block)
        val next = updated.getOrNull(clamped + 1)
        if (next == null || next.kind != BlockKind.PARAGRAPH) {
            updated.add(clamped + 1, MdBlock(BlockKind.PARAGRAPH))
        }
        onBlocksChanged(updated)
    }

    fun isBlockLockedAt(index: Int): Boolean {
        if (readOnly) return true
        val block = blocks.getOrNull(index) ?: return false
        return isBlockLocked(block, readOnly = false, lockedBlockKeys = lockedBlockKeys)
    }

    fun updateBlock(index: Int, groupKey: String? = null, transform: (MdBlock) -> MdBlock) {
        if (index !in blocks.indices || isBlockLockedAt(index)) return
        val updated = blocks.toMutableList()
        updated[index] = transform(updated[index])
        onBlocksChanged(updated, groupKey = groupKey)
    }

    fun deleteBlock(index: Int) {
        if (!canDeleteBlock(blocks, index, readOnly, lockedBlockKeys)) return
        val updated = blocks.toMutableList()
        updated.removeAt(index)
        onBlocksChanged(updated)
    }

    fun toggleBlockLock(index: Int) {
        val block = blocks.getOrNull(index) ?: return
        val key = MarkdownDocument.blockKey(block)
        val locked = key in lockedBlockKeys
        scope.launch {
            repo.setBlockLock(noteId, key, !locked)
            lockedBlockKeys = if (locked) lockedBlockKeys - key else lockedBlockKeys + key
        }
    }

    fun toggleNoteReadOnly() {
        val next = !readOnly
        readOnly = next
        scope.launch { repo.setReadOnly(noteId, next) }
    }

    fun togglePreviewCheckbox(blockIndex: Int, itemIndex: Int, checked: Boolean) {
        if (readOnly || !AppPreferences.getAllowChecklistToggleInPreview(context)) return
        val block = blocks.getOrNull(blockIndex) ?: return
        if (block.kind != BlockKind.CHECKLIST) return
        if (isBlockLocked(block, readOnly = false, lockedBlockKeys = lockedBlockKeys)) return
        val currentItems = block.listItems()
        if (itemIndex !in currentItems.indices) return

        // Map (blockIndex, itemIndex) to the 0-based checklist item index across all
        // CHECKLIST blocks so we can patch the exact line in sourceText while preserving
        // indentation, bullet marker (-/*/+), and item text.
        var globalChecklistIndex = 0
        for (bIdx in 0 until blockIndex) {
            val prev = blocks[bIdx]
            if (prev.kind == BlockKind.CHECKLIST) {
                globalChecklistIndex += prev.listItems().size
            }
        }
        globalChecklistIndex += itemIndex

        val updatedItems = currentItems.toMutableList()
        updatedItems[itemIndex] = updatedItems[itemIndex].copy(checked = checked)
        val updatedBlocks = blocks.toMutableList()
        updatedBlocks[blockIndex] = block.withListItems(updatedItems)

        val updatedMarkdown = MarkdownDocument.toggleChecklistItem(
            markdown = sourceText.ifEmpty { MarkdownDocument.serialize(blocks, linkDefs) },
            checklistItemIndex = globalChecklistIndex,
            checked = checked
        ) ?: MarkdownDocument.serialize(updatedBlocks, linkDefs)

        blocks = updatedBlocks
        sourceText = updatedMarkdown
        titleHolder[0] = title
        undoHistory.record(EditorSnapshot(title, updatedBlocks, linkDefs))
        canUndo = undoHistory.canUndo
        saver.schedule(updatedMarkdown)
    }

    fun applyInsertedBlocks(newBlocks: List<MdBlock>, selection: TextRange = TextRange.Zero) {
        onBlocksChanged(newBlocks)
    }

    // --- Inline formatting for the currently focused block is handled per-field.

    fun insertAttachmentTag(att: AttachmentItem, kind: BlockKind = BlockKind.IMAGE) {
        insertStructuredBlock(
            MdBlock(kind = kind, imageAlt = att.fileName, imageId = att.id),
            blocks.size
        )
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showAudioRecorder = true
        } else {
            Toast.makeText(context, context.getString(R.string.audio_record_permission), Toast.LENGTH_LONG).show()
        }
    }

    fun startRecordingFlow() {
        SecureSession.beginHandoff()
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) {
            SecureSession.endHandoff()
            showAudioRecorder = true
        } else {
            audioPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }

    fun stopRecordingAndAttach() {
        val file = audioRecorder.stop()
        recordingActive = false
        recordingPaused = false
        showAudioRecorder = false
        if (file == null) return
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching { file.readBytes() }.also { file.delete() }.getOrNull()
            }
            if (bytes != null && bytes.isNotEmpty()) {
                runCatching {
                    repo.addAudioAttachment(noteId, bytes, "audio_${System.currentTimeMillis()}.m4a", "audio/mp4")
                }.onSuccess { att ->
                    insertAttachmentTag(att, BlockKind.AUDIO)
                    reloadAttachments()
                    withContext(Dispatchers.Main.immediate) {
                        Toast.makeText(context, context.getString(R.string.audio_attached), Toast.LENGTH_SHORT).show()
                    }
                }.onFailure { err ->
                    withContext(Dispatchers.Main.immediate) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.audio_attach_failed, err.message ?: ""),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
    }

    fun cancelRecording() {
        audioRecorder.cancel()
        recordingActive = false
        recordingPaused = false
        showAudioRecorder = false
    }

    fun attachImageBytes(rawBytes: ByteArray, fileName: String, mimeType: String) {
        scope.launch {
            runCatching {
                repo.addImageAttachment(noteId, rawBytes, fileName, mimeType)
            }.onSuccess { att ->
                insertAttachmentTag(att)
                reloadAttachments()
                withContext(Dispatchers.Main.immediate) {
                    Toast.makeText(context, context.getString(R.string.image_attached), Toast.LENGTH_SHORT).show()
                }
            }.onFailure { err ->
                withContext(Dispatchers.Main.immediate) {
                    Toast.makeText(
                        context,
                        context.getString(R.string.image_attach_failed, err.message ?: ""),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    fun handlePickedImageUri(uri: Uri?) {
        if (uri == null) return
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                    val displayName = resolveDisplayName(context.contentResolver, uri) ?: "image.jpg"
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error(context.getString(R.string.err_read_file))
                    Triple(bytes, displayName, mime)
                }
            }
            loaded.onSuccess { (bytes, name, mime) -> attachImageBytes(bytes, name, mime) }
                .onFailure { err ->
                    withContext(Dispatchers.Main.immediate) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.image_attach_failed, err.message ?: ""),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
        }
    }

    val pickImageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        SecureSession.endHandoff()
        handlePickedImageUri(uri)
    }

    val openImageDocLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        SecureSession.endHandoff()
        handlePickedImageUri(uri)
    }

    val takePhotoLauncher = rememberLauncherForActivityResult(
        TakePictureWithPermissionsContract()
    ) { success ->
        SecureSession.endHandoff()
        val photoFile = pendingPhotoPath?.let { File(it) }
        pendingPhotoPath = null
        if (!success || photoFile == null || !photoFile.exists()) {
            photoFile?.delete()
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    val data = photoFile.readBytes()
                    photoFile.delete()
                    data
                }
            }
            bytes.onSuccess { data ->
                if (data.isNotEmpty()) {
                    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                    attachImageBytes(data, "photo_$stamp.jpg", "image/jpeg")
                }
            }.onFailure { err ->
                withContext(Dispatchers.Main.immediate) {
                    Toast.makeText(
                        context,
                        context.getString(R.string.image_attach_failed, err.message ?: ""),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    fun saveAndNavigate(navigate: () -> Unit) {
        undoHistory.reset()
        canUndo = false
        scope.launch {
            val markdown = if (showSource) sourceText else MarkdownDocument.serialize(blocks, linkDefs)
            saver.flush()
            val loaded = note
            if (loaded == null || loaded.title != title || loaded.content != markdown) {
                repo.updateNote(noteId, title, markdown)
            }
            navigate()
        }
    }

    fun saveAndExit() {
        saveAndNavigate(onBack)
    }

    fun openWikiLink(targetTitle: String) {
        scope.launch {
            val target = repo.findNoteByTitle(targetTitle)
            if (target != null) {
                if (target.id != noteId) {
                    saveAndNavigate { onOpenNote(target.id) }
                }
            } else {
                snackbarHostState.showSnackbar(
                    context.getString(R.string.wiki_link_not_found, targetTitle)
                )
            }
        }
    }

    BackHandler {
        when {
            viewerAttachments != null -> {
                viewerAttachments = null
                viewerInitialId = null
            }
            showSource -> showSource = false
            else -> saveAndExit()
        }
    }

    val currentTitleText = title.ifBlank { stringResource(R.string.untitled) }
    val tableCol1 = stringResource(R.string.table_col_1)
    val tableCol2 = stringResource(R.string.table_col_2)
    val tableCell1 = stringResource(R.string.table_cell_1)
    val tableCell2 = stringResource(R.string.table_cell_2)
    val fmt = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()) }

    if (viewerAttachments != null && viewerInitialId != null) {
        AttachmentViewerScreen(
            attachments = viewerAttachments ?: emptyList(),
            initialAttachmentId = viewerInitialId ?: "",
            repo = repo,
            onClose = {
                viewerAttachments = null
                viewerInitialId = null
            }
        )
        return
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                ),
                title = {
                    Text(
                        text = if (showSource) {
                            stringResource(R.string.markdown_source_title)
                        } else if (mode == EditorMode.EDIT) {
                            stringResource(R.string.editor_title)
                        } else {
                            stringResource(R.string.note_screen_title)
                        },
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { saveAndExit() }) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back)
                        )
                    }
                },
                actions = {
                    if (mode == EditorMode.PREVIEW && !showSource) {
                        IconButton(
                            onClick = { mode = EditorMode.EDIT },
                            modifier = Modifier.semantics {
                                contentDescription = context.getString(R.string.edit_note)
                            }
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null)
                        }
                    } else if (mode == EditorMode.EDIT && !showSource) {
                        IconButton(onClick = { mode = EditorMode.PREVIEW }) {
                            Icon(Icons.Default.Check, contentDescription = stringResource(R.string.done_editing))
                        }
                    }
                    IconButton(onClick = {
                        scope.launch {
                            backups = repo.getBackups(noteId)
                            showProperties = true
                        }
                    }) {
                        Icon(
                            Icons.Default.History,
                            contentDescription = stringResource(R.string.properties_and_backups)
                        )
                    }
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.menu))
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        if (mode == EditorMode.EDIT) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (showSource) stringResource(R.string.hide_markdown_source)
                                        else stringResource(R.string.view_markdown_source)
                                    )
                                },
                                leadingIcon = { Icon(Icons.Default.Code, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    if (showSource) {
                                        showSource = false
                                        val parsedDoc = MarkdownDocument.parseWithRefs(sourceText)
                                        blocks = MarkdownDocument.ensureTextBlocks(parsedDoc.blocks)
                                        linkDefs = parsedDoc.linkDefs
                                    } else {
                                        onSourceChanged(MarkdownDocument.serialize(blocks, linkDefs))
                                        showSource = true
                                    }
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (readOnly) stringResource(R.string.allow_editing)
                                    else stringResource(R.string.make_read_only)
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    if (readOnly) Icons.Default.LockOpen else Icons.Default.Lock,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                showMenu = false
                                toggleNoteReadOnly()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.save_as_template)) },
                            leadingIcon = { Icon(Icons.Default.Description, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                showSaveAsTemplateDialog = true
                            }
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
        ) {
            when {
                showSource -> {
                    SourceView(
                        value = sourceText,
                        onValueChange = { onSourceChanged(it) },
                        enabled = !readOnly,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = KapsulaDimens.space3, vertical = KapsulaDimens.space2)
                    )
                }
                mode == EditorMode.PREVIEW -> {
                    PreviewContent(
                        title = currentTitleText,
                        updatedLabel = note?.let { fmt.format(Date(it.updatedAt)) },
                        readOnly = readOnly,
                        blocks = blocks,
                        linkDefs = linkDefMap,
                        bitmaps = decodedBitmaps,
                        attachments = attachments,
                        onImageClick = { id ->
                            viewerAttachments = visibleAttachmentsForBlocks(blocks, attachments)
                            viewerInitialId = id
                        },
                        onLinkClick = { url ->
                            val normalized = InlineMarkdown.normalizeUrl(url)
                            if (InlineMarkdown.isSafeExternalUrl(normalized)) {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(normalized))) }
                            }
                        },
                        onWikiLinkClick = { targetTitle -> openWikiLink(targetTitle) },
                        onTagClick = { tag -> saveAndNavigate { onTagClick(tag) } },
                        backlinks = backlinks,
                        onOpenBacklink = { targetId -> saveAndNavigate { onOpenNote(targetId) } },
                        onToggleCheckbox = if (readOnly || !allowChecklistToggleInPreview) {
                            null
                        } else {
                            { blockIndex, itemIndex, checked ->
                                togglePreviewCheckbox(blockIndex, itemIndex, checked)
                            }
                        },
                        repo = repo
                    )
                }
                else -> {
                    EditContent(
                        epoch = documentEpoch,
                        title = title,
                        onTitleChange = { onTitleChanged(it) },
                        blocks = blocks,
                        linkDefs = linkDefs,
                        linkDefMap = linkDefMap,
                        allNoteTitles = allNoteTitles,
                        backlinks = backlinks,
                        onLinkClick = { url ->
                            val normalized = InlineMarkdown.normalizeUrl(url)
                            if (InlineMarkdown.isSafeExternalUrl(normalized)) {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(normalized))) }
                            }
                        },
                        onWikiLinkClick = { targetTitle -> openWikiLink(targetTitle) },
                        onOpenBacklink = { targetId -> saveAndNavigate { onOpenNote(targetId) } },
                        readOnly = readOnly,
                        lockedBlockKeys = lockedBlockKeys,
                        bitmaps = decodedBitmaps,
                        canUndo = canUndo,
                        onUndo = { performUndo() },
                        onUpdateBlock = { index, groupKey, transform -> updateBlock(index, groupKey, transform) },
                        onDeleteBlock = { index -> deleteBlock(index) },
                        onToggleBlockLock = { index -> toggleBlockLock(index) },
                        onOpenBlockMenu = { index -> activeBlockIndex = index },
                        onBlocksChanged = { onBlocksChanged(it) },
                        onBlocksAndLinksChanged = { updatedBlocks, updatedDefs ->
                            onDocumentChanged(updatedBlocks, updatedDefs)
                        },
                        createDefaultTable = {
                            MdTable(
                                listOf(tableCol1, tableCol2),
                                listOf(listOf(tableCell1, tableCell2))
                            )
                        },
                        onPickImage = {
                            SecureSession.beginHandoff()
                            runCatching { pickImageLauncher.launch("image/*") }
                                .onFailure { firstErr ->
                                    SecureSession.endHandoff()
                                    if (firstErr is ActivityNotFoundException) {
                                        runCatching { openImageDocLauncher.launch(arrayOf("image/*")) }
                                            .onFailure { err ->
                                                Toast.makeText(
                                                    context,
                                                    context.getString(R.string.image_attach_failed, err.message ?: ""),
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                    } else {
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.image_attach_failed, firstErr.message ?: ""),
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                        },
                        onTakePhoto = {
                            runCatching {
                                val cameraDir = File(context.cacheDir, "camera").apply { mkdirs() }
                                val photoFile = File(cameraDir, "capture_${System.currentTimeMillis()}.jpg")
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    photoFile
                                )
                                pendingPhotoPath = photoFile.absolutePath
                                SecureSession.beginHandoff()
                                takePhotoLauncher.launch(uri)
                            }.onFailure { err ->
                                SecureSession.endHandoff()
                                pendingPhotoPath?.let { File(it).delete() }
                                pendingPhotoPath = null
                                val msg = if (err is ActivityNotFoundException) {
                                    context.getString(R.string.camera_unavailable)
                                } else {
                                    context.getString(R.string.camera_open_failed, err.message ?: err.javaClass.simpleName)
                                }
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            }
                        },
                        onRecordAudio = { startRecordingFlow() },
                        onOpenImage = { id ->
                            viewerAttachments = visibleAttachmentsForBlocks(blocks, attachments)
                            viewerInitialId = id
                        },
                        onOpenAudio = { id ->
                            viewerAttachments = visibleAttachmentsForBlocks(blocks, attachments)
                            viewerInitialId = id
                        },
                        onDeleteAttachment = { att ->
                            val hadInBlocks = blocks.any {
                                (it.kind == BlockKind.IMAGE || it.kind == BlockKind.AUDIO) && it.imageId == att.id
                            }
                            val cleaned = blocks.filterNot {
                                (it.kind == BlockKind.IMAGE || it.kind == BlockKind.AUDIO) && it.imageId == att.id
                            }
                            onBlocksChanged(cleaned)
                            if (!hadInBlocks) {
                                scope.launch {
                                    val keptForBackups = repo.onAttachmentRemovedFromNote(noteId, att.id)
                                    if (!keptForBackups) {
                                        decodedBitmaps.remove(att.id)
                                        reloadAttachments()
                                    }
                                }
                            }
                        },
                        onFocusedBlockChange = { index -> activeBlockIndex = index },
                        repo = repo,
                        attachments = attachments,
                        initialScrollIndex = initialScrollIndex,
                        onScrollIndexChanged = onScrollIndexChanged
                    )
                }
            }
        }
    }

    if (showAudioRecorder) {
        AudioRecorderDialog(
            recording = recordingActive,
            paused = recordingPaused,
            onStart = {
                runCatching {
                    audioRecorder.start()
                    recordingActive = true
                    recordingPaused = false
                }.onFailure { err ->
                    recordingActive = false
                    recordingPaused = false
                    showAudioRecorder = false
                    Toast.makeText(
                        context,
                        context.getString(R.string.audio_attach_failed, err.message ?: ""),
                        Toast.LENGTH_LONG
                    ).show()
                }
            },
            onPause = {
                runCatching {
                    audioRecorder.pause()
                    recordingPaused = true
                }
            },
            onResume = {
                runCatching {
                    audioRecorder.resume()
                    recordingPaused = false
                }
            },
            onStop = { stopRecordingAndAttach() },
            onCancel = { cancelRecording() },
            amplitudeProvider = { audioRecorder.amplitude() }
        )
    }

    if (showSaveAsTemplateDialog) {
        SaveAsTemplateDialog(
            initialName = title.trim(),
            initialTitlePattern = title.trim(),
            onDismiss = { showSaveAsTemplateDialog = false },
            onConfirm = { templateName, titlePattern ->
                showSaveAsTemplateDialog = false
                val contentSnapshot = if (showSource) sourceText else MarkdownDocument.serialize(blocks, linkDefs)
                scope.launch {
                    runCatching {
                        repo.saveTemplate(
                            name = templateName,
                            titlePattern = titlePattern,
                            content = contentSnapshot
                        )
                    }.onSuccess { saved ->
                        Toast.makeText(
                            context,
                            context.getString(R.string.template_saved, saved.name),
                            Toast.LENGTH_SHORT
                        ).show()
                    }.onFailure {
                        Toast.makeText(
                            context,
                            context.getString(R.string.error_prefix, it.message ?: ""),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }

    if (showProperties) {
        val fmtDialog = remember { SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()) }
        val currentNote = note
        val emptyPlaceholder = stringResource(R.string.empty_placeholder)
        AlertDialog(
            onDismissRequest = { showProperties = false },
            title = { Text(stringResource(R.string.properties_dialog_title)) },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (currentNote != null) {
                        Text(
                            stringResource(R.string.created_at, fmtDialog.format(Date(currentNote.createdAt))),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            stringResource(R.string.updated_at, fmtDialog.format(Date(currentNote.updatedAt))),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            stringResource(R.string.version_label, currentNote.version),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        stringResource(R.string.backup_history_title, backups.size),
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(6.dp))
                    if (backups.isEmpty()) {
                        Text(
                            stringResource(R.string.no_backups_yet),
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        LazyColumn(modifier = Modifier.height(200.dp)) {
                            items(backups, key = { it.id }) { b ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .clickable { selectedBackup = b }
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(fmtDialog.format(Date(b.createdAt)), fontWeight = FontWeight.Medium)
                                        Text(
                                            b.content.lineSequence().firstOrNull { it.isNotBlank() }
                                                ?: emptyPlaceholder,
                                            maxLines = 1,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showProperties = false }) { Text(stringResource(R.string.close)) }
            }
        )
    }

    selectedBackup?.let { backup ->
        val fmtDialog = remember { SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()) }
        AlertDialog(
            onDismissRequest = { selectedBackup = null },
            title = { Text(stringResource(R.string.backup_from_title, fmtDialog.format(Date(backup.createdAt)))) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(backup.title, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text(backup.content)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    selectedBackup = null
                    showProperties = false
                    scope.launch {
                        saver.flush()
                        repo.restoreBackup(noteId, backup.id)?.let { restored ->
                            note = restored
                            title = restored.title
                            titleHolder[0] = restored.title
                            val parsedDoc = MarkdownDocument.parseWithRefs(restored.content)
                            val restoredBlocks = MarkdownDocument.ensureTextBlocks(parsedDoc.blocks)
                            blocks = restoredBlocks
                            linkDefs = parsedDoc.linkDefs
                            sourceText = restored.content
                            readOnly = restored.readOnly
                            lockedBlockKeys = repo.getBlockLockKeys(noteId)
                            undoHistory.record(
                                EditorSnapshot(restored.title, restoredBlocks, parsedDoc.linkDefs),
                                groupKey = null
                            )
                            canUndo = undoHistory.canUndo
                            documentEpoch += 1
                            reloadAttachments()
                            withContext(Dispatchers.Main.immediate) {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.backup_applied),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                }) { Text(stringResource(R.string.apply)) }
            },
            dismissButton = {
                TextButton(onClick = { selectedBackup = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

internal fun visibleAttachmentsForBlocks(
    blocks: List<MdBlock>,
    attachments: List<AttachmentItem>
): List<AttachmentItem> {
    val referencedIds = blocks
        .filter { it.kind == BlockKind.IMAGE || it.kind == BlockKind.AUDIO }
        .map { it.imageId }
        .toSet()
    return attachments.filter { it.id in referencedIds }
}

@Composable
internal fun PreviewContent(
    title: String,
    updatedLabel: String?,
    readOnly: Boolean,
    blocks: List<MdBlock>,
    linkDefs: Map<String, String> = emptyMap(),
    bitmaps: Map<String, ImageBitmap>,
    attachments: List<AttachmentItem>,
    onImageClick: (String) -> Unit,
    onLinkClick: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit = {},
    onTagClick: (String) -> Unit = {},
    backlinks: List<NoteItem> = emptyList(),
    onOpenBacklink: (String) -> Unit = {},
    onToggleCheckbox: ((blockIndex: Int, itemIndex: Int, checked: Boolean) -> Unit)? = null,
    repo: VaultRepository
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = KapsulaDimens.space3, vertical = KapsulaDimens.space2)
    ) {
        Spacer(Modifier.height(KapsulaDimens.space2))
        Text(
            text = title.ifBlank { stringResource(R.string.untitled) },
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(KapsulaDimens.space2))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (updatedLabel != null) {
                Text(
                    text = updatedLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (readOnly) {
                Spacer(Modifier.width(KapsulaDimens.space2))
                MetaPill(text = stringResource(R.string.read_only_label), icon = Icons.Default.Lock)
            }
        }
        Spacer(Modifier.height(KapsulaDimens.space3))
        if (blocks.isEmpty() || blocks.all { it.kind == BlockKind.PARAGRAPH && it.text.isBlank() }) {
            Text(
                text = stringResource(R.string.empty_note_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            MarkdownBlocksView(
                blocks = blocks,
                linkDefs = linkDefs,
                bitmaps = bitmaps,
                attachments = attachments,
                onImageClick = onImageClick,
                onLinkClick = onLinkClick,
                onWikiLinkClick = onWikiLinkClick,
                onTagClick = onTagClick,
                onToggleCheckbox = if (readOnly) null else onToggleCheckbox,
                repo = repo
            )
        }
        if (backlinks.isNotEmpty()) {
            Spacer(Modifier.height(KapsulaDimens.space4))
            BacklinksSection(
                backlinks = backlinks,
                onOpenNote = onOpenBacklink
            )
        }
        Spacer(Modifier.height(96.dp))
    }
}

@Composable
private fun BacklinksSection(
    backlinks: List<NoteItem>,
    onOpenNote: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier = modifier.fillMaxWidth()) {
        HorizontalDivider(color = colors.outlineVariant)
        Spacer(Modifier.height(KapsulaDimens.space3))
        Text(
            text = stringResource(R.string.mentioned_in),
            style = MaterialTheme.typography.titleSmall,
            color = colors.onSurfaceVariant
        )
        Spacer(Modifier.height(KapsulaDimens.space2))
        Column(verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space1)) {
            backlinks.forEach { backlink ->
                Surface(
                    color = colors.surfaceContainerLow,
                    shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
                        .clickable { onOpenNote(backlink.id) }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(
                            horizontal = KapsulaDimens.space3,
                            vertical = KapsulaDimens.space2
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Link,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(KapsulaDimens.space2))
                        Text(
                            text = backlink.title.ifBlank { stringResource(R.string.untitled) },
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.primary,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun decodedBitmapImage(
    bitmap: ImageBitmap?,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = modifier
                .heightIn(max = 320.dp)
                .clip(RoundedCornerShape(KapsulaDimens.cornerMedium))
                .clickable(onClick = onClick)
        )
    }
}

@Composable
private fun headingStyleFor(kind: BlockKind): androidx.compose.ui.text.TextStyle = when (kind) {
    BlockKind.HEADING_1 -> MaterialTheme.typography.headlineSmall
    BlockKind.HEADING_2 -> MaterialTheme.typography.titleLarge
    BlockKind.HEADING_3 -> MaterialTheme.typography.titleMedium
    BlockKind.HEADING_4 -> MaterialTheme.typography.titleSmall.copy(
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 21.sp
    )
    BlockKind.HEADING_5 -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
    BlockKind.HEADING_6 -> MaterialTheme.typography.labelMedium.copy(
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold
    )
    else -> MaterialTheme.typography.bodyLarge
}

@Composable
private fun MarkdownBlocksView(
    blocks: List<MdBlock>,
    linkDefs: Map<String, String> = emptyMap(),
    bitmaps: Map<String, ImageBitmap>,
    attachments: List<AttachmentItem>,
    onImageClick: (String) -> Unit,
    onLinkClick: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit = {},
    onTagClick: (String) -> Unit = {},
    onToggleCheckbox: ((blockIndex: Int, itemIndex: Int, checked: Boolean) -> Unit)? = null,
    repo: VaultRepository
) {
    val linkColor = MaterialTheme.colorScheme.primary
    val codeBg = MaterialTheme.colorScheme.surfaceContainerHigh
    val colors = MaterialTheme.colorScheme
    val inlineCodeBg = colors.surfaceContainerHigh

    Column {
        var lastRenderedBlock: MdBlock? = null
        blocks.forEachIndexed { blockIndex, block ->
            val rendersNothing = (block.kind == BlockKind.IMAGE && bitmaps[block.imageId] == null) ||
                (block.kind == BlockKind.PARAGRAPH && block.text.isBlank())
            if (rendersNothing) return@forEachIndexed
            val spacing = computePreviewBlockSpacing(lastRenderedBlock, block)
            if (spacing > 0.dp) {
                Spacer(Modifier.height(spacing))
            }
            lastRenderedBlock = block
            when (block.kind) {
                BlockKind.HEADING_1,
                BlockKind.HEADING_2 -> Text(
                    text = InlineMarkdown.render(block.text, linkColor, inlineCodeBg, onLinkClick, linkDefs, onWikiLinkClick, onTagClick),
                    style = headingStyleFor(block.kind),
                    color = colors.onBackground,
                    modifier = Modifier.padding(top = KapsulaDimens.space2)
                )
                BlockKind.HEADING_3,
                BlockKind.HEADING_4,
                BlockKind.HEADING_5 -> Text(
                    text = InlineMarkdown.render(block.text, linkColor, inlineCodeBg, onLinkClick, linkDefs, onWikiLinkClick, onTagClick),
                    style = headingStyleFor(block.kind),
                    color = colors.onBackground
                )
                BlockKind.HEADING_6 -> Text(
                    text = InlineMarkdown.render(block.text, linkColor, inlineCodeBg, onLinkClick, linkDefs, onWikiLinkClick, onTagClick),
                    style = headingStyleFor(block.kind),
                    color = colors.onSurfaceVariant
                )
                BlockKind.PARAGRAPH -> Text(
                    text = InlineMarkdown.render(block.text, linkColor, inlineCodeBg, onLinkClick, linkDefs, onWikiLinkClick, onTagClick),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onBackground
                )
                BlockKind.BULLET -> Column(
                    modifier = Modifier.testTag(ListBlockTestTags.BULLET_BLOCK),
                    verticalArrangement = Arrangement.spacedBy(ListBlockDefaults.ItemSpacing)
                ) {
                    block.listItems().forEach { item ->
                        val indentDp = (item.level.coerceIn(0, MarkdownDocument.MAX_LIST_LEVEL) * 20).dp
                        Row(modifier = Modifier.padding(start = indentDp)) {
                            Box(modifier = Modifier.width(20.dp).padding(top = 10.dp)) {
                                when {
                                    item.level <= 0 -> Box(
                                        modifier = Modifier
                                            .size(5.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(colors.onSurfaceVariant)
                                    )
                                    item.level == 1 -> Box(
                                        modifier = Modifier
                                            .size(5.dp)
                                            .border(1.2.dp, colors.onSurfaceVariant, RoundedCornerShape(50))
                                    )
                                    else -> Box(
                                        modifier = Modifier
                                            .size(4.5.dp)
                                            .clip(RoundedCornerShape(1.dp))
                                            .background(colors.onSurfaceVariant)
                                    )
                                }
                            }
                            Text(
                                text = InlineMarkdown.render(item.text, linkColor, inlineCodeBg, onLinkClick, linkDefs, onWikiLinkClick, onTagClick),
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onBackground,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                BlockKind.NUMBERED -> Column(
                    modifier = Modifier.testTag(ListBlockTestTags.NUMBERED_BLOCK),
                    verticalArrangement = Arrangement.spacedBy(ListBlockDefaults.ItemSpacing)
                ) {
                    val items = block.listItems()
                    val numbers = MarkdownDocument.computeListItemNumbers(items, block.number)
                    items.forEachIndexed { idx, item ->
                        val indentDp = (item.level.coerceIn(0, MarkdownDocument.MAX_LIST_LEVEL) * 20).dp
                        Row(modifier = Modifier.padding(start = indentDp)) {
                            Text(
                                text = "${numbers[idx]}${block.numberStyle.delimiter}",
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.width(26.dp)
                            )
                            Text(
                                text = InlineMarkdown.render(item.text, linkColor, inlineCodeBg, onLinkClick, linkDefs, onWikiLinkClick, onTagClick),
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onBackground,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                BlockKind.CHECKLIST -> Column(
                    modifier = Modifier.testTag(ListBlockTestTags.CHECKLIST_BLOCK),
                    verticalArrangement = Arrangement.spacedBy(ListBlockDefaults.ItemSpacing)
                ) {
                    val canToggle = onToggleCheckbox != null
                    block.listItems().forEachIndexed { itemIdx, item ->
                        val indentDp = (item.level.coerceIn(0, MarkdownDocument.MAX_LIST_LEVEL) * 20).dp
                        Row(
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier.padding(start = indentDp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 1.dp)
                                    .size(24.dp)
                                    .then(
                                        if (canToggle) {
                                            Modifier.toggleable(
                                                value = item.checked,
                                                enabled = true,
                                                role = Role.Checkbox,
                                                onValueChange = { nextChecked ->
                                                    onToggleCheckbox?.invoke(blockIndex, itemIdx, nextChecked)
                                                }
                                            )
                                        } else {
                                            Modifier.semantics {
                                                role = Role.Checkbox
                                                toggleableState = if (item.checked) ToggleableState.On else ToggleableState.Off
                                                disabled()
                                            }
                                        }
                                    )
                                    .semantics {
                                        contentDescription = if (item.checked) "Checked" else "Unchecked"
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .border(
                                            1.5.dp,
                                            if (item.checked) colors.primary else colors.outline,
                                            RoundedCornerShape(4.dp)
                                        )
                                        .background(
                                            if (item.checked) colors.primary else Color.Transparent,
                                            RoundedCornerShape(4.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (item.checked) {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = null,
                                            tint = colors.onPrimary,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = InlineMarkdown.render(item.text, linkColor, inlineCodeBg, onLinkClick, linkDefs, onWikiLinkClick, onTagClick),
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    textDecoration = if (item.checked) TextDecoration.LineThrough else null
                                ),
                                color = if (item.checked) colors.onSurfaceVariant else colors.onBackground,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                BlockKind.QUOTE -> QuoteBlockRow(
                    minBarHeight = QuoteBlockDefaults.PreviewMinBarHeight,
                    modifier = Modifier.padding(vertical = KapsulaDimens.space1)
                ) {
                    Text(
                        text = InlineMarkdown.render(block.text, linkColor, inlineCodeBg, onLinkClick, linkDefs, onWikiLinkClick, onTagClick),
                        style = MaterialTheme.typography.bodyLarge.copy(fontStyle = FontStyle.Italic),
                        color = colors.onSurfaceVariant
                    )
                }
                BlockKind.CODE -> Surface(
                    color = codeBg,
                    shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = block.code,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        color = colors.onSurface,
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(KapsulaDimens.space3)
                    )
                }
                BlockKind.TABLE -> BlockTablePreview(block.table, linkColor, inlineCodeBg, onLinkClick, linkDefs, onWikiLinkClick, onTagClick)
                BlockKind.IMAGE -> {
                    val bitmap = bitmaps[block.imageId]
                    decodedBitmapImage(
                        bitmap = bitmap,
                        contentDescription = block.imageAlt.ifEmpty { block.imageId },
                        onClick = { onImageClick(block.imageId) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                BlockKind.AUDIO -> {
                    val att = attachments.firstOrNull { it.id == block.imageId }
                    AudioBlockPlayer(
                        attachment = att,
                        attachmentId = block.imageId,
                        repo = repo,
                        locked = false,
                        displayName = block.imageAlt,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                BlockKind.DIVIDER -> HorizontalDivider(
                    color = colors.outlineVariant,
                    modifier = Modifier.padding(vertical = KapsulaDimens.space2)
                )
            }
        }
    }
}

@Composable
private fun BlockTablePreview(
    table: MdTable?,
    linkColor: Color,
    inlineCodeBg: Color,
    onLinkClick: (String) -> Unit,
    linkDefs: Map<String, String> = emptyMap(),
    onWikiLinkClick: (String) -> Unit = {},
    onTagClick: (String) -> Unit = {}
) {
    val t = table ?: return
    val cols = t.columns.coerceAtLeast(1)
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val textMeasurer = rememberTextMeasurer()
    val headerStyle = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
    val bodyStyle = MaterialTheme.typography.bodyMedium
    val headerRendered = List(cols) { col ->
        InlineMarkdown.render(t.header.getOrElse(col) { "" }, linkColor, inlineCodeBg, onLinkClick, linkDefs, onWikiLinkClick, onTagClick)
    }
    val rowsRendered = t.rows.map { row ->
        List(cols) { col ->
            InlineMarkdown.render(row.getOrElse(col) { "" }, linkColor, inlineCodeBg, onLinkClick, linkDefs, onWikiLinkClick, onTagClick)
        }
    }
    val minCharWidthPx = remember(textMeasurer, headerStyle) {
        textMeasurer.measure(
            text = "M",
            style = headerStyle,
            softWrap = false,
            maxLines = 1
        ).size.width.coerceAtLeast(1)
    }
    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.roundToPx() }
    val hPadPx = with(density) { TablePreviewDefaults.CellHorizontalPadding.roundToPx() }
    val borderPx = with(density) { TablePreviewDefaults.DividerThickness.roundToPx() }
    val edgeMarginPx = with(density) { TablePreviewDefaults.ScreenEdgeMargin.roundToPx() } + borderPx * 2

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val maxColWidthPx = computeMaxTableColumnWidthPx(
            containerMaxWidthPx = constraints.maxWidth,
            hasBoundedWidth = constraints.hasBoundedWidth,
            screenWidthPx = screenWidthPx,
            marginPx = edgeMarginPx
        )
        val colWidthsPx = remember(
            headerRendered,
            rowsRendered,
            headerStyle,
            bodyStyle,
            minCharWidthPx,
            maxColWidthPx,
            hPadPx
        ) {
            val headerWidths = headerRendered.map { text ->
                if (text.isEmpty()) 0
                else textMeasurer.measure(text = text, style = headerStyle, softWrap = false, maxLines = 1).size.width
            }
            val rowWidths = rowsRendered.map { row ->
                row.map { text ->
                    if (text.isEmpty()) 0
                    else textMeasurer.measure(text = text, style = bodyStyle, softWrap = false, maxLines = 1).size.width
                }
            }
            computeTableColumnWidthsPx(
                columnCount = cols,
                cellTextWidthsPx = listOf(headerWidths) + rowWidths,
                minCharWidthPx = minCharWidthPx,
                maxColumnWidthPx = maxColWidthPx,
                cellHorizontalPaddingTotalPx = hPadPx * 2
            )
        }
        val colWidthsDp = colWidthsPx.map { with(density) { it.toDp() } }
        val totalTableWidthDp = colWidthsDp.fold(0.dp) { acc, w -> acc + w } +
            TablePreviewDefaults.DividerThickness * (cols - 1).coerceAtLeast(0)

        Box(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
                .border(
                    TablePreviewDefaults.DividerThickness,
                    colors.outlineVariant,
                    RoundedCornerShape(KapsulaDimens.cornerSmall)
                )
                .testTag(TableTestTags.PREVIEW_TABLE)
        ) {
            Column(modifier = Modifier.width(totalTableWidthDp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .background(colors.surfaceContainerHigh)
                ) {
                    for (col in 0 until cols) {
                        Box(
                            modifier = Modifier
                                .width(colWidthsDp[col])
                                .fillMaxHeight()
                                .background(colors.surfaceContainerHigh)
                                .padding(
                                    horizontal = TablePreviewDefaults.CellHorizontalPadding,
                                    vertical = TablePreviewDefaults.CellVerticalPadding
                                )
                                .testTag(TableTestTags.previewCell(0, col))
                        ) {
                            Text(
                                text = headerRendered.getOrElse(col) { AnnotatedString("") },
                                style = headerStyle,
                                color = colors.onSurface,
                                softWrap = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (col < cols - 1) VerticalTableCellDivider()
                    }
                }
                rowsRendered.forEachIndexed { rowIdx, row ->
                    HorizontalDivider(color = colors.outline)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                    ) {
                        for (col in 0 until cols) {
                            Box(
                                modifier = Modifier
                                    .width(colWidthsDp[col])
                                    .fillMaxHeight()
                                    .padding(
                                        horizontal = TablePreviewDefaults.CellHorizontalPadding,
                                        vertical = TablePreviewDefaults.CellVerticalPadding
                                    )
                                    .testTag(TableTestTags.previewCell(rowIdx + 1, col))
                            ) {
                                Text(
                                    text = row.getOrElse(col) { AnnotatedString("") },
                                    style = bodyStyle,
                                    color = colors.onBackground,
                                    softWrap = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (col < cols - 1) VerticalTableCellDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VerticalTableCellDivider() {
    Box(
        modifier = Modifier
            .width(TablePreviewDefaults.DividerThickness)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.outline)
    )
}

@Composable
private fun SourceView(
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(KapsulaDimens.cornerMedium))
            .background(colors.surfaceContainerLow)
            .border(1.dp, colors.outlineVariant, RoundedCornerShape(KapsulaDimens.cornerMedium))
    ) {
        BasicTextField(
            value = value,
            onValueChange = { if (enabled) onValueChange(it) },
            enabled = enabled,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = FontFamily.Monospace,
                color = colors.onSurface,
                lineHeight = 21.sp
            ),
            cursorBrush = SolidColor(colors.primary),
            modifier = Modifier
                .fillMaxSize()
                .padding(KapsulaDimens.space3)
                .semantics { contentDescription = "Markdown source" }
        )
    }
}

@Composable
private fun EditContent(
    epoch: Int,
    title: String,
    onTitleChange: (String) -> Unit,
    blocks: List<MdBlock>,
    linkDefs: List<MdLinkDef>,
    linkDefMap: Map<String, String>,
    allNoteTitles: List<String> = emptyList(),
    backlinks: List<NoteItem> = emptyList(),
    onLinkClick: (String) -> Unit = {},
    onWikiLinkClick: (String) -> Unit = {},
    onOpenBacklink: (String) -> Unit = {},
    readOnly: Boolean,
    lockedBlockKeys: Set<String>,
    bitmaps: Map<String, ImageBitmap>,
    canUndo: Boolean,
    onUndo: () -> Unit,
    onUpdateBlock: (Int, String?, (MdBlock) -> MdBlock) -> Unit,
    onDeleteBlock: (Int) -> Unit,
    onToggleBlockLock: (Int) -> Unit,
    onOpenBlockMenu: (Int) -> Unit,
    onBlocksChanged: (List<MdBlock>) -> Unit,
    onBlocksAndLinksChanged: (List<MdBlock>, List<MdLinkDef>) -> Unit,
    createDefaultTable: () -> MdTable,
    onPickImage: () -> Unit,
    onTakePhoto: () -> Unit,
    onRecordAudio: () -> Unit,
    onOpenImage: (String) -> Unit,
    onOpenAudio: (String) -> Unit,
    onDeleteAttachment: (AttachmentItem) -> Unit,
    onFocusedBlockChange: (Int) -> Unit,
    repo: VaultRepository,
    attachments: List<AttachmentItem>,
    initialScrollIndex: Int = 0,
    onScrollIndexChanged: (Int) -> Unit = {}
) {
    val context = LocalContext.current
    var activeIndex by remember { mutableStateOf(-1) }
    var toolbarMenuIndex by remember { mutableStateOf<Int?>(null) }
    var focusedIndex by remember { mutableStateOf(-1) }
    var focusedListItemIndex by remember { mutableStateOf<Int?>(null) }
    var focusedCaretOffset by remember { mutableStateOf<Int?>(null) }
    var focusedTableCell by remember { mutableStateOf<TableCellFocus?>(null) }
    var showInsertLinkDialog by remember { mutableStateOf(false) }
    val codeSelections = remember { mutableStateMapOf<String, TextRange>() }
    val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current
    // Focus requesters keyed by list item id (or block uid for non-list blocks).
    val fieldFocusRequesters = remember { mutableStateMapOf<String, FocusRequester>() }
    var pendingFocusKey by remember { mutableStateOf<String?>(null) }
    var pendingFocusBlockIndex by remember { mutableStateOf<Int?>(null) }
    var pendingCaretTargetKey by remember { mutableStateOf<String?>(null) }
    var pendingCaretOffset by remember { mutableStateOf<Int?>(null) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState(
        initialFirstVisibleItemIndex = initialScrollIndex.coerceAtLeast(0)
    )
    LaunchedEffect(listState.firstVisibleItemIndex) {
        onScrollIndexChanged(listState.firstVisibleItemIndex)
    }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current

    // When the keyboard opens, bring the focused block into view above it.
    val imeBottom = with(androidx.compose.ui.platform.LocalDensity.current) {
        androidx.compose.foundation.layout.WindowInsets.ime.getBottom(this)
    }
    LaunchedEffect(imeBottom) {
        if (imeBottom > 0 && focusedIndex in blocks.indices) {
            listState.animateScrollToItem(focusedIndex)
        }
    }

    // After an Enter split or block insertion, scroll to the block and move
    // focus into the newly created item or paragraph.
    LaunchedEffect(blocks, pendingFocusKey) {
        val targetKey = pendingFocusKey ?: return@LaunchedEffect
        val blockTarget = pendingFocusBlockIndex
        if (blockTarget != null && blockTarget in blocks.indices) {
            listState.animateScrollToItem(blockTarget)
        }
        repeat(6) {
            val requester = fieldFocusRequesters[targetKey]
            if (requester != null) {
                val ok = runCatching { requester.requestFocus() }.isSuccess
                if (ok) {
                    pendingFocusKey = null
                    pendingFocusBlockIndex = null
                    return@LaunchedEffect
                }
            }
            kotlinx.coroutines.delay(24)
        }
        pendingFocusKey = null
        pendingFocusBlockIndex = null
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Title field: editable plain text with strong typographic hierarchy.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = KapsulaDimens.space3, vertical = KapsulaDimens.space2)
        ) {
            val colors = MaterialTheme.colorScheme
            BasicTextField(
                value = title,
                onValueChange = { if (!readOnly) onTitleChange(it) },
                enabled = !readOnly,
                keyboardOptions = NoteTitleDefaults.TitleKeyboardOptions,
                textStyle = MaterialTheme.typography.headlineMedium.copy(
                    color = if (readOnly) colors.onSurfaceVariant else colors.onBackground
                ),
                cursorBrush = SolidColor(colors.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { state ->
                        if (state.isFocused) {
                            focusedIndex = -1
                            focusedListItemIndex = null
                            focusedCaretOffset = null
                            focusedTableCell = null
                        }
                    }
                    .semantics { contentDescription = context.getString(R.string.note_title_label) },
                decorationBox = { inner ->
                    Box {
                        if (title.isEmpty()) {
                            Text(
                                text = stringResource(R.string.note_title_label),
                                style = MaterialTheme.typography.headlineMedium,
                                color = colors.onSurfaceVariant
                            )
                        }
                        inner()
                    }
                }
            )
        }
        HairlineDivider(color = MaterialTheme.colorScheme.outlineVariant)

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                horizontal = KapsulaDimens.space3,
                vertical = KapsulaDimens.space2
            ),
            verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
        ) {
            items(blocks.size, key = { index -> blocks.getOrNull(index)?.uid ?: "block_$epoch$index" }) { index ->
                val block = blocks.getOrNull(index) ?: return@items
                val extraTopPadding = computeExtraSeparateListTopPadding(blocks.getOrNull(index - 1), block)
                val locked = isBlockLocked(block, readOnly, lockedBlockKeys)
                BlockEditorItem(
                    block = block,
                    linkDefs = linkDefMap,
                    allNoteTitles = allNoteTitles,
                    onLinkClick = onLinkClick,
                    onWikiLinkClick = onWikiLinkClick,
                    pendingCaretTargetKey = pendingCaretTargetKey,
                    pendingCaretOffset = pendingCaretOffset,
                    onConsumePendingCaret = {
                        pendingCaretTargetKey = null
                        pendingCaretOffset = null
                    },
                    locked = locked,
                    bitmaps = bitmaps,
                    attachments = attachments,
                    repo = repo,
                    menuExpanded = activeIndex == index && toolbarMenuIndex == null,
                    onMenuClick = {
                        activeIndex = index
                        toolbarMenuIndex = null
                    },
                    onMenuDismiss = { activeIndex = -1 },
                    onToggleLock = { onToggleBlockLock(index) },
                    onDelete = {
                        if (locked) return@BlockEditorItem
                        if (focusedTableCell?.blockUid == block.uid) {
                            focusedTableCell = null
                        }
                        codeSelections.remove(block.uid)
                        onDeleteBlock(index)
                    },
                    onConvert = { newKind ->
                        if (locked) return@BlockEditorItem
                        val itemsText = if (block.isList) {
                            block.listItems().joinToString("\n") { it.text }
                        } else {
                            block.text.ifEmpty { block.code }
                        }
                        val convertedListItems = if (block.isList) {
                            block.listItems()
                        } else {
                            itemsText.split("\n").map { MdListItem(text = it) }
                        }
                        val converted = when (newKind) {
                            BlockKind.HEADING_1,
                            BlockKind.HEADING_2,
                            BlockKind.HEADING_3,
                            BlockKind.HEADING_4,
                            BlockKind.HEADING_5,
                            BlockKind.HEADING_6 -> block.copy(kind = newKind, text = itemsText, items = emptyList())
                            BlockKind.PARAGRAPH -> MdBlock(BlockKind.PARAGRAPH, text = itemsText)
                            BlockKind.BULLET -> MdBlock(BlockKind.BULLET).withListItems(convertedListItems)
                            BlockKind.NUMBERED -> MdBlock(BlockKind.NUMBERED, number = 1).withListItems(convertedListItems)
                            BlockKind.CHECKLIST -> MdBlock(BlockKind.CHECKLIST).withListItems(convertedListItems)
                            BlockKind.QUOTE -> MdBlock(BlockKind.QUOTE, text = itemsText)
                            BlockKind.CODE -> MdBlock(BlockKind.CODE, code = itemsText)
                            else -> block
                        }
                        onUpdateBlock(index, null) { converted }
                    },
                    onUpdate = { groupKey, transform -> onUpdateBlock(index, groupKey, transform) },
                    onOpenImage = onOpenImage,
                    onOpenAudio = onOpenAudio,
                    onFocused = {
                        focusedIndex = index
                        if (!block.isList) {
                            focusedListItemIndex = null
                        }
                        if (block.kind != BlockKind.TABLE) {
                            focusedTableCell = null
                        }
                        onFocusedBlockChange(index)
                    },
                    onListItemFocused = { itemIdx ->
                        focusedIndex = index
                        focusedListItemIndex = itemIdx
                        focusedTableCell = null
                        onFocusedBlockChange(index)
                    },
                    onListItemCaretChanged = { itemIdx, offset ->
                        focusedIndex = index
                        focusedListItemIndex = itemIdx
                        focusedCaretOffset = offset
                        focusedTableCell = null
                        onFocusedBlockChange(index)
                    },
                    onTableCellFocused = { row, col ->
                        focusedIndex = index
                        focusedListItemIndex = null
                        focusedTableCell = TableCellFocus(block.uid, row, col)
                        onFocusedBlockChange(index)
                    },
                    codeSelection = codeSelections[block.uid],
                    onCodeSelectionChanged = { selection ->
                        codeSelections[block.uid] = selection
                    },
                    onCaretChanged = { offset ->
                        focusedIndex = index
                        focusedListItemIndex = null
                        focusedCaretOffset = offset
                        if (block.kind != BlockKind.TABLE) {
                            focusedTableCell = null
                        }
                        onFocusedBlockChange(index)
                    },
                    registerFocusKey = { focusKey, requester ->
                        if (requester == null) fieldFocusRequesters.remove(focusKey)
                        else fieldFocusRequesters[focusKey] = requester
                    },
                    onEnterSplitItem = { itemIndex, newText ->
                        if (locked) return@BlockEditorItem false
                        val split = MarkdownDocument.splitListItemOnEnter(blocks, index, itemIndex, newText)
                        if (split != null) {
                            pendingFocusKey = split.focusItemId ?: split.focusBlockUid
                            pendingFocusBlockIndex = if (split.focusBlockUid != null) {
                                split.blocks.indexOfFirst { it.uid == split.focusBlockUid }.takeIf { it >= 0 } ?: index
                            } else {
                                index
                            }
                            onBlocksChanged(split.blocks)
                            true
                        } else {
                            false
                        }
                    },
                    onEnterSplitQuote = { newText ->
                        if (locked) return@BlockEditorItem false
                        val split = MarkdownDocument.splitQuoteOnBlankLine(blocks, index, newText)
                        if (split != null) {
                            val normalized = MarkdownDocument.ensureTextBlocks(split.blocks)
                            val focusUid = split.focusBlockUid
                            pendingFocusKey = focusUid
                            pendingFocusBlockIndex = if (focusUid != null) {
                                normalized.indexOfFirst { it.uid == focusUid }.takeIf { it >= 0 } ?: (index + 1)
                            } else {
                                index + 1
                            }
                            onBlocksChanged(normalized)
                            true
                        } else {
                            false
                        }
                    },
                    onBackspaceEmptyItem = { itemIndex ->
                        if (locked) return@BlockEditorItem false
                        val removed = MarkdownDocument.removeEmptyListItem(blocks, index, itemIndex)
                        if (removed != null) {
                            pendingFocusKey = removed.focusItemId
                            pendingFocusBlockIndex = index
                            onBlocksChanged(removed.blocks)
                            true
                        } else {
                            false
                        }
                    },
                    modifier = Modifier.padding(top = extraTopPadding)
                )
            }
            if (backlinks.isNotEmpty()) {
                item(key = "backlinks_$epoch") {
                    Spacer(Modifier.height(KapsulaDimens.space2))
                    BacklinksSection(
                        backlinks = backlinks,
                        onOpenNote = onOpenBacklink
                    )
                }
            }
            item(key = "bottom_spacer_$epoch") {
                Spacer(Modifier.height(120.dp))
            }
        }

        val activeTableIndex = focusedTableCell?.let { cell ->
            blocks.indexOfFirst { it.uid == cell.blockUid && it.kind == BlockKind.TABLE }
                .takeIf { it >= 0 && it == focusedIndex }
        }
        val activeTableBlock = activeTableIndex?.let { blocks.getOrNull(it) }
        val activeTable = activeTableBlock?.table
        val activeTableLocked = activeTableBlock == null ||
            readOnly ||
            MarkdownDocument.blockKey(activeTableBlock) in lockedBlockKeys
        val isCursorInTable = activeTableIndex != null && activeTable != null && !activeTableLocked
        val activeTableFocus = if (isCursorInTable) focusedTableCell else null
        val canRemoveTableRow = activeTableFocus != null &&
            activeTable != null &&
            activeTableFocus.row > 0 &&
            activeTable.rows.isNotEmpty()
        val canRemoveTableColumn = activeTable != null && activeTable.columns > 1

        val activeCodeIndex = focusedIndex.takeIf {
            it in blocks.indices && blocks[it].kind == BlockKind.CODE && focusedTableCell == null
        }
        val activeCodeBlock = activeCodeIndex?.let { blocks.getOrNull(it) }
        val activeCodeLocked = activeCodeBlock == null ||
            readOnly ||
            MarkdownDocument.blockKey(activeCodeBlock) in lockedBlockKeys
        val isCursorInCode = activeCodeIndex != null && activeCodeBlock != null && !activeCodeLocked

        fun applyCodeAssistEdit(transform: (TextFieldValue) -> TextFieldValue) {
            val idx = activeCodeIndex ?: return
            val curBlock = activeCodeBlock ?: return
            val currentSelection = clampCodeSelection(
                codeSelections[curBlock.uid] ?: TextRange(curBlock.code.length),
                curBlock.code.length
            )
            val nextValue = transform(TextFieldValue(curBlock.code, currentSelection))
            codeSelections[curBlock.uid] = nextValue.selection
            if (nextValue.text != curBlock.code) {
                onUpdateBlock(idx, null) { it.copy(code = nextValue.text) }
            }
            runCatching { fieldFocusRequesters[curBlock.uid]?.requestFocus() }
        }

        // Single-row code assist bar, docked directly above InsertBlockBar when editing a CODE block.
        if (isCursorInCode) {
            CodeBlockAssistBar(
                onPaste = {
                    val clipText = clipboardManager.getText()?.text
                        ?: (context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager)
                            ?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)
                            ?.coerceToText(context)?.toString()
                        ?: ""
                    if (clipText.isNotEmpty()) {
                        applyCodeAssistEdit { cur -> insertCodeSnippet(cur, clipText) }
                    }
                },
                onInsertSymbol = { sym ->
                    applyCodeAssistEdit { cur -> insertCodeSnippet(cur, sym) }
                },
                onDelete = {
                    applyCodeAssistEdit { cur -> deleteCodeForwardOrSelection(cur) }
                },
                onMoveLeft = {
                    applyCodeAssistEdit { cur -> moveCodeCursorLeft(cur) }
                },
                onMoveRight = {
                    applyCodeAssistEdit { cur -> moveCodeCursorRight(cur) }
                }
            )
        }

        val activeListIndex = focusedIndex.takeIf {
            it in blocks.indices &&
                (blocks[it].kind == BlockKind.BULLET || blocks[it].kind == BlockKind.NUMBERED) &&
                focusedTableCell == null
        }
        val activeListBlock = activeListIndex?.let { blocks.getOrNull(it) }
        val activeListLocked = activeListBlock == null ||
            readOnly ||
            MarkdownDocument.blockKey(activeListBlock) in lockedBlockKeys
        val activeListItems = activeListBlock?.listItems().orEmpty()
        val activeListItemIdx = (focusedListItemIndex ?: 0).coerceIn(0, (activeListItems.size - 1).coerceAtLeast(0))
        val activeListItem = activeListItems.getOrNull(activeListItemIdx)
        val isCursorInList = activeListIndex != null && activeListBlock != null && activeListItem != null && !activeListLocked

        if (isCursorInList && activeListIndex != null && activeListBlock != null && activeListItem != null) {
            ListBlockAssistBar(
                currentLevel = activeListItem.level,
                canOutdent = activeListItem.level > 0,
                canIndent = activeListItem.level < MarkdownDocument.MAX_LIST_LEVEL,
                isNumbered = activeListBlock.kind == BlockKind.NUMBERED,
                numberStyle = activeListBlock.numberStyle,
                onOutdent = {
                    val updated = MarkdownDocument.outdentListItem(blocks, activeListIndex, activeListItemIdx)
                    if (updated != null) {
                        onBlocksChanged(updated)
                        runCatching { fieldFocusRequesters[activeListItem.id]?.requestFocus() }
                    }
                },
                onIndent = {
                    val updated = MarkdownDocument.indentListItem(blocks, activeListIndex, activeListItemIdx)
                    if (updated != null) {
                        onBlocksChanged(updated)
                        runCatching { fieldFocusRequesters[activeListItem.id]?.requestFocus() }
                    }
                },
                onToggleNumberStyle = {
                    val updated = MarkdownDocument.toggleNumberedListStyle(blocks, activeListIndex)
                    if (updated != null) {
                        onBlocksChanged(updated)
                        runCatching { fieldFocusRequesters[activeListItem.id]?.requestFocus() }
                    }
                }
            )
        }

        // Persistent add-block panel, kept flush above the keyboard.
        InsertBlockBar(
            enabled = !readOnly,
            canUndo = canUndo,
            onUndo = onUndo,
            onInsertLink = { showInsertLinkDialog = true },
            onInsert = { newBlock ->
                val result = MarkdownDocument.insertBlockAtCaret(
                    blocks = blocks,
                    focusedBlockIndex = focusedIndex,
                    caretOffset = focusedCaretOffset,
                    newBlock = newBlock
                )
                val insertedIdx = result.blocks.indexOfFirst { it.uid == newBlock.uid }.takeIf { it >= 0 } ?: 0
                pendingFocusBlockIndex = insertedIdx
                pendingFocusKey = result.focusItemId ?: result.focusBlockUid
                focusedIndex = insertedIdx
                focusedCaretOffset = 0
                focusedTableCell = null
                onBlocksChanged(result.blocks)
            },
            isCursorInTable = isCursorInTable,
            canRemoveTableRow = canRemoveTableRow,
            canRemoveTableColumn = canRemoveTableColumn,
            onInsertTable = {
                val newTableBlock = MdBlock(kind = BlockKind.TABLE, table = createDefaultTable())
                val result = MarkdownDocument.insertBlockAtCaret(
                    blocks = blocks,
                    focusedBlockIndex = focusedIndex,
                    caretOffset = focusedCaretOffset,
                    newBlock = newTableBlock
                )
                val insertedIdx = result.blocks.indexOfFirst { it.uid == newTableBlock.uid }.takeIf { it >= 0 } ?: 0
                pendingFocusBlockIndex = insertedIdx
                pendingFocusKey = "table_${newTableBlock.uid}_0_0"
                focusedIndex = insertedIdx
                focusedCaretOffset = 0
                focusedTableCell = TableCellFocus(newTableBlock.uid, 0, 0)
                onBlocksChanged(result.blocks)
            },
            onAddTableColumnRight = {
                val idx = activeTableIndex ?: return@InsertBlockBar
                val curTable = activeTable ?: return@InsertBlockBar
                val focus = activeTableFocus ?: return@InsertBlockBar
                val targetCol = focus.col.coerceIn(0, (curTable.columns - 1).coerceAtLeast(0))
                val updatedTable = curTable.addColumnAfter(targetCol)
                val nextCol = (targetCol + 1).coerceIn(0, (updatedTable.columns - 1).coerceAtLeast(0))
                val nextFocus = TableCellFocus(focus.blockUid, focus.row, nextCol)
                focusedTableCell = nextFocus
                pendingFocusBlockIndex = idx
                pendingFocusKey = "table_${focus.blockUid}_${nextFocus.row}_${nextFocus.col}"
                onUpdateBlock(idx, null) { it.copy(table = updatedTable) }
            },
            onRemoveTableColumn = {
                val idx = activeTableIndex ?: return@InsertBlockBar
                val curTable = activeTable ?: return@InsertBlockBar
                val focus = activeTableFocus ?: return@InsertBlockBar
                if (curTable.columns <= 1) return@InsertBlockBar
                val targetCol = focus.col.coerceIn(0, curTable.columns - 1)
                val updatedTable = curTable.removeColumn(targetCol)
                val nextCol = targetCol.coerceIn(0, (updatedTable.columns - 1).coerceAtLeast(0))
                val nextFocus = TableCellFocus(focus.blockUid, focus.row, nextCol)
                focusedTableCell = nextFocus
                pendingFocusBlockIndex = idx
                pendingFocusKey = "table_${focus.blockUid}_${nextFocus.row}_${nextFocus.col}"
                onUpdateBlock(idx, null) { it.copy(table = updatedTable) }
            },
            onRemoveTableRow = {
                val idx = activeTableIndex ?: return@InsertBlockBar
                val curTable = activeTable ?: return@InsertBlockBar
                val focus = activeTableFocus ?: return@InsertBlockBar
                if (focus.row <= 0 || focus.row - 1 >= curTable.rows.size) return@InsertBlockBar
                val updatedTable = curTable.removeRow(focus.row)
                val nextRow = focus.row.coerceAtMost(updatedTable.rows.size)
                val nextCol = focus.col.coerceIn(0, (updatedTable.columns - 1).coerceAtLeast(0))
                val nextFocus = TableCellFocus(focus.blockUid, nextRow, nextCol)
                focusedTableCell = nextFocus
                pendingFocusBlockIndex = idx
                pendingFocusKey = "table_${focus.blockUid}_${nextFocus.row}_${nextFocus.col}"
                onUpdateBlock(idx, null) { it.copy(table = updatedTable) }
            },
            onAddTableRowBelow = {
                val idx = activeTableIndex ?: return@InsertBlockBar
                val curTable = activeTable ?: return@InsertBlockBar
                val focus = activeTableFocus ?: return@InsertBlockBar
                val targetRow = focus.row.coerceIn(0, curTable.rows.size)
                val updatedTable = curTable.addRowAfter(targetRow)
                val nextRow = (targetRow + 1).coerceAtMost(updatedTable.rows.size)
                val nextCol = focus.col.coerceIn(0, (updatedTable.columns - 1).coerceAtLeast(0))
                val nextFocus = TableCellFocus(focus.blockUid, nextRow, nextCol)
                focusedTableCell = nextFocus
                pendingFocusBlockIndex = idx
                pendingFocusKey = "table_${focus.blockUid}_${nextFocus.row}_${nextFocus.col}"
                onUpdateBlock(idx, null) { it.copy(table = updatedTable) }
            },
            onPickImage = onPickImage,
            onTakePhoto = onTakePhoto,
            onRecordAudio = onRecordAudio
        )
    }

    if (showInsertLinkDialog) {
        var linkTitleInput by remember { mutableStateOf("") }
        var linkUrlInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showInsertLinkDialog = false },
            title = { Text(stringResource(R.string.insert_link_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)) {
                    OutlinedTextField(
                        value = linkTitleInput,
                        onValueChange = { linkTitleInput = it },
                        label = { Text(stringResource(R.string.link_name_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = linkUrlInput,
                        onValueChange = { linkUrlInput = it },
                        label = { Text(stringResource(R.string.link_url_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = linkUrlInput.trim().isNotEmpty(),
                    onClick = {
                        val linkSyntax = InlineMarkdown.formatLinkMarkdown(
                            title = linkTitleInput,
                            url = linkUrlInput
                        )
                        if (linkSyntax.isEmpty()) {
                            showInsertLinkDialog = false
                            return@TextButton
                        }

                        val idx = focusedIndex
                        val targetBlock = blocks.getOrNull(idx)
                        val targetLocked = targetBlock == null ||
                            readOnly ||
                            MarkdownDocument.blockKey(targetBlock) in lockedBlockKeys
                        if (targetBlock != null && !targetLocked && targetBlock.isPlainText) {
                            val updatedBlocks = blocks.toMutableList()
                            if (targetBlock.isList) {
                                val items = targetBlock.listItems().toMutableList()
                                val itemIdx = (focusedListItemIndex ?: 0).coerceIn(0, (items.size - 1).coerceAtLeast(0))
                                if (itemIdx in items.indices) {
                                    val curText = items[itemIdx].text
                                    val offset = (focusedCaretOffset ?: curText.length).coerceIn(0, curText.length)
                                    val nextText = curText.substring(0, offset) + linkSyntax + curText.substring(offset)
                                    items[itemIdx] = items[itemIdx].copy(text = nextText)
                                    updatedBlocks[idx] = targetBlock.withListItems(items)
                                    pendingFocusBlockIndex = idx
                                    pendingFocusKey = items[itemIdx].id
                                    pendingCaretTargetKey = items[itemIdx].id
                                    pendingCaretOffset = offset + linkSyntax.length
                                    focusedCaretOffset = offset + linkSyntax.length
                                }
                            } else {
                                val curText = targetBlock.text
                                val offset = (focusedCaretOffset ?: curText.length).coerceIn(0, curText.length)
                                val nextText = curText.substring(0, offset) + linkSyntax + curText.substring(offset)
                                updatedBlocks[idx] = targetBlock.copy(text = nextText)
                                pendingFocusBlockIndex = idx
                                pendingFocusKey = targetBlock.uid
                                pendingCaretTargetKey = targetBlock.uid
                                pendingCaretOffset = offset + linkSyntax.length
                                focusedCaretOffset = offset + linkSyntax.length
                            }
                            onBlocksAndLinksChanged(updatedBlocks, linkDefs)
                        } else {
                            val newParagraph = MdBlock(BlockKind.PARAGRAPH, text = linkSyntax)
                            val result = MarkdownDocument.insertBlockAtCaret(
                                blocks = blocks,
                                focusedBlockIndex = focusedIndex,
                                caretOffset = focusedCaretOffset,
                                newBlock = newParagraph
                            )
                            val insertedIdx = result.blocks.indexOfFirst { it.uid == newParagraph.uid }.takeIf { it >= 0 } ?: 0
                            pendingFocusBlockIndex = insertedIdx
                            pendingFocusKey = newParagraph.uid
                            pendingCaretTargetKey = newParagraph.uid
                            pendingCaretOffset = linkSyntax.length
                            focusedIndex = insertedIdx
                            focusedCaretOffset = linkSyntax.length
                            onBlocksAndLinksChanged(result.blocks, linkDefs)
                        }
                        showInsertLinkDialog = false
                    }
                ) {
                    Text(stringResource(R.string.insert_link_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showInsertLinkDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun BlockEditorItem(
    block: MdBlock,
    linkDefs: Map<String, String> = emptyMap(),
    allNoteTitles: List<String> = emptyList(),
    onLinkClick: (String) -> Unit = {},
    onWikiLinkClick: (String) -> Unit = {},
    pendingCaretTargetKey: String? = null,
    pendingCaretOffset: Int? = null,
    onConsumePendingCaret: () -> Unit = {},
    locked: Boolean,
    bitmaps: Map<String, ImageBitmap>,
    attachments: List<AttachmentItem>,
    repo: VaultRepository,
    menuExpanded: Boolean,
    onMenuClick: () -> Unit,
    onMenuDismiss: () -> Unit,
    onToggleLock: () -> Unit,
    onDelete: () -> Unit,
    onConvert: (BlockKind) -> Unit,
    onUpdate: (String?, (MdBlock) -> MdBlock) -> Unit,
    onOpenImage: (String) -> Unit,
    onOpenAudio: (String) -> Unit,
    onFocused: () -> Unit,
    onListItemFocused: (Int) -> Unit = {},
    onListItemCaretChanged: (Int, Int) -> Unit = { _, _ -> },
    onTableCellFocused: (Int, Int) -> Unit = { _, _ -> },
    codeSelection: TextRange? = null,
    onCodeSelectionChanged: (TextRange) -> Unit = {},
    onCaretChanged: (Int) -> Unit = {},
    registerFocusKey: (String, FocusRequester?) -> Unit,
    onEnterSplitItem: (Int, String) -> Boolean,
    onEnterSplitQuote: (String) -> Boolean = { false },
    onBackspaceEmptyItem: (Int) -> Boolean,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val inlineCodeBg = colors.surfaceContainerHigh
    val linkColor = colors.primary
    val blockRequester = remember(block.uid) { FocusRequester() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
            .background(if (locked) colors.surfaceContainerLow else Color.Transparent)
            .padding(vertical = 2.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            if (locked) {
                Icon(
                    Icons.Default.Lock,
                    contentDescription = stringResource(R.string.block_locked),
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier
                        .padding(start = 4.dp, top = 12.dp)
                        .size(14.dp)
                )
                Spacer(Modifier.width(KapsulaDimens.space1))
            }
            Box(modifier = Modifier.weight(1f)) {
                when (block.kind) {
                    BlockKind.HEADING_1,
                    BlockKind.HEADING_2,
                    BlockKind.HEADING_3,
                    BlockKind.HEADING_4,
                    BlockKind.HEADING_5,
                    BlockKind.HEADING_6 -> InlineFormattedField(
                        raw = block.text,
                        linkDefs = linkDefs,
                        allNoteTitles = allNoteTitles,
                        onLinkClick = onLinkClick,
                        onWikiLinkClick = onWikiLinkClick,
                        enabled = !locked,
                        textStyle = headingStyleFor(block.kind).copy(
                            color = if (block.kind == BlockKind.HEADING_6) colors.onSurfaceVariant else colors.onBackground
                        ),
                        placeholder = stringResource(R.string.heading_placeholder),
                        onRawChange = { value ->
                            val gk = if (value.count { it == '\n' } != block.text.count { it == '\n' }) null else "block_${block.uid}"
                            onUpdate(gk) { it.copy(text = value) }
                        },
                        onFocused = onFocused,
                        onCaretChanged = onCaretChanged,
                        fieldKey = block.uid,
                        focusRequester = blockRequester,
                        registerFocusRequester = { req -> registerFocusKey(block.uid, req) },
                        pendingCaretOffset = if (pendingCaretTargetKey == block.uid) pendingCaretOffset else null,
                        onConsumePendingCaret = onConsumePendingCaret
                    )
                    BlockKind.PARAGRAPH -> InlineFormattedField(
                        raw = block.text,
                        linkDefs = linkDefs,
                        allNoteTitles = allNoteTitles,
                        onLinkClick = onLinkClick,
                        onWikiLinkClick = onWikiLinkClick,
                        enabled = !locked,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onBackground),
                        placeholder = stringResource(R.string.paragraph_placeholder),
                        onRawChange = { value ->
                            val gk = if (value.count { it == '\n' } != block.text.count { it == '\n' }) null else "block_${block.uid}"
                            onUpdate(gk) { it.copy(text = value) }
                        },
                        onFocused = onFocused,
                        onCaretChanged = onCaretChanged,
                        fieldKey = block.uid,
                        focusRequester = blockRequester,
                        registerFocusRequester = { req -> registerFocusKey(block.uid, req) },
                        pendingCaretOffset = if (pendingCaretTargetKey == block.uid) pendingCaretOffset else null,
                        onConsumePendingCaret = onConsumePendingCaret
                    )
                    BlockKind.BULLET -> Column(
                        modifier = Modifier.testTag(ListBlockTestTags.BULLET_BLOCK),
                        verticalArrangement = Arrangement.spacedBy(ListBlockDefaults.ItemSpacing)
                    ) {
                        val listItems = block.listItems()
                        listItems.forEachIndexed { itemIdx, item ->
                            key(item.id) {
                                val itemRequester = remember(item.id) { FocusRequester() }
                                val indentDp = (item.level.coerceIn(0, MarkdownDocument.MAX_LIST_LEVEL) * 20).dp
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    modifier = Modifier.padding(start = indentDp)
                                ) {
                                    Box(modifier = Modifier.width(20.dp).padding(top = 12.dp)) {
                                        when {
                                            item.level <= 0 -> Box(
                                                modifier = Modifier
                                                    .size(5.dp)
                                                    .clip(RoundedCornerShape(50))
                                                    .background(colors.onSurfaceVariant)
                                            )
                                            item.level == 1 -> Box(
                                                modifier = Modifier
                                                    .size(5.dp)
                                                    .border(1.2.dp, colors.onSurfaceVariant, RoundedCornerShape(50))
                                            )
                                            else -> Box(
                                                modifier = Modifier
                                                    .size(4.5.dp)
                                                    .clip(RoundedCornerShape(1.dp))
                                                    .background(colors.onSurfaceVariant)
                                            )
                                        }
                                    }
                                    InlineFormattedField(
                                        raw = item.text,
                                        linkDefs = linkDefs,
                                        allNoteTitles = allNoteTitles,
                                        onLinkClick = onLinkClick,
                                        onWikiLinkClick = onWikiLinkClick,
                                        enabled = !locked,
                                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onBackground),
                                        placeholder = stringResource(R.string.list_item_placeholder),
                                        onRawChange = { value ->
                                            onUpdate("item_${item.id}") { cur ->
                                                val updated = cur.listItems().toMutableList()
                                                if (itemIdx in updated.indices) {
                                                    updated[itemIdx] = updated[itemIdx].copy(text = value)
                                                }
                                                cur.withListItems(updated)
                                            }
                                        },
                                        onFocused = { onListItemFocused(itemIdx) },
                                        onCaretChanged = { offset -> onListItemCaretChanged(itemIdx, offset) },
                                        fieldKey = item.id,
                                        focusRequester = itemRequester,
                                        registerFocusRequester = { req -> registerFocusKey(item.id, req) },
                                        pendingCaretOffset = if (pendingCaretTargetKey == item.id) pendingCaretOffset else null,
                                        onConsumePendingCaret = onConsumePendingCaret,
                                        onEnterSplit = { nextText -> onEnterSplitItem(itemIdx, nextText) },
                                        onBackspaceEmpty = { onBackspaceEmptyItem(itemIdx) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                    BlockKind.NUMBERED -> Column(
                        modifier = Modifier.testTag(ListBlockTestTags.NUMBERED_BLOCK),
                        verticalArrangement = Arrangement.spacedBy(ListBlockDefaults.ItemSpacing)
                    ) {
                        val listItems = block.listItems()
                        val numbers = MarkdownDocument.computeListItemNumbers(listItems, block.number)
                        listItems.forEachIndexed { itemIdx, item ->
                            key(item.id) {
                                val itemRequester = remember(item.id) { FocusRequester() }
                                val indentDp = (item.level.coerceIn(0, MarkdownDocument.MAX_LIST_LEVEL) * 20).dp
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    modifier = Modifier.padding(start = indentDp)
                                ) {
                                    Text(
                                        text = "${numbers[itemIdx]}${block.numberStyle.delimiter}",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = colors.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 4.dp).width(26.dp)
                                    )
                                    InlineFormattedField(
                                        raw = item.text,
                                        linkDefs = linkDefs,
                                        allNoteTitles = allNoteTitles,
                                        onLinkClick = onLinkClick,
                                        onWikiLinkClick = onWikiLinkClick,
                                        enabled = !locked,
                                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onBackground),
                                        placeholder = stringResource(R.string.list_item_placeholder),
                                        onRawChange = { value ->
                                            onUpdate("item_${item.id}") { cur ->
                                                val updated = cur.listItems().toMutableList()
                                                if (itemIdx in updated.indices) {
                                                    updated[itemIdx] = updated[itemIdx].copy(text = value)
                                                }
                                                cur.withListItems(updated)
                                            }
                                        },
                                        onFocused = { onListItemFocused(itemIdx) },
                                        onCaretChanged = { offset -> onListItemCaretChanged(itemIdx, offset) },
                                        fieldKey = item.id,
                                        focusRequester = itemRequester,
                                        registerFocusRequester = { req -> registerFocusKey(item.id, req) },
                                        pendingCaretOffset = if (pendingCaretTargetKey == item.id) pendingCaretOffset else null,
                                        onConsumePendingCaret = onConsumePendingCaret,
                                        onEnterSplit = { nextText -> onEnterSplitItem(itemIdx, nextText) },
                                        onBackspaceEmpty = { onBackspaceEmptyItem(itemIdx) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                    BlockKind.CHECKLIST -> Column(
                        modifier = Modifier.testTag(ListBlockTestTags.CHECKLIST_BLOCK),
                        verticalArrangement = Arrangement.spacedBy(ListBlockDefaults.ItemSpacing)
                    ) {
                        val listItems = block.listItems()
                        listItems.forEachIndexed { itemIdx, item ->
                            key(item.id) {
                                val itemRequester = remember(item.id) { FocusRequester() }
                                val indentDp = (item.level.coerceIn(0, MarkdownDocument.MAX_LIST_LEVEL) * 20).dp
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    modifier = Modifier.padding(start = indentDp)
                                ) {
                                    CheckboxControl(
                                        checked = item.checked,
                                        enabled = !locked,
                                        compact = true,
                                        onCheckedChange = { value ->
                                            onUpdate(null) { cur ->
                                                val updated = cur.listItems().toMutableList()
                                                if (itemIdx in updated.indices) {
                                                    updated[itemIdx] = updated[itemIdx].copy(checked = value)
                                                }
                                                cur.withListItems(updated)
                                            }
                                        }
                                    )
                                    InlineFormattedField(
                                        raw = item.text,
                                        linkDefs = linkDefs,
                                        allNoteTitles = allNoteTitles,
                                        onLinkClick = onLinkClick,
                                        onWikiLinkClick = onWikiLinkClick,
                                        enabled = !locked,
                                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                                            color = colors.onBackground,
                                            textDecoration = if (item.checked) TextDecoration.LineThrough else null
                                        ),
                                        placeholder = stringResource(R.string.checklist_item_placeholder),
                                        onRawChange = { value ->
                                            onUpdate("item_${item.id}") { cur ->
                                                val updated = cur.listItems().toMutableList()
                                                if (itemIdx in updated.indices) {
                                                    updated[itemIdx] = updated[itemIdx].copy(text = value)
                                                }
                                                cur.withListItems(updated)
                                            }
                                        },
                                        onFocused = { onListItemFocused(itemIdx) },
                                        onCaretChanged = { offset -> onListItemCaretChanged(itemIdx, offset) },
                                        fieldKey = item.id,
                                        focusRequester = itemRequester,
                                        registerFocusRequester = { req -> registerFocusKey(item.id, req) },
                                        pendingCaretOffset = if (pendingCaretTargetKey == item.id) pendingCaretOffset else null,
                                        onConsumePendingCaret = onConsumePendingCaret,
                                        onEnterSplit = { nextText -> onEnterSplitItem(itemIdx, nextText) },
                                        onBackspaceEmpty = { onBackspaceEmptyItem(itemIdx) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                    BlockKind.QUOTE -> QuoteBlockRow(
                        minBarHeight = QuoteBlockDefaults.EditorMinBarHeight
                    ) {
                        InlineFormattedField(
                            raw = block.text,
                            linkDefs = linkDefs,
                            allNoteTitles = allNoteTitles,
                            onLinkClick = onLinkClick,
                            onWikiLinkClick = onWikiLinkClick,
                            enabled = !locked,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = colors.onSurfaceVariant,
                                fontStyle = FontStyle.Italic
                            ),
                            placeholder = stringResource(R.string.quote_placeholder),
                            onRawChange = { value ->
                                val gk = if (value.count { it == '\n' } != block.text.count { it == '\n' }) null else "block_${block.uid}"
                                onUpdate(gk) { it.copy(text = value) }
                            },
                            onFocused = onFocused,
                            onCaretChanged = onCaretChanged,
                            fieldKey = block.uid,
                            focusRequester = blockRequester,
                            registerFocusRequester = { req -> registerFocusKey(block.uid, req) },
                            pendingCaretOffset = if (pendingCaretTargetKey == block.uid) pendingCaretOffset else null,
                            onConsumePendingCaret = onConsumePendingCaret,
                            onEnterSplit = onEnterSplitQuote
                        )
                    }
                    BlockKind.CODE -> Surface(
                        color = colors.surfaceContainerLow,
                        shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        var codeField by remember(block.uid) {
                            mutableStateOf(
                                TextFieldValue(
                                    block.code,
                                    clampCodeSelection(
                                        codeSelection ?: TextRange(block.code.length),
                                        block.code.length
                                    )
                                )
                            )
                        }
                        var codeFocused by remember(block.uid) { mutableStateOf(false) }
                        if (codeField.text != block.code) {
                            val targetSel = if (codeSelection != null) {
                                clampCodeSelection(codeSelection, block.code.length)
                            } else if (codeFocused) {
                                clampCodeSelection(codeField.selection, block.code.length)
                            } else {
                                TextRange(0)
                            }
                            codeField = TextFieldValue(block.code, targetSel)
                        } else if (codeSelection != null && codeSelection != codeField.selection) {
                            codeField = codeField.copy(
                                selection = clampCodeSelection(codeSelection, codeField.text.length)
                            )
                        }
                        DisposableEffect(block.uid) {
                            registerFocusKey(block.uid, blockRequester)
                            onDispose { registerFocusKey(block.uid, null) }
                        }
                        BasicTextField(
                            value = codeField,
                            onValueChange = { next ->
                                if (!locked) {
                                    codeField = next
                                    onCodeSelectionChanged(next.selection)
                                    if (next.text != block.code) {
                                        val gk = if (next.text.count { it == '\n' } != block.code.count { it == '\n' }) null else "block_${block.uid}"
                                        onUpdate(gk) { it.copy(code = next.text) }
                                    }
                                }
                            },
                            enabled = !locked,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                color = colors.onSurface
                            ),
                            cursorBrush = SolidColor(colors.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(KapsulaDimens.space3)
                                .focusRequester(blockRequester)
                                .onFocusChanged {
                                    codeFocused = it.isFocused
                                    if (it.isFocused) {
                                        onFocused()
                                        onCodeSelectionChanged(codeField.selection)
                                    }
                                }
                                .semantics { contentDescription = "Code block" }
                        )
                    }
                    BlockKind.TABLE -> BlockTableEditor(
                        blockUid = block.uid,
                        table = block.table ?: MdTable(listOf("", ""), emptyList()),
                        locked = locked,
                        onUpdate = { table ->
                            val prev = block.table
                            val sameShape = prev != null &&
                                prev.rows.size == table.rows.size &&
                                prev.columns == table.columns
                            onUpdate(if (sameShape) "table_${block.uid}" else null) { it.copy(table = table) }
                        },
                        onCellFocused = onTableCellFocused,
                        registerCellFocusRequester = registerFocusKey
                    )
                    BlockKind.IMAGE -> {
                        val bitmap = bitmaps[block.imageId]
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(KapsulaDimens.cornerMedium))
                                .border(1.dp, colors.outlineVariant, RoundedCornerShape(KapsulaDimens.cornerMedium))
                                .clickable { onOpenImage(block.imageId) }
                        ) {
                            if (bitmap != null) {
                                Image(
                                    bitmap = bitmap,
                                    contentDescription = block.imageAlt.ifEmpty { block.imageId },
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 260.dp)
                                )
                            } else {
                                Text(
                                    text = stringResource(R.string.image_unavailable),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                    modifier = Modifier.padding(KapsulaDimens.space3)
                                )
                            }
                        }
                    }
                    BlockKind.AUDIO -> AudioBlockPlayer(
                        attachment = attachments.firstOrNull { it.id == block.imageId },
                        attachmentId = block.imageId,
                        repo = repo,
                        locked = locked,
                        displayName = block.imageAlt,
                        onRename = { newName -> onUpdate(null) { it.copy(imageAlt = newName) } },
                        modifier = Modifier.fillMaxWidth()
                    )
                    BlockKind.DIVIDER -> HorizontalDivider(
                        color = colors.outlineVariant,
                        modifier = Modifier.padding(vertical = KapsulaDimens.space2)
                    )
                }
            }
            // Block action menu (lock, convert, delete), hidden for empty separator paragraph fields
            val isEmptyParagraphField = block.kind == BlockKind.PARAGRAPH && block.text.isEmpty()
            if (!isEmptyParagraphField) {
                var headingSubmenuExpanded by remember(block.uid) { mutableStateOf(false) }
                Box {
                    IconButton(
                        onClick = { if (menuExpanded) onMenuDismiss() else onMenuClick() },
                        modifier = Modifier
                            .size(KapsulaDimens.touchTarget)
                            .semantics { contentDescription = "Block actions" }
                    ) {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = onMenuDismiss) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (locked) stringResource(R.string.unlock_block)
                                    else stringResource(R.string.lock_block)
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    if (locked) Icons.Default.LockOpen else Icons.Default.Lock,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                onMenuDismiss()
                                onToggleLock()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.style_heading)) },
                            trailingIcon = {
                                Icon(
                                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = null
                                )
                            },
                            enabled = !locked,
                            onClick = {
                                if (!locked) {
                                    onMenuDismiss()
                                    headingSubmenuExpanded = true
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.style_paragraph)) },
                            enabled = !locked,
                            onClick = { if (!locked) { onMenuDismiss(); onConvert(BlockKind.PARAGRAPH) } }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.style_quote)) },
                            enabled = !locked,
                            onClick = { if (!locked) { onMenuDismiss(); onConvert(BlockKind.QUOTE) } }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.style_code)) },
                            enabled = !locked,
                            onClick = { if (!locked) { onMenuDismiss(); onConvert(BlockKind.CODE) } }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.delete_block)) },
                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                            enabled = !locked,
                            onClick = { if (!locked) { onMenuDismiss(); onDelete() } }
                        )
                    }
                    DropdownMenu(
                        expanded = headingSubmenuExpanded,
                        onDismissRequest = { headingSubmenuExpanded = false }
                    ) {
                        val headingOptions = listOf(
                            BlockKind.HEADING_1 to R.string.style_heading_1,
                            BlockKind.HEADING_2 to R.string.style_heading_2,
                            BlockKind.HEADING_3 to R.string.style_heading_3,
                            BlockKind.HEADING_4 to R.string.style_heading_4,
                            BlockKind.HEADING_5 to R.string.style_heading_5,
                            BlockKind.HEADING_6 to R.string.style_heading_6
                        )
                        headingOptions.forEach { (kind, labelRes) ->
                            DropdownMenuItem(
                                text = { Text(stringResource(labelRes)) },
                                trailingIcon = if (block.kind == kind) {
                                    { Icon(Icons.Default.Check, contentDescription = null) }
                                } else null,
                                enabled = !locked,
                                onClick = {
                                    headingSubmenuExpanded = false
                                    if (!locked) onConvert(kind)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckboxControl(
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    compact: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(if (compact) 32.dp else KapsulaDimens.touchTarget)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .semantics { contentDescription = if (checked) "Checked" else "Unchecked" },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 18.dp else 20.dp)
                .border(
                    1.5.dp,
                    if (checked) colors.primary else colors.outline,
                    RoundedCornerShape(4.dp)
                )
                .background(if (checked) colors.primary else Color.Transparent, RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    tint = colors.onPrimary,
                    modifier = Modifier.size(if (compact) 12.dp else 13.dp)
                )
            }
        }
    }
}

@Composable
private fun InlineFormattedField(
    raw: String,
    linkDefs: Map<String, String> = emptyMap(),
    allNoteTitles: List<String> = emptyList(),
    onLinkClick: ((String) -> Unit)? = null,
    onWikiLinkClick: ((String) -> Unit)? = null,
    enabled: Boolean,
    textStyle: androidx.compose.ui.text.TextStyle,
    placeholder: String,
    onRawChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {},
    onCaretChanged: (Int) -> Unit = {},
    fieldKey: Any? = null,
    focusRequester: FocusRequester? = null,
    registerFocusRequester: ((FocusRequester?) -> Unit)? = null,
    pendingCaretOffset: Int? = null,
    onConsumePendingCaret: () -> Unit = {},
    onEnterSplit: ((String) -> Boolean)? = null,
    onBackspaceEmpty: (() -> Boolean)? = null
) {
    val colors = MaterialTheme.colorScheme
    val transformation = remember(colors.primary, colors.surfaceContainerHigh, linkDefs) {
        MarkdownInlineVisualTransformation(colors.primary, colors.surfaceContainerHigh, linkDefs)
    }
    var focused by remember(fieldKey) { mutableStateOf(false) }
    var field by remember(fieldKey) { mutableStateOf(TextFieldValue(raw, TextRange(raw.length))) }
    var fieldFocused by remember(fieldKey) { mutableStateOf(false) }
    var editingLink by remember(fieldKey) { mutableStateOf<EditableLinkMatch?>(null) }
    if (!fieldFocused && field.text != raw) {
        field = TextFieldValue(raw, TextRange(0))
    } else if (fieldFocused && field.text != raw) {
        val clamped = field.selection.start.coerceIn(0, raw.length)
        field = TextFieldValue(raw, TextRange(clamped))
    }
    LaunchedEffect(raw, pendingCaretOffset) {
        val targetCaret = pendingCaretOffset ?: return@LaunchedEffect
        val clamped = targetCaret.coerceIn(0, raw.length)
        field = TextFieldValue(raw, TextRange(clamped))
        onCaretChanged(clamped)
        onConsumePendingCaret()
    }
    // Register this field's requester so an Enter split can move focus into
    // the newly created list item. Registration happens after composition.
    DisposableEffect(fieldKey, focusRequester) {
        if (focusRequester != null) registerFocusRequester?.invoke(focusRequester)
        onDispose {
            if (focusRequester != null) registerFocusRequester?.invoke(null)
        }
    }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current

    fun apply(wrapped: String, cursor: Int) {
        field = TextFieldValue(wrapped, TextRange(cursor))
        onRawChange(wrapped)
    }

    fun wrapSelection(prefix: String, suffix: String) {
        val text = field.text
        val start = field.selection.min.coerceIn(0, text.length)
        val end = field.selection.max.coerceIn(0, text.length)
        if (start == end) {
            apply(text.substring(0, start) + prefix + suffix + text.substring(end), start + prefix.length)
            return
        }
        val selected = text.substring(start, end)
        val updated = text.substring(0, start) + prefix + selected + suffix + text.substring(end)
        apply(updated, start + prefix.length + selected.length)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (!enabled) {
            if (raw.isEmpty()) {
                Text(
                    text = placeholder,
                    style = textStyle.copy(color = colors.onSurfaceVariant.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                )
            } else {
                Text(
                    text = InlineMarkdown.render(
                        markdown = raw,
                        linkColor = colors.primary,
                        codeBackground = colors.surfaceContainerHigh,
                        onLinkClick = onLinkClick,
                        linkDefs = linkDefs,
                        onWikiLinkClick = onWikiLinkClick
                    ),
                    style = textStyle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                )
            }
        } else {
        BasicTextField(
            value = field,
            onValueChange = { next ->
                if (onEnterSplit != null && next.text.contains('\n')) {
                    val handled = onEnterSplit(next.text)
                    if (handled) {
                        val before = if (next.text.contains("\n\n")) {
                            next.text.substringBefore("\n\n").trimEnd('\n')
                        } else {
                            next.text.substringBefore('\n')
                        }
                        field = TextFieldValue(before, TextRange(before.length))
                        return@BasicTextField
                    }
                }
                // Soft keyboards report Backspace in an empty field as an IME
                // edit command that leaves the value unchanged (empty, caret 0).
                if (onBackspaceEmpty != null && enabled && fieldFocused &&
                    raw.isEmpty() && field.text.isEmpty() &&
                    next.text.isEmpty() && next.selection.start == 0 && next.selection.end == 0
                ) {
                    if (onBackspaceEmpty()) return@BasicTextField
                }
                if (fieldFocused) onCaretChanged(next.selection.start)
                field = next
                if (next.text != raw) onRawChange(next.text)
            },
            enabled = enabled,
            readOnly = !enabled,
            textStyle = textStyle,
            cursorBrush = SolidColor(colors.primary),
            visualTransformation = transformation,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown &&
                        (event.key == Key.Backspace || event.key == Key.Delete) &&
                        field.text.isEmpty() && field.selection.start == 0 && field.selection.end == 0
                    ) {
                        onBackspaceEmpty?.invoke() == true
                    } else {
                        false
                    }
                }
                .onFocusChanged { state ->
                    fieldFocused = state.isFocused
                    if (state.isFocused) {
                        onFocused()
                        onCaretChanged(field.selection.start)
                    }
                }
                .semantics { contentDescription = placeholder },
            decorationBox = { inner ->
                Box {
                    if (raw.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = textStyle.copy(color = colors.onSurfaceVariant.copy(alpha = 0.6f))
                        )
                    }
                    inner()
                }
            }
        )
        }
        if (fieldFocused && enabled) {
            val wikiMatch = WikiLinkAutocomplete.activeQuery(field.text, field.selection.start)
            val suggestions = if (wikiMatch != null) {
                WikiLinkAutocomplete.filterSuggestions(allNoteTitles, wikiMatch.query)
            } else {
                emptyList()
            }
            if (wikiMatch != null && suggestions.isNotEmpty()) {
                Surface(
                    color = colors.surfaceContainerHigh,
                    tonalElevation = 3.dp,
                    shadowElevation = 4.dp,
                    shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .heightIn(max = 180.dp)
                ) {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        suggestions.forEachIndexed { idx, suggestion ->
                            if (idx > 0) HorizontalDivider(color = colors.outlineVariant)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val (updated, newCaret) = WikiLinkAutocomplete.applySuggestion(
                                            field.text,
                                            wikiMatch,
                                            suggestion
                                        )
                                        apply(updated, newCaret)
                                    }
                                    .padding(horizontal = KapsulaDimens.space3, vertical = KapsulaDimens.space2)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Link,
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(KapsulaDimens.space2))
                                Text(
                                    text = suggestion,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurface,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
            val wikiTargetAtCaret = InlineMarkdown.wikiLinkAt(field.text, field.selection.start)
            if (wikiTargetAtCaret != null && onWikiLinkClick != null) {
                TextButton(
                    onClick = { onWikiLinkClick(wikiTargetAtCaret) },
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Link,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(KapsulaDimens.space1))
                    Text(
                        text = stringResource(R.string.wiki_link_open, wikiTargetAtCaret),
                        maxLines = 1
                    )
                }
            }
            val linkAtCaret = InlineMarkdown.linkAt(field.text, field.selection.start, linkDefs)
            if (linkAtCaret != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(KapsulaDimens.space2),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onLinkClick != null) {
                        TextButton(
                            onClick = { onLinkClick(InlineMarkdown.normalizeUrl(linkAtCaret.url)) }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Link,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(KapsulaDimens.space1))
                            Text(
                                text = stringResource(R.string.open_link_action),
                                maxLines = 1
                            )
                        }
                    }
                    TextButton(
                        onClick = { editingLink = linkAtCaret }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(KapsulaDimens.space1))
                        Text(
                            text = stringResource(R.string.edit_link_action),
                            maxLines = 1
                        )
                    }
                }
            }
        }
        editingLink?.let { match ->
            var linkTitleInput by remember(match) { mutableStateOf(match.title) }
            var linkUrlInput by remember(match) { mutableStateOf(match.url) }
            AlertDialog(
                onDismissRequest = { editingLink = null },
                title = { Text(stringResource(R.string.edit_link_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)) {
                        OutlinedTextField(
                            value = linkTitleInput,
                            onValueChange = { linkTitleInput = it },
                            label = { Text(stringResource(R.string.link_name_label)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = linkUrlInput,
                            onValueChange = { linkUrlInput = it },
                            label = { Text(stringResource(R.string.link_url_label)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = linkUrlInput.trim().isNotEmpty(),
                        onClick = {
                            val (updated, newCaret) = InlineMarkdown.replaceLink(
                                markdown = field.text,
                                match = match,
                                newTitle = linkTitleInput,
                                newUrl = linkUrlInput
                            )
                            apply(updated, newCaret)
                            onCaretChanged(newCaret)
                            editingLink = null
                        }
                    ) {
                        Text(stringResource(R.string.edit_link_confirm))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { editingLink = null }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            )
        }
        if (focused && enabled) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                InlineToolbarButton(Icons.Default.FormatBold, stringResource(R.string.fmt_bold)) {
                    wrapSelection("**", "**")
                }
                InlineToolbarButton(Icons.Default.FormatItalic, stringResource(R.string.fmt_italic)) {
                    wrapSelection("*", "*")
                }
                InlineToolbarButton(Icons.Default.FormatUnderlined, stringResource(R.string.fmt_underline)) {
                    wrapSelection("<u>", "</u>")
                }
                InlineToolbarButton(Icons.Default.FormatStrikethrough, stringResource(R.string.fmt_strikethrough)) {
                    wrapSelection("~~", "~~")
                }
                Spacer(Modifier.weight(1f))
                InlineToolbarButton(Icons.AutoMirrored.Filled.Redo, stringResource(R.string.done_editing)) {
                    focusManager.clearFocus()
                }
            }
        }
    }
}

@Composable
private fun InlineToolbarButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(KapsulaDimens.touchTarget)
            .semantics { contentDescription = description }
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun BlockTableEditor(
    blockUid: String,
    table: MdTable,
    locked: Boolean,
    onUpdate: (MdTable) -> Unit,
    onCellFocused: (Int, Int) -> Unit = { _, _ -> },
    registerCellFocusRequester: (String, FocusRequester?) -> Unit = { _, _ -> }
) {
    val colors = MaterialTheme.colorScheme
    val cols = table.columns.coerceAtLeast(1)
    val totalRows = table.rows.size + 1
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val textMeasurer = rememberTextMeasurer()
    val headerStyle = MaterialTheme.typography.bodyMedium.copy(
        fontWeight = FontWeight.SemiBold,
        color = colors.onSurface
    )
    val bodyStyle = MaterialTheme.typography.bodyMedium.copy(
        fontWeight = FontWeight.Normal,
        color = colors.onBackground
    )
    val minCharWidthPx = remember(textMeasurer, headerStyle) {
        textMeasurer.measure(
            text = "M",
            style = headerStyle,
            softWrap = false,
            maxLines = 1
        ).size.width.coerceAtLeast(1)
    }
    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.roundToPx() }
    val hPadPx = with(density) { TablePreviewDefaults.CellHorizontalPadding.roundToPx() }
    val borderPx = with(density) { TablePreviewDefaults.DividerThickness.roundToPx() }
    val edgeMarginPx = with(density) { TablePreviewDefaults.ScreenEdgeMargin.roundToPx() } + borderPx * 2

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val maxColWidthPx = computeMaxTableColumnWidthPx(
            containerMaxWidthPx = constraints.maxWidth,
            hasBoundedWidth = constraints.hasBoundedWidth,
            screenWidthPx = screenWidthPx,
            marginPx = edgeMarginPx
        )
        val colWidthsPx = remember(
            table,
            headerStyle,
            bodyStyle,
            minCharWidthPx,
            maxColWidthPx,
            hPadPx
        ) {
            val cellWidths = List(totalRows) { row ->
                val style = if (row == 0) headerStyle else bodyStyle
                List(cols) { col ->
                    val text = table.cell(row, col)
                    if (text.isEmpty()) 0
                    else textMeasurer.measure(
                        text = text,
                        style = style,
                        softWrap = false,
                        maxLines = 1
                    ).size.width
                }
            }
            computeTableColumnWidthsPx(
                columnCount = cols,
                cellTextWidthsPx = cellWidths,
                minCharWidthPx = minCharWidthPx,
                maxColumnWidthPx = maxColWidthPx,
                cellHorizontalPaddingTotalPx = hPadPx * 2
            )
        }
        val colWidthsDp = colWidthsPx.map { with(density) { it.toDp() } }
        val vPadPx = with(density) { TablePreviewDefaults.CellVerticalPadding.roundToPx() }
        val rowHeightsPx = remember(
            table,
            colWidthsPx,
            headerStyle,
            bodyStyle,
            vPadPx
        ) {
            List(totalRows) { row ->
                val style = if (row == 0) headerStyle else bodyStyle
                val maxTextHeightPx = (0 until cols).maxOf { col ->
                    val contentWidthPx = (colWidthsPx[col] - hPadPx * 2).coerceAtLeast(1)
                    val measuredText = table.cell(row, col).ifEmpty { " " }
                    textMeasurer.measure(
                        text = measuredText,
                        style = style,
                        softWrap = true,
                        constraints = Constraints(maxWidth = contentWidthPx)
                    ).size.height
                }
                maxTextHeightPx + vPadPx * 2
            }
        }
        val rowHeightsDp = rowHeightsPx.map { with(density) { it.toDp() } }
        val totalTableWidthDp = colWidthsDp.fold(0.dp) { acc, w -> acc + w } +
            TablePreviewDefaults.DividerThickness * (cols - 1).coerceAtLeast(0)

        Box(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
                .border(
                    TablePreviewDefaults.DividerThickness,
                    colors.outlineVariant,
                    RoundedCornerShape(KapsulaDimens.cornerSmall)
                )
                .testTag(TableTestTags.EDITOR_TABLE)
        ) {
            Column(modifier = Modifier.width(totalTableWidthDp)) {
                for (row in 0 until totalRows) {
                    if (row > 0) HorizontalDivider(color = colors.outline)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(rowHeightsDp[row])
                            .then(
                                if (row == 0) Modifier.background(colors.surfaceContainerHigh)
                                else Modifier
                            )
                    ) {
                        for (col in 0 until cols) {
                            val cellValue = table.cell(row, col)
                            val cellFocusKey = "table_${blockUid}_${row}_${col}"
                            val cellRequester = remember(cellFocusKey) { FocusRequester() }
                            DisposableEffect(cellFocusKey) {
                                registerCellFocusRequester(cellFocusKey, cellRequester)
                                onDispose { registerCellFocusRequester(cellFocusKey, null) }
                            }
                            Box(
                                modifier = Modifier
                                    .width(colWidthsDp[col])
                                    .fillMaxHeight()
                                    .then(
                                        if (row == 0) Modifier.background(colors.surfaceContainerHigh)
                                        else Modifier
                                    )
                                    .padding(
                                        horizontal = TablePreviewDefaults.CellHorizontalPadding,
                                        vertical = TablePreviewDefaults.CellVerticalPadding
                                    )
                                    .testTag(TableTestTags.editorCell(row, col))
                            ) {
                                BasicTextField(
                                    value = cellValue,
                                    onValueChange = { newValue ->
                                        if (!locked) onUpdate(table.withCell(row, col, newValue))
                                    },
                                    enabled = !locked,
                                    singleLine = false,
                                    textStyle = if (row == 0) headerStyle else bodyStyle,
                                    cursorBrush = SolidColor(colors.primary),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(cellRequester)
                                        .onFocusChanged { if (it.isFocused) onCellFocused(row, col) }
                                        .semantics {
                                            contentDescription = "Cell $row $col"
                                        }
                                )
                            }
                            if (col < cols - 1) VerticalTableCellDivider()
                        }
                    }
                }
            }
        }
    }
}

internal fun isBlockLocked(
    block: MdBlock,
    readOnly: Boolean,
    lockedBlockKeys: Set<String>
): Boolean = readOnly || MarkdownDocument.blockKey(block) in lockedBlockKeys

internal fun canDeleteBlock(
    blocks: List<MdBlock>,
    index: Int,
    readOnly: Boolean,
    lockedBlockKeys: Set<String>
): Boolean {
    val block = blocks.getOrNull(index) ?: return false
    return !isBlockLocked(block, readOnly, lockedBlockKeys)
}

internal fun deleteBlockIfUnlocked(
    blocks: List<MdBlock>,
    index: Int,
    readOnly: Boolean,
    lockedBlockKeys: Set<String>
): List<MdBlock> {
    if (!canDeleteBlock(blocks, index, readOnly, lockedBlockKeys)) return blocks
    return blocks.toMutableList().apply { removeAt(index) }
}

internal object EditorToolbarDefaults {
    val BarHorizontalPadding = 4.dp
    val BarVerticalPadding = 2.dp
    val ButtonWidth = 44.dp
    val ButtonHeight = 36.dp
    val IconSize = 19.dp
}

@Composable
private fun InsertBlockBar(
    enabled: Boolean,
    canUndo: Boolean,
    onUndo: () -> Unit,
    onInsertLink: () -> Unit,
    onInsert: (MdBlock) -> Unit,
    isCursorInTable: Boolean,
    canRemoveTableRow: Boolean,
    canRemoveTableColumn: Boolean,
    onInsertTable: () -> Unit,
    onAddTableColumnRight: () -> Unit,
    onRemoveTableColumn: () -> Unit,
    onRemoveTableRow: () -> Unit,
    onAddTableRowBelow: () -> Unit,
    onPickImage: () -> Unit,
    onTakePhoto: () -> Unit,
    onRecordAudio: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    if (!enabled) return
    Surface(
        color = colors.surface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        // Static compact icon strip pinned flush above the keyboard.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = EditorToolbarDefaults.BarHorizontalPadding,
                    vertical = EditorToolbarDefaults.BarVerticalPadding
                )
                .semantics { contentDescription = "Add block bar" },
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            InsertIconButton(
                icon = Icons.AutoMirrored.Filled.Undo,
                label = stringResource(R.string.undo),
                enabled = canUndo,
                onClick = onUndo
            )
            ListMenuButton(
                onInsert = onInsert
            )
            InsertIconButton(
                icon = Icons.Default.FormatQuote,
                label = stringResource(R.string.style_quote),
                onClick = { onInsert(MdBlock(BlockKind.QUOTE)) }
            )
            InsertIconButton(
                icon = Icons.Default.Code,
                label = stringResource(R.string.style_code),
                onClick = { onInsert(MdBlock(BlockKind.CODE)) }
            )
            InsertIconButton(
                icon = Icons.Default.Link,
                label = stringResource(R.string.fmt_insert_link),
                onClick = onInsertLink
            )
            TableMenuButton(
                isCursorInTable = isCursorInTable,
                canRemoveRow = canRemoveTableRow,
                canRemoveColumn = canRemoveTableColumn,
                onInsertTable = onInsertTable,
                onAddColumnRight = onAddTableColumnRight,
                onRemoveCurrentColumn = onRemoveTableColumn,
                onRemoveCurrentRow = onRemoveTableRow,
                onAddRowBelow = onAddTableRowBelow
            )
            AttachMenuButton(
                onPickImage = onPickImage,
                onRecordAudio = onRecordAudio,
                onTakePhoto = onTakePhoto
            )
        }
    }
}

@Composable
private fun rememberUpwardPopupPositionProvider(): androidx.compose.ui.window.PopupPositionProvider {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val yOffsetPx = with(density) { 4.dp.roundToPx() }
    return remember(yOffsetPx) {
        object : androidx.compose.ui.window.PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: androidx.compose.ui.unit.IntRect,
                windowSize: androidx.compose.ui.unit.IntSize,
                layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                popupContentSize: androidx.compose.ui.unit.IntSize
            ): androidx.compose.ui.unit.IntOffset {
                val x = (anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2)
                    .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                val y = (anchorBounds.top - popupContentSize.height - yOffsetPx).coerceAtLeast(0)
                return androidx.compose.ui.unit.IntOffset(x, y)
            }
        }
    }
}

/**
 * Unified lists button (numbered icon) that expands upward as a vertical column of
 * icon-only buttons: numbered list, bullet list, and checklist.
 */
@Composable
private fun ListMenuButton(
    onInsert: (MdBlock) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val popupPositionProvider = rememberUpwardPopupPositionProvider()
    Box {
        InsertIconButton(
            icon = Icons.Default.FormatListNumbered,
            label = stringResource(R.string.fmt_lists),
            onClick = { expanded = !expanded }
        )
        if (expanded) {
            androidx.compose.ui.window.Popup(
                popupPositionProvider = popupPositionProvider,
                onDismissRequest = { expanded = false }
            ) {
                Surface(
                    shape = RoundedCornerShape(KapsulaDimens.cornerMedium),
                    color = colors.surfaceContainerHigh,
                    tonalElevation = 4.dp,
                    shadowElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier
                            .padding(vertical = KapsulaDimens.space1, horizontal = KapsulaDimens.space1)
                            .semantics { contentDescription = "List options" },
                        verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space1),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        InsertIconButton(
                            icon = Icons.Default.FormatListNumbered,
                            label = stringResource(R.string.fmt_numbered_list),
                            onClick = {
                                expanded = false
                                onInsert(MdBlock(BlockKind.NUMBERED, number = 1, items = listOf(MdListItem())))
                            }
                        )
                        InsertIconButton(
                            icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                            label = stringResource(R.string.fmt_bullet_list),
                            onClick = {
                                expanded = false
                                onInsert(MdBlock(BlockKind.BULLET, items = listOf(MdListItem())))
                            }
                        )
                        InsertIconButton(
                            icon = Icons.Default.CheckBox,
                            label = stringResource(R.string.style_checklist),
                            onClick = {
                                expanded = false
                                onInsert(MdBlock(BlockKind.CHECKLIST, items = listOf(MdListItem())))
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Paperclip icon that expands upward as a vertical column of icon-only buttons
 * (image, audio, photo) with no text labels.
 */
@Composable
private fun AttachMenuButton(
    onPickImage: () -> Unit,
    onRecordAudio: () -> Unit,
    onTakePhoto: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val popupPositionProvider = rememberUpwardPopupPositionProvider()
    Box {
        InsertIconButton(
            icon = Icons.Default.AttachFile,
            label = stringResource(R.string.fmt_add_attachment),
            onClick = { expanded = !expanded }
        )
        if (expanded) {
            androidx.compose.ui.window.Popup(
                popupPositionProvider = popupPositionProvider,
                onDismissRequest = { expanded = false }
            ) {
                Surface(
                    shape = RoundedCornerShape(KapsulaDimens.cornerMedium),
                    color = colors.surfaceContainerHigh,
                    tonalElevation = 4.dp,
                    shadowElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier
                            .padding(vertical = KapsulaDimens.space1, horizontal = KapsulaDimens.space1)
                            .semantics { contentDescription = "Attachment options" },
                        verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space1),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        InsertIconButton(
                            icon = Icons.Default.Image,
                            label = stringResource(R.string.fmt_add_image),
                            onClick = {
                                expanded = false
                                onPickImage()
                            }
                        )
                        InsertIconButton(
                            icon = Icons.Default.Mic,
                            label = stringResource(R.string.fmt_audio),
                            onClick = {
                                expanded = false
                                onRecordAudio()
                            }
                        )
                        InsertIconButton(
                            icon = Icons.Default.CameraAlt,
                            label = stringResource(R.string.fmt_take_photo),
                            onClick = {
                                expanded = false
                                onTakePhoto()
                            }
                        )
                    }
                }
            }
        }
    }
}

/** Compact icon-only toolbar button. */
@Composable
private fun InsertIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
        color = Color.Transparent,
        modifier = modifier
            .size(width = EditorToolbarDefaults.ButtonWidth, height = EditorToolbarDefaults.ButtonHeight)
            .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (enabled) colors.onSurfaceVariant else colors.onSurfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier.size(EditorToolbarDefaults.IconSize)
            )
        }
    }
}

private enum class TableOpIconKind {
    ADD_COLUMN_RIGHT,
    REMOVE_COLUMN,
    REMOVE_ROW,
    ADD_ROW_BELOW
}

@Composable
private fun TableOpIconButton(
    kind: TableOpIconKind,
    label: String,
    enabled: Boolean = true,
    testTag: String,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val tint = if (enabled) colors.onSurfaceVariant else colors.onSurfaceVariant.copy(alpha = 0.35f)
    Surface(
        shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
        color = Color.Transparent,
        modifier = Modifier
            .size(width = EditorToolbarDefaults.ButtonWidth, height = EditorToolbarDefaults.ButtonHeight)
            .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag)
            .semantics { contentDescription = label }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.size(EditorToolbarDefaults.IconSize)) {
                val w = size.width
                val h = size.height
                val stroke = Stroke(
                    width = 1.6.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
                val corner = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                when (kind) {
                    TableOpIconKind.ADD_COLUMN_RIGHT,
                    TableOpIconKind.REMOVE_COLUMN -> {
                        // Vertical rectangle on the left representing a column.
                        drawRoundRect(
                            color = tint,
                            topLeft = Offset(w * 0.12f, h * 0.12f),
                            size = Size(w * 0.36f, h * 0.76f),
                            cornerRadius = corner,
                            style = stroke
                        )
                        val cx = w * 0.74f
                        val cy = h * 0.50f
                        val r = w * 0.16f
                        if (kind == TableOpIconKind.ADD_COLUMN_RIGHT) {
                            drawLine(tint, Offset(cx - r, cy), Offset(cx + r, cy), strokeWidth = stroke.width, cap = StrokeCap.Round)
                            drawLine(tint, Offset(cx, cy - r), Offset(cx, cy + r), strokeWidth = stroke.width, cap = StrokeCap.Round)
                        } else {
                            drawLine(tint, Offset(cx - r, cy - r), Offset(cx + r, cy + r), strokeWidth = stroke.width, cap = StrokeCap.Round)
                            drawLine(tint, Offset(cx + r, cy - r), Offset(cx - r, cy + r), strokeWidth = stroke.width, cap = StrokeCap.Round)
                        }
                    }
                    TableOpIconKind.REMOVE_ROW,
                    TableOpIconKind.ADD_ROW_BELOW -> {
                        // Horizontal rectangle on top representing a row.
                        drawRoundRect(
                            color = tint,
                            topLeft = Offset(w * 0.12f, h * 0.12f),
                            size = Size(w * 0.76f, h * 0.36f),
                            cornerRadius = corner,
                            style = stroke
                        )
                        val cx = w * 0.50f
                        val cy = h * 0.74f
                        val r = w * 0.16f
                        if (kind == TableOpIconKind.ADD_ROW_BELOW) {
                            drawLine(tint, Offset(cx - r, cy), Offset(cx + r, cy), strokeWidth = stroke.width, cap = StrokeCap.Round)
                            drawLine(tint, Offset(cx, cy - r), Offset(cx, cy + r), strokeWidth = stroke.width, cap = StrokeCap.Round)
                        } else {
                            drawLine(tint, Offset(cx - r, cy - r), Offset(cx + r, cy + r), strokeWidth = stroke.width, cap = StrokeCap.Round)
                            drawLine(tint, Offset(cx + r, cy - r), Offset(cx - r, cy + r), strokeWidth = stroke.width, cap = StrokeCap.Round)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Table icon with a contextual upward popup:
 * - When the cursor is outside a table, shows only "Insert table".
 * - When the cursor is inside a table, shows icon buttons for adding/removing
 *   columns and rows relative to the focused cell.
 */
@Composable
private fun TableMenuButton(
    isCursorInTable: Boolean,
    canRemoveRow: Boolean,
    canRemoveColumn: Boolean,
    onInsertTable: () -> Unit,
    onAddColumnRight: () -> Unit,
    onRemoveCurrentColumn: () -> Unit,
    onRemoveCurrentRow: () -> Unit,
    onAddRowBelow: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val popupPositionProvider = rememberUpwardPopupPositionProvider()
    Box {
        InsertIconButton(
            icon = Icons.Default.TableChart,
            label = stringResource(R.string.fmt_table),
            onClick = { expanded = !expanded }
        )
        if (expanded) {
            androidx.compose.ui.window.Popup(
                popupPositionProvider = popupPositionProvider,
                onDismissRequest = { expanded = false }
            ) {
                Surface(
                    shape = RoundedCornerShape(KapsulaDimens.cornerMedium),
                    color = colors.surfaceContainerHigh,
                    tonalElevation = 4.dp,
                    shadowElevation = 6.dp
                ) {
                    if (!isCursorInTable) {
                        Row(
                            modifier = Modifier
                                .clickable {
                                    expanded = false
                                    onInsertTable()
                                }
                                .padding(horizontal = KapsulaDimens.space3, vertical = KapsulaDimens.space2)
                                .testTag(TableTestTags.ACTION_INSERT_TABLE)
                                .semantics { contentDescription = TableTestTags.TABLE_OPTIONS_POPUP },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
                        ) {
                            Icon(
                                Icons.Default.TableChart,
                                contentDescription = null,
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(EditorToolbarDefaults.IconSize)
                            )
                            Text(
                                text = stringResource(R.string.fmt_table),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurface
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .padding(vertical = KapsulaDimens.space1, horizontal = KapsulaDimens.space1)
                                .semantics { contentDescription = TableTestTags.TABLE_OPTIONS_POPUP },
                            verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space1),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            TableOpIconButton(
                                kind = TableOpIconKind.ADD_COLUMN_RIGHT,
                                label = stringResource(R.string.fmt_add_column),
                                testTag = TableTestTags.ACTION_ADD_COLUMN,
                                onClick = {
                                    expanded = false
                                    onAddColumnRight()
                                }
                            )
                            TableOpIconButton(
                                kind = TableOpIconKind.REMOVE_COLUMN,
                                label = stringResource(R.string.fmt_remove_column),
                                enabled = canRemoveColumn,
                                testTag = TableTestTags.ACTION_REMOVE_COLUMN,
                                onClick = {
                                    expanded = false
                                    onRemoveCurrentColumn()
                                }
                            )
                            TableOpIconButton(
                                kind = TableOpIconKind.REMOVE_ROW,
                                label = stringResource(R.string.fmt_remove_row),
                                enabled = canRemoveRow,
                                testTag = TableTestTags.ACTION_REMOVE_ROW,
                                onClick = {
                                    expanded = false
                                    onRemoveCurrentRow()
                                }
                            )
                            TableOpIconButton(
                                kind = TableOpIconKind.ADD_ROW_BELOW,
                                label = stringResource(R.string.fmt_add_row),
                                testTag = TableTestTags.ACTION_ADD_ROW,
                                onClick = {
                                    expanded = false
                                    onAddRowBelow()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun resolveDisplayName(resolver: android.content.ContentResolver, uri: Uri): String? {
    return runCatching {
        resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else null
        }
    }.getOrNull()
}

/** Formats used by inline toolbar shortcuts; kept for future contextual actions. */
@Composable
internal fun InlineToolbarRow(
    onBold: () -> Unit,
    onItalic: () -> Unit,
    onUnderline: () -> Unit,
    onStrike: () -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(KapsulaDimens.space1)) {
        ToolbarIconButton(Icons.Default.FormatBold, stringResource(R.string.fmt_bold), onBold)
        ToolbarIconButton(Icons.Default.FormatItalic, stringResource(R.string.fmt_italic), onItalic)
        ToolbarIconButton(Icons.Default.FormatUnderlined, stringResource(R.string.fmt_underline), onUnderline)
        ToolbarIconButton(Icons.Default.FormatStrikethrough, stringResource(R.string.fmt_strikethrough), onStrike)
    }
}

@Composable
private fun ToolbarIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(KapsulaDimens.touchTarget)
            .semantics { contentDescription = description }
    ) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(20.dp))
    }
}

@Composable
internal fun AudioRecorderDialog(
    recording: Boolean,
    paused: Boolean,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onCancel: () -> Unit,
    amplitudeProvider: () -> Int = { 0 }
) {
    // Sample loudness every 100ms while recording and not paused; the meter shows the last 5s.
    var levels by remember { mutableStateOf<List<Float>>(emptyList()) }
    LaunchedEffect(recording, paused) {
        if (!recording || paused) return@LaunchedEffect
        while (true) {
            levels = levels + normalizeAmplitude(amplitudeProvider())
            delay(100L)
        }
    }
    AlertDialog(
        onDismissRequest = { onCancel() },
        title = { Text(stringResource(R.string.audio_recording_title)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
                ) {
                    Icon(
                        Icons.Default.Mic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = if (recording && paused) {
                            "${stringResource(R.string.audio_recording_title)} (${stringResource(R.string.audio_pause)})"
                        } else {
                            stringResource(R.string.audio_recording_title)
                        },
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
                Spacer(Modifier.height(KapsulaDimens.space3))
                // Live loudness meter (last 5 seconds of recording).
                LevelMeter(levels = levels)
                Spacer(Modifier.height(KapsulaDimens.space1))
                Text(
                    text = formatAudioDuration(levels.size * 100L),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)) {
                val actionLabel = when {
                    !recording -> stringResource(R.string.audio_start)
                    paused -> stringResource(R.string.audio_resume)
                    else -> stringResource(R.string.audio_pause)
                }
                val actionIcon = if (recording && !paused) Icons.Default.Pause else Icons.Default.PlayArrow
                val actionClick = when {
                    !recording -> onStart
                    paused -> onResume
                    else -> onPause
                }
                TextButton(onClick = actionClick) {
                    Icon(
                        actionIcon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(actionLabel)
                }
                TextButton(
                    onClick = { if (recording) onStop() },
                    enabled = recording
                ) {
                    Text(stringResource(R.string.audio_stop))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { onCancel() }) {
                Text(stringResource(R.string.audio_cancel))
            }
        }
    )
}
