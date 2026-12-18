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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.kapsula.R
import app.kapsula.data.DebouncedAutosaver
import app.kapsula.data.repo.AttachmentItem
import app.kapsula.data.repo.BackupItem
import app.kapsula.data.repo.NoteItem
import app.kapsula.data.repo.VaultRepository
import app.kapsula.export.ImportExportManager
import app.kapsula.export.SafeFileSaver
import app.kapsula.export.StreamingSafWriter
import app.kapsula.security.SecureSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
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
    startInEdit: Boolean = false,
    initialScrollIndex: Int = 0,
    onScrollIndexChanged: (Int) -> Unit = {}
) {
    SecureWindowEffect()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var note by remember { mutableStateOf<NoteItem?>(null) }
    var title by remember { mutableStateOf("") }
    var blocks by remember { mutableStateOf<List<MdBlock>>(emptyList()) }
    var sourceText by remember { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf(if (startInEdit) EditorMode.EDIT else EditorMode.PREVIEW) }
    var showSource by rememberSaveable { mutableStateOf(false) }
    var documentEpoch by remember { mutableIntStateOf(0) }
    var readOnly by remember { mutableStateOf(false) }
    var lockedBlockKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var activeBlockIndex by remember { mutableIntStateOf(-1) }

    var showMenu by remember { mutableStateOf(false) }
    var showProperties by remember { mutableStateOf(false) }
    var backups by remember { mutableStateOf<List<BackupItem>>(emptyList()) }
    var selectedBackup by remember { mutableStateOf<BackupItem?>(null) }

    var attachments by remember { mutableStateOf<List<AttachmentItem>>(emptyList()) }
    val decodedBitmaps = remember { mutableStateMapOf<String, ImageBitmap>() }
    var viewerAttachments by remember { mutableStateOf<List<AttachmentItem>?>(null) }
    var viewerInitialId by remember { mutableStateOf<String?>(null) }
    var pendingPhotoPath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingExportNote by remember { mutableStateOf<NoteItem?>(null) }
    var showAudioRecorder by remember { mutableStateOf(false) }
    var recordingActive by remember { mutableStateOf(false) }
    val audioRecorder = remember { AudioRecorder(context) }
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
        val m = markdown ?: MarkdownDocument.serialize(blocks)
        scope.launch {
            repo.updateNote(noteId, titleHolder[0], m)?.let { note = it }
        }
    }

    fun scheduleSave() {
        titleHolder[0] = title
        saver.schedule(MarkdownDocument.serialize(blocks))
    }

    fun onTitleChanged(value: String) {
        title = value
        titleHolder[0] = value
        saver.schedule(sourceText.ifEmpty { MarkdownDocument.serialize(blocks) })
    }

    fun onBlocksChanged(updated: List<MdBlock>) {
        val normalized = MarkdownDocument.ensureTextBlocks(updated)
        blocks = normalized
        sourceText = MarkdownDocument.serialize(normalized)
        titleHolder[0] = title
        saver.schedule(sourceText)
    }

    fun onSourceChanged(value: String) {
        sourceText = value
        blocks = MarkdownDocument.ensureTextBlocks(MarkdownDocument.parse(value))
        titleHolder[0] = title
        saver.schedule(value)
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

    LaunchedEffect(noteId) {
        val loaded = repo.getNote(noteId)
        note = loaded
        if (loaded != null) {
            title = loaded.title
            titleHolder[0] = loaded.title
            readOnly = loaded.readOnly
            var parsed = MarkdownDocument.parse(loaded.content)
            // Empty notes stay empty on disk: an empty paragraph serializes to "".
            // The in-editor placeholder block only gives the user a cursor to type into.
            if (parsed.isEmpty() && (startInEdit || loaded.content.isEmpty())) {
                parsed = listOf(MdBlock(kind = BlockKind.PARAGRAPH, text = ""))
            }
            blocks = MarkdownDocument.ensureTextBlocks(parsed)
            sourceText = loaded.content
            lockedBlockKeys = repo.getBlockLockKeys(noteId)
            documentEpoch += 1
        }
        reloadAttachments()
    }

    // Force flush on leaving the screen or backgrounding the app.
    DisposableEffect(noteId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                scope.launch { saver.flush() }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            audioRecorder.cancel()
            scope.launch { saver.flush() }
        }
    }

    // Migrate legacy attachment tags into block model on first edit.
    val currentMarkdown = MarkdownDocument.serialize(blocks)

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

    fun updateBlock(index: Int, transform: (MdBlock) -> MdBlock) {
        if (index !in blocks.indices) return
        val updated = blocks.toMutableList()
        updated[index] = transform(updated[index])
        onBlocksChanged(updated)
    }

    fun deleteBlock(index: Int) {
        if (index !in blocks.indices) return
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
                    Toast.makeText(context, context.getString(R.string.audio_attached), Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        context.getString(R.string.audio_attach_failed, err.message ?: ""),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    fun cancelRecording() {
        audioRecorder.cancel()
        recordingActive = false
        showAudioRecorder = false
    }

    fun attachImageBytes(rawBytes: ByteArray, fileName: String, mimeType: String) {
        scope.launch {
            runCatching {
                repo.addImageAttachment(noteId, rawBytes, fileName, mimeType)
            }.onSuccess { att ->
                insertAttachmentTag(att)
                reloadAttachments()
                Toast.makeText(context, context.getString(R.string.image_attached), Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(
                    context,
                    context.getString(R.string.image_attach_failed, err.message ?: ""),
                    Toast.LENGTH_LONG
                ).show()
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
                    Toast.makeText(
                        context,
                        context.getString(R.string.image_attach_failed, err.message ?: ""),
                        Toast.LENGTH_LONG
                    ).show()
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
                Toast.makeText(
                    context,
                    context.getString(R.string.image_attach_failed, err.message ?: ""),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    val exportNoteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        SecureSession.endHandoff()
        val pending = pendingExportNote
        pendingExportNote = null
        if (uri == null) {
            pending?.let { performFallbackNoteExport(context, it) }
            return@rememberLauncherForActivityResult
        }
        if (pending != null) {
            scope.launch {
                importExport.exportNoteToUri(pending, uri)
                    .onSuccess {
                        Toast.makeText(context, context.getString(R.string.note_exported), Toast.LENGTH_SHORT).show()
                    }
                    .onFailure {
                        performFallbackNoteExport(context, pending)
                    }
            }
        }
    }

    fun exportNote() {
        val currentTitle = title.ifBlank { context.getString(R.string.untitled) }
        val markdownNow = if (showSource) sourceText else MarkdownDocument.serialize(blocks)
        val current = (note ?: NoteItem(noteId, null, currentTitle, markdownNow, 0, 0, 1))
            .copy(title = currentTitle, content = markdownNow)
        val safe = currentTitle.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "note" }
        pendingExportNote = current
        SecureSession.beginHandoff()
        runCatching { exportNoteLauncher.launch("$safe.md") }
            .onFailure {
                SecureSession.endHandoff()
                performFallbackNoteExport(context, current)
            }
    }

    fun saveAndExit() {
        scope.launch {
            val markdown = if (showSource) sourceText else MarkdownDocument.serialize(blocks)
            saver.flush()
            val loaded = note
            if (loaded == null || loaded.title != title || loaded.content != markdown) {
                if (loaded != null) runCatching { repo.createBackupSnapshotIfNeeded(noteId) }
                repo.updateNote(noteId, title, markdown)
            }
            onBack()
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
                                        blocks = MarkdownDocument.parse(sourceText)
                                    } else {
                                        onSourceChanged(MarkdownDocument.serialize(blocks))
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
                            text = { Text(stringResource(R.string.export_note_md)) },
                            leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                exportNote()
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
                        bitmaps = decodedBitmaps,
                        attachments = attachments,
                        onImageClick = { id ->
                            viewerAttachments = attachments
                            viewerInitialId = id
                        },
                        onLinkClick = { url ->
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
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
                        readOnly = readOnly,
                        lockedBlockKeys = lockedBlockKeys,
                        bitmaps = decodedBitmaps,
                        onUpdateBlock = { index, transform -> updateBlock(index, transform) },
                        onDeleteBlock = { index -> deleteBlock(index) },
                        onToggleBlockLock = { index -> toggleBlockLock(index) },
                        onOpenBlockMenu = { index -> activeBlockIndex = index },
                        onBlocksChanged = { onBlocksChanged(it) },
                        onInsertTable = {
                            insertBlock(
                                MdBlock(
                                    kind = BlockKind.TABLE,
                                    table = MdTable(
                                        listOf(tableCol1, tableCol2),
                                        listOf(listOf(tableCell1, tableCell2))
                                    )
                                )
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
                            viewerAttachments = attachments
                            viewerInitialId = id
                        },
                        onOpenAudio = { id ->
                            viewerAttachments = attachments
                            viewerInitialId = id
                        },
                        onDeleteAttachment = { att ->
                            scope.launch {
                                repo.deleteAttachment(att.id)
                                decodedBitmaps.remove(att.id)
                                val cleaned = blocks.filterNot {
                                    it.kind == BlockKind.IMAGE && it.imageId == att.id
                                }
                                onBlocksChanged(cleaned)
                                reloadAttachments()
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
            recorder = audioRecorder,
            recording = recordingActive,
            onStart = {
                runCatching {
                    audioRecorder.start()
                    recordingActive = true
                }.onFailure { err ->
                    recordingActive = false
                    showAudioRecorder = false
                    Toast.makeText(
                        context,
                        context.getString(R.string.audio_attach_failed, err.message ?: ""),
                        Toast.LENGTH_LONG
                    ).show()
                }
            },
            onStop = { stopRecordingAndAttach() },
            onCancel = { cancelRecording() }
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
                        repo.restoreBackup(noteId, backup.id)?.let { restored ->
                            note = restored
                            title = restored.title
                            titleHolder[0] = restored.title
                            blocks = MarkdownDocument.parse(restored.content)
                            sourceText = restored.content
                            readOnly = restored.readOnly
                            lockedBlockKeys = repo.getBlockLockKeys(noteId)
                            documentEpoch += 1
                            Toast.makeText(
                                context,
                                context.getString(R.string.backup_applied),
                                Toast.LENGTH_SHORT
                            ).show()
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

@Composable
private fun PreviewContent(
    title: String,
    updatedLabel: String?,
    readOnly: Boolean,
    blocks: List<MdBlock>,
    bitmaps: Map<String, ImageBitmap>,
    attachments: List<AttachmentItem>,
    onImageClick: (String) -> Unit,
    onLinkClick: (String) -> Unit,
    repo: VaultRepository
) {
    val referencedIds = blocks.filter { it.kind == BlockKind.IMAGE || it.kind == BlockKind.AUDIO }
        .map { it.imageId }.toSet()
    val unreferenced = attachments.filter { it.id !in referencedIds }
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
        if (blocks.isEmpty()) {
            Text(
                text = stringResource(R.string.empty_note_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            MarkdownBlocksView(
                blocks = blocks,
                bitmaps = bitmaps,
                attachments = attachments,
                onImageClick = onImageClick,
                onLinkClick = onLinkClick,
                repo = repo
            )
        }
        if (unreferenced.isNotEmpty()) {
            Spacer(Modifier.height(KapsulaDimens.space3))
            Text(
                text = stringResource(R.string.attachments_label, unreferenced.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(KapsulaDimens.space2))
            unreferenced.forEach { att ->
                decodedBitmapImage(
                    bitmap = bitmaps[att.id],
                    contentDescription = att.fileName,
                    onClick = { onImageClick(att.id) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(KapsulaDimens.space2))
            }
        }
        Spacer(Modifier.height(96.dp))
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
private fun MarkdownBlocksView(
    blocks: List<MdBlock>,
    bitmaps: Map<String, ImageBitmap>,
    attachments: List<AttachmentItem>,
    onImageClick: (String) -> Unit,
    onLinkClick: (String) -> Unit,
    repo: VaultRepository
) {
    val linkColor = MaterialTheme.colorScheme.primary
    val codeBg = MaterialTheme.colorScheme.surfaceContainerHigh
    val colors = MaterialTheme.colorScheme
    val inlineCodeBg = colors.surfaceContainerHigh

    Column(verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)) {
        blocks.forEach { block ->
            when (block.kind) {
                BlockKind.HEADING_1 -> Text(
                    text = InlineMarkdown.render(block.text, linkColor, inlineCodeBg, onLinkClick),
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.onBackground,
                    modifier = Modifier.padding(top = KapsulaDimens.space2)
                )
                BlockKind.HEADING_2 -> Text(
                    text = InlineMarkdown.render(block.text, linkColor, inlineCodeBg, onLinkClick),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onBackground,
                    modifier = Modifier.padding(top = KapsulaDimens.space2)
                )
                BlockKind.HEADING_3 -> Text(
                    text = InlineMarkdown.render(block.text, linkColor, inlineCodeBg, onLinkClick),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onBackground
                )
                BlockKind.PARAGRAPH -> Text(
                    text = InlineMarkdown.render(block.text, linkColor, inlineCodeBg, onLinkClick),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onBackground
                )
                BlockKind.BULLET -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    block.listItems().forEach { item ->
                        Row {
                            Box(modifier = Modifier.width(20.dp).padding(top = 10.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(5.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(colors.onSurfaceVariant)
                                )
                            }
                            Text(
                                text = InlineMarkdown.render(item.text, linkColor, inlineCodeBg, onLinkClick),
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onBackground,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                BlockKind.NUMBERED -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    block.listItems().forEachIndexed { idx, item ->
                        Row {
                            Text(
                                text = "${block.number + idx}.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.width(24.dp)
                            )
                            Text(
                                text = InlineMarkdown.render(item.text, linkColor, inlineCodeBg, onLinkClick),
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onBackground,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                BlockKind.CHECKLIST -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    block.listItems().forEach { item ->
                        Row(verticalAlignment = Alignment.Top) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 4.dp)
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
                            Spacer(Modifier.width(KapsulaDimens.space2))
                            Text(
                                text = InlineMarkdown.render(item.text, linkColor, inlineCodeBg, onLinkClick),
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    textDecoration = if (item.checked) TextDecoration.LineThrough else null
                                ),
                                color = if (item.checked) colors.onSurfaceVariant else colors.onBackground,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                BlockKind.QUOTE -> Row(modifier = Modifier.padding(vertical = KapsulaDimens.space1)) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .heightIn(min = 24.dp)
                            .background(colors.outline, RoundedCornerShape(2.dp))
                    )
                    Spacer(Modifier.width(KapsulaDimens.space3))
                    Text(
                        text = InlineMarkdown.render(block.text, linkColor, inlineCodeBg, onLinkClick),
                        style = MaterialTheme.typography.bodyLarge.copy(fontStyle = FontStyle.Italic),
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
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
                BlockKind.TABLE -> BlockTablePreview(block.table, linkColor, inlineCodeBg, onLinkClick)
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
    onLinkClick: (String) -> Unit
) {
    val t = table ?: return
    val colors = MaterialTheme.colorScheme
    // widthIn cells plus 1dp dividers; intrinsic width ends exactly after the last column.
    Box(
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
            .border(1.dp, colors.outlineVariant, RoundedCornerShape(KapsulaDimens.cornerSmall))
    ) {
        Column {
            Row(modifier = Modifier.background(colors.surfaceContainerHigh)) {
                t.header.forEachIndexed { col, cell ->
                    Text(
                        text = InlineMarkdown.render(cell, linkColor, inlineCodeBg, onLinkClick),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        modifier = Modifier
                            .widthIn(min = 120.dp)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                    if (col < t.columns - 1) VerticalCellDivider()
                }
            }
            t.rows.forEach { row ->
                HorizontalDivider(color = colors.outline)
                Row {
                    row.forEachIndexed { col, cell ->
                        Text(
                            text = InlineMarkdown.render(cell, linkColor, inlineCodeBg, onLinkClick),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onBackground,
                            modifier = Modifier
                                .widthIn(min = 120.dp)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                        if (col < row.lastIndex) VerticalCellDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun VerticalCellDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .fillMaxHeight()
            .heightIn(min = 44.dp)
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
    readOnly: Boolean,
    lockedBlockKeys: Set<String>,
    bitmaps: Map<String, ImageBitmap>,
    onUpdateBlock: (Int, (MdBlock) -> MdBlock) -> Unit,
    onDeleteBlock: (Int) -> Unit,
    onToggleBlockLock: (Int) -> Unit,
    onOpenBlockMenu: (Int) -> Unit,
    onBlocksChanged: (List<MdBlock>) -> Unit,
    onInsertTable: () -> Unit,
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
    var focusedCaretOffset by remember { mutableStateOf<Int?>(null) }
    // Focus requesters keyed by list item id (or block uid for non-list blocks).
    val fieldFocusRequesters = remember { mutableStateMapOf<String, FocusRequester>() }
    var pendingFocusKey by remember { mutableStateOf<String?>(null) }
    var pendingFocusBlockIndex by remember { mutableStateOf<Int?>(null) }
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
                textStyle = MaterialTheme.typography.headlineMedium.copy(
                    color = if (readOnly) colors.onSurfaceVariant else colors.onBackground
                ),
                cursorBrush = SolidColor(colors.primary),
                modifier = Modifier
                    .fillMaxWidth()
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
                val locked = readOnly || MarkdownDocument.blockKey(block) in lockedBlockKeys
                BlockEditorItem(
                    block = block,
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
                    onDelete = { onDeleteBlock(index) },
                    onConvert = { newKind ->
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
                            BlockKind.HEADING_1 -> block.copy(kind = newKind, text = itemsText, items = emptyList())
                            BlockKind.HEADING_2 -> block.copy(kind = newKind, text = itemsText, items = emptyList())
                            BlockKind.HEADING_3 -> block.copy(kind = newKind, text = itemsText, items = emptyList())
                            BlockKind.PARAGRAPH -> MdBlock(BlockKind.PARAGRAPH, text = itemsText)
                            BlockKind.BULLET -> MdBlock(BlockKind.BULLET).withListItems(convertedListItems)
                            BlockKind.NUMBERED -> MdBlock(BlockKind.NUMBERED, number = 1).withListItems(convertedListItems)
                            BlockKind.CHECKLIST -> MdBlock(BlockKind.CHECKLIST).withListItems(convertedListItems)
                            BlockKind.QUOTE -> MdBlock(BlockKind.QUOTE, text = itemsText)
                            BlockKind.CODE -> MdBlock(BlockKind.CODE, code = itemsText)
                            else -> block
                        }
                        onUpdateBlock(index) { converted }
                    },
                    onUpdate = { transform -> onUpdateBlock(index, transform) },
                    onOpenImage = onOpenImage,
                    onOpenAudio = onOpenAudio,
                    onFocused = {
                        focusedIndex = index
                        onFocusedBlockChange(index)
                    },
                    onCaretChanged = { offset ->
                        focusedIndex = index
                        focusedCaretOffset = offset
                        onFocusedBlockChange(index)
                    },
                    registerFocusKey = { focusKey, requester ->
                        if (requester == null) fieldFocusRequesters.remove(focusKey)
                        else fieldFocusRequesters[focusKey] = requester
                    },
                    onEnterSplitItem = { itemIndex, newText ->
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
                    onBackspaceEmptyItem = { itemIndex ->
                        val removed = MarkdownDocument.removeEmptyListItem(blocks, index, itemIndex)
                        if (removed != null) {
                            pendingFocusKey = removed.focusItemId
                            pendingFocusBlockIndex = index
                            onBlocksChanged(removed.blocks)
                            true
                        } else {
                            false
                        }
                    }
                )
            }
            item(key = "bottom_spacer_$epoch") {
                Spacer(Modifier.height(120.dp))
            }
        }

        // Persistent add-block panel, kept above the keyboard.
        InsertBlockBar(
            enabled = !readOnly,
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
                onBlocksChanged(result.blocks)
            },
            onInsertTable = onInsertTable,
            onPickImage = onPickImage,
            onTakePhoto = onTakePhoto,
            onRecordAudio = onRecordAudio
        )
    }
}

@Composable
private fun BlockEditorItem(
    block: MdBlock,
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
    onUpdate: ((MdBlock) -> MdBlock) -> Unit,
    onOpenImage: (String) -> Unit,
    onOpenAudio: (String) -> Unit,
    onFocused: () -> Unit,
    onCaretChanged: (Int) -> Unit = {},
    registerFocusKey: (String, FocusRequester?) -> Unit,
    onEnterSplitItem: (Int, String) -> Boolean,
    onBackspaceEmptyItem: (Int) -> Boolean
) {
    val colors = MaterialTheme.colorScheme
    val inlineCodeBg = colors.surfaceContainerHigh
    val linkColor = colors.primary
    val blockRequester = remember(block.uid) { FocusRequester() }

    Column(
        modifier = Modifier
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
                    BlockKind.HEADING_1 -> InlineFormattedField(
                        raw = block.text,
                        enabled = !locked,
                        textStyle = MaterialTheme.typography.headlineSmall.copy(color = colors.onBackground),
                        placeholder = stringResource(R.string.heading_placeholder),
                        onRawChange = { value -> onUpdate { it.copy(text = value) } },
                        onFocused = onFocused,
                        onCaretChanged = onCaretChanged,
                        fieldKey = block.uid,
                        focusRequester = blockRequester,
                        registerFocusRequester = { req -> registerFocusKey(block.uid, req) }
                    )
                    BlockKind.HEADING_2 -> InlineFormattedField(
                        raw = block.text,
                        enabled = !locked,
                        textStyle = MaterialTheme.typography.titleLarge.copy(color = colors.onBackground),
                        placeholder = stringResource(R.string.heading_placeholder),
                        onRawChange = { value -> onUpdate { it.copy(text = value) } },
                        onFocused = onFocused,
                        onCaretChanged = onCaretChanged,
                        fieldKey = block.uid,
                        focusRequester = blockRequester,
                        registerFocusRequester = { req -> registerFocusKey(block.uid, req) }
                    )
                    BlockKind.HEADING_3 -> InlineFormattedField(
                        raw = block.text,
                        enabled = !locked,
                        textStyle = MaterialTheme.typography.titleMedium.copy(color = colors.onBackground),
                        placeholder = stringResource(R.string.heading_placeholder),
                        onRawChange = { value -> onUpdate { it.copy(text = value) } },
                        onFocused = onFocused,
                        onCaretChanged = onCaretChanged,
                        fieldKey = block.uid,
                        focusRequester = blockRequester,
                        registerFocusRequester = { req -> registerFocusKey(block.uid, req) }
                    )
                    BlockKind.PARAGRAPH -> InlineFormattedField(
                        raw = block.text,
                        enabled = !locked,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onBackground),
                        placeholder = stringResource(R.string.paragraph_placeholder),
                        onRawChange = { value -> onUpdate { it.copy(text = value) } },
                        onFocused = onFocused,
                        onCaretChanged = onCaretChanged,
                        fieldKey = block.uid,
                        focusRequester = blockRequester,
                        registerFocusRequester = { req -> registerFocusKey(block.uid, req) }
                    )
                    BlockKind.BULLET -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val listItems = block.listItems()
                        listItems.forEachIndexed { itemIdx, item ->
                            key(item.id) {
                                val itemRequester = remember(item.id) { FocusRequester() }
                                Row(verticalAlignment = Alignment.Top) {
                                    Box(modifier = Modifier.width(20.dp).padding(top = 12.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .size(5.dp)
                                                .clip(RoundedCornerShape(50))
                                                .background(colors.onSurfaceVariant)
                                        )
                                    }
                                    InlineFormattedField(
                                        raw = item.text,
                                        enabled = !locked,
                                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onBackground),
                                        placeholder = stringResource(R.string.list_item_placeholder),
                                        onRawChange = { value ->
                                            onUpdate { cur ->
                                                val updated = cur.listItems().toMutableList()
                                                if (itemIdx in updated.indices) {
                                                    updated[itemIdx] = updated[itemIdx].copy(text = value)
                                                }
                                                cur.withListItems(updated)
                                            }
                                        },
                                        onFocused = onFocused,
                                        fieldKey = item.id,
                                        focusRequester = itemRequester,
                                        registerFocusRequester = { req -> registerFocusKey(item.id, req) },
                                        onEnterSplit = { nextText -> onEnterSplitItem(itemIdx, nextText) },
                                        onBackspaceEmpty = { onBackspaceEmptyItem(itemIdx) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                    BlockKind.NUMBERED -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val listItems = block.listItems()
                        listItems.forEachIndexed { itemIdx, item ->
                            key(item.id) {
                                val itemRequester = remember(item.id) { FocusRequester() }
                                Row(verticalAlignment = Alignment.Top) {
                                    Text(
                                        text = "${block.number + itemIdx}.",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = colors.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 4.dp).width(26.dp)
                                    )
                                    InlineFormattedField(
                                        raw = item.text,
                                        enabled = !locked,
                                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onBackground),
                                        placeholder = stringResource(R.string.list_item_placeholder),
                                        onRawChange = { value ->
                                            onUpdate { cur ->
                                                val updated = cur.listItems().toMutableList()
                                                if (itemIdx in updated.indices) {
                                                    updated[itemIdx] = updated[itemIdx].copy(text = value)
                                                }
                                                cur.withListItems(updated)
                                            }
                                        },
                                        onFocused = onFocused,
                                        fieldKey = item.id,
                                        focusRequester = itemRequester,
                                        registerFocusRequester = { req -> registerFocusKey(item.id, req) },
                                        onEnterSplit = { nextText -> onEnterSplitItem(itemIdx, nextText) },
                                        onBackspaceEmpty = { onBackspaceEmptyItem(itemIdx) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                    BlockKind.CHECKLIST -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val listItems = block.listItems()
                        listItems.forEachIndexed { itemIdx, item ->
                            key(item.id) {
                                val itemRequester = remember(item.id) { FocusRequester() }
                                Row(verticalAlignment = Alignment.Top) {
                                    CheckboxControl(
                                        checked = item.checked,
                                        enabled = !locked,
                                        compact = true,
                                        onCheckedChange = { value ->
                                            onUpdate { cur ->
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
                                        enabled = !locked,
                                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                                            color = colors.onBackground,
                                            textDecoration = if (item.checked) TextDecoration.LineThrough else null
                                        ),
                                        placeholder = stringResource(R.string.checklist_item_placeholder),
                                        onRawChange = { value ->
                                            onUpdate { cur ->
                                                val updated = cur.listItems().toMutableList()
                                                if (itemIdx in updated.indices) {
                                                    updated[itemIdx] = updated[itemIdx].copy(text = value)
                                                }
                                                cur.withListItems(updated)
                                            }
                                        },
                                        onFocused = onFocused,
                                        fieldKey = item.id,
                                        focusRequester = itemRequester,
                                        registerFocusRequester = { req -> registerFocusKey(item.id, req) },
                                        onEnterSplit = { nextText -> onEnterSplitItem(itemIdx, nextText) },
                                        onBackspaceEmpty = { onBackspaceEmptyItem(itemIdx) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                    BlockKind.QUOTE -> Row {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .heightIn(min = 32.dp)
                                .background(colors.outline, RoundedCornerShape(2.dp))
                        )
                        Spacer(Modifier.width(KapsulaDimens.space3))
                        InlineFormattedField(
                            raw = block.text,
                            enabled = !locked,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = colors.onSurfaceVariant,
                                fontStyle = FontStyle.Italic
                            ),
                            placeholder = stringResource(R.string.quote_placeholder),
                            onRawChange = { value -> onUpdate { it.copy(text = value) } },
                            onFocused = onFocused,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    BlockKind.CODE -> Surface(
                        color = colors.surfaceContainerLow,
                        shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        BasicTextField(
                            value = block.code,
                            onValueChange = { value -> if (!locked) onUpdate { it.copy(code = value) } },
                            enabled = !locked,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                color = colors.onSurface
                            ),
                            cursorBrush = SolidColor(colors.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(KapsulaDimens.space3)
                                .onFocusChanged { if (it.isFocused) onFocused() }
                                .semantics { contentDescription = "Code block" }
                        )
                    }
                    BlockKind.TABLE -> BlockTableEditor(
                        table = block.table ?: MdTable(listOf("", ""), emptyList()),
                        locked = locked,
                        onUpdate = { table -> onUpdate { it.copy(table = table) } },
                        onFocused = onFocused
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
                        onRename = { newName -> onUpdate { it.copy(imageAlt = newName) } },
                        modifier = Modifier.fillMaxWidth()
                    )
                    BlockKind.DIVIDER -> HorizontalDivider(
                        color = colors.outlineVariant,
                        modifier = Modifier.padding(vertical = KapsulaDimens.space2)
                    )
                }
            }
            // Block action menu (lock, convert, delete)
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
                        text = { Text(stringResource(R.string.style_heading_1)) },
                        onClick = { onMenuDismiss(); onConvert(BlockKind.HEADING_1) }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.style_heading_2)) },
                        onClick = { onMenuDismiss(); onConvert(BlockKind.HEADING_2) }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.style_paragraph)) },
                        onClick = { onMenuDismiss(); onConvert(BlockKind.PARAGRAPH) }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.style_quote)) },
                        onClick = { onMenuDismiss(); onConvert(BlockKind.QUOTE) }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.style_code)) },
                        onClick = { onMenuDismiss(); onConvert(BlockKind.CODE) }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.delete_block)) },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                        onClick = { onMenuDismiss(); onDelete() }
                    )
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
    onEnterSplit: ((String) -> Boolean)? = null,
    onBackspaceEmpty: (() -> Boolean)? = null
) {
    val colors = MaterialTheme.colorScheme
    val transformation = remember(colors.primary, colors.surfaceContainerHigh) {
        MarkdownInlineVisualTransformation(colors.primary, colors.surfaceContainerHigh)
    }
    var focused by remember(fieldKey) { mutableStateOf(false) }
    var field by remember(fieldKey) { mutableStateOf(TextFieldValue(raw, TextRange(raw.length))) }
    var fieldFocused by remember(fieldKey) { mutableStateOf(false) }
    if (!fieldFocused && field.text != raw) {
        field = TextFieldValue(raw, TextRange(0))
    } else if (fieldFocused && field.text != raw) {
        val clamped = field.selection.start.coerceIn(0, raw.length)
        field = TextFieldValue(raw, TextRange(clamped))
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
        BasicTextField(
            value = field,
            onValueChange = { next ->
                if (onEnterSplit != null && next.text.contains('\n')) {
                    val handled = onEnterSplit(next.text)
                    if (handled) {
                        val before = next.text.substringBefore('\n')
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
    table: MdTable,
    locked: Boolean,
    onUpdate: (MdTable) -> Unit,
    onFocused: () -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    val totalRows = table.rows.size + 1
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
            .border(1.dp, colors.outlineVariant, RoundedCornerShape(KapsulaDimens.cornerSmall))
    ) {
        Column {
            for (row in 0 until totalRows) {
                if (row > 0) HorizontalDivider(thickness = 1.dp, color = colors.outline)
                Row(
                    modifier = Modifier.background(
                        if (row == 0) colors.surfaceContainerHigh else Color.Transparent
                    ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (col in 0 until table.columns.coerceAtLeast(1)) {
                        val cellValue = table.cell(row, col)
                        Box(
                            modifier = Modifier
                                .width(140.dp)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            BasicTextField(
                                value = cellValue,
                                onValueChange = { newValue ->
                                    if (!locked) onUpdate(table.withCell(row, col, newValue))
                                },
                                enabled = !locked,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (row == 0) FontWeight.SemiBold else FontWeight.Normal,
                                    color = colors.onSurface
                                ),
                                cursorBrush = SolidColor(colors.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp)
                                    .onFocusChanged { if (it.isFocused) onFocused() }
                                    .semantics {
                                        contentDescription = "Cell $row $col"
                                    }
                            )
                        }
                        if (col < table.columns - 1) VerticalCellDivider()
                    }
                    if (!locked && row > 0 && table.rows.size > 1) {
                        IconButton(
                            onClick = { onUpdate(table.removeRow(row)) },
                            modifier = Modifier
                                .size(KapsulaDimens.touchTarget)
                                .semantics { contentDescription = "Delete row" }
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = null,
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
            if (!locked && table.columns > 1) {
                HorizontalDivider(thickness = 1.dp, color = colors.outline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(KapsulaDimens.space1)
                ) {
                    for (col in 0 until table.columns) {
                        TextButton(
                            onClick = { onUpdate(table.removeColumn(col)) },
                            modifier = Modifier.semantics {
                                contentDescription = "Delete column ${col + 1}"
                            }
                        ) {
                            Text(
                                text = "${col + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant
                            )
                            Icon(
                                Icons.Default.Close,
                                contentDescription = null,
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = colors.outlineVariant)
            if (!locked) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
                ) {
                    TableActionButton(
                        icon = Icons.Default.Add,
                        label = stringResource(R.string.fmt_add_row),
                        contentDesc = stringResource(R.string.fmt_add_row),
                        onClick = { onUpdate(table.addRow()) }
                    )
                    TableActionButton(
                        icon = Icons.Default.TableChart,
                        label = stringResource(R.string.fmt_add_column),
                        contentDesc = stringResource(R.string.fmt_add_column),
                        onClick = { onUpdate(table.addColumn()) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TableActionButton(
    icon: ImageVector,
    label: String,
    contentDesc: String,
    onClick: () -> Unit
) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.semantics { contentDescription = contentDesc }
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(KapsulaDimens.space1))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InsertBlockBar(
    enabled: Boolean,
    onInsert: (MdBlock) -> Unit,
    onInsertTable: () -> Unit,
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
        // Telegram-style compact icon strip: small icon-only buttons in one
        // horizontally scrollable row pinned above the keyboard.
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "Add block bar" },
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                horizontal = KapsulaDimens.space2,
                vertical = KapsulaDimens.space1
            ),
            horizontalArrangement = Arrangement.spacedBy(KapsulaDimens.space1),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item {
                InsertIconButton(
                    icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                    label = stringResource(R.string.fmt_bullet_list),
                    onClick = { onInsert(MdBlock(BlockKind.BULLET, items = listOf(MdListItem()))) },
                )
            }
            item {
                InsertIconButton(
                    icon = Icons.Default.FormatListNumbered,
                    label = stringResource(R.string.fmt_numbered_list),
                    onClick = { onInsert(MdBlock(BlockKind.NUMBERED, number = 1, items = listOf(MdListItem()))) },
                )
            }
            item {
                InsertIconButton(
                    icon = Icons.Default.CheckBox,
                    label = stringResource(R.string.style_checklist),
                    onClick = { onInsert(MdBlock(BlockKind.CHECKLIST, items = listOf(MdListItem()))) },
                )
            }
            item {
                InsertIconButton(
                    icon = Icons.Default.FormatQuote,
                    label = stringResource(R.string.style_quote),
                    onClick = { onInsert(MdBlock(BlockKind.QUOTE)) },
                )
            }
            item {
                InsertIconButton(
                    icon = Icons.Default.Code,
                    label = stringResource(R.string.style_code),
                    onClick = { onInsert(MdBlock(BlockKind.CODE)) },
                )
            }
            // Table icon opens a dropdown menu with every table control.
            item {
                TableMenuButton(
                    onInsertTable = onInsertTable
                )
            }
            item {
                AttachMenuButton(
                    onPickImage = onPickImage,
                    onRecordAudio = onRecordAudio,
                    onTakePhoto = onTakePhoto
                )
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
    val density = androidx.compose.ui.platform.LocalDensity.current
    val yOffsetPx = with(density) { 4.dp.roundToPx() }
    val popupPositionProvider = remember(yOffsetPx) {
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

/** Compact icon-only insert button (Telegram-style strip). */
@Composable
private fun InsertIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(KapsulaDimens.cornerSmall),
        color = Color.Transparent,
        modifier = modifier
            .size(KapsulaDimens.touchTarget)
            .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
            .clickable(onClick = onClick)
            .semantics { contentDescription = label }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Table icon with a dropdown holding all table controls: insert table,
 * add/remove row and add/remove column apply to the focused table block.
 */
@Composable
private fun TableMenuButton(
    onInsertTable: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        InsertIconButton(
            icon = Icons.Default.TableChart,
            label = stringResource(R.string.fmt_table),
            onClick = { expanded = true }
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.fmt_table)) },
                onClick = {
                    expanded = false
                    onInsertTable()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.fmt_add_row)) },
                onClick = { expanded = false }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.fmt_remove_row)) },
                onClick = { expanded = false }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.fmt_add_column)) },
                onClick = { expanded = false }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.fmt_remove_column)) },
                onClick = { expanded = false }
            )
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

private fun performFallbackNoteExport(context: Context, note: NoteItem) {
    val safe = note.title.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "note" }
    val markdown = "# ${note.title}\n\n${note.content}\n"
    GlobalScope.launch(Dispatchers.IO) {
        SafeFileSaver.saveToDownloadsFallback(
            context,
            "$safe.md",
            "text/markdown",
            markdown.toByteArray(Charsets.UTF_8)
        )
    }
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
private fun AudioRecorderDialog(
    recorder: AudioRecorder,
    recording: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onCancel: () -> Unit
) {
    LaunchedEffect(Unit) {
        if (!recording) onStart()
    }
    // Sample loudness every 100ms while recording; the meter shows the last 5s.
    var levels by remember { mutableStateOf<List<Float>>(emptyList()) }
    LaunchedEffect(recording) {
        if (!recording) return@LaunchedEffect
        while (true) {
            levels = levels + normalizeAmplitude(recorder.amplitude())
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
                        text = if (recording) stringResource(R.string.audio_recording_title)
                        else stringResource(R.string.loading),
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
            TextButton(onClick = { if (recording) onStop() }) {
                Text(stringResource(R.string.audio_stop))
            }
        },
        dismissButton = {
            TextButton(onClick = { onCancel() }) {
                Text(stringResource(R.string.audio_cancel))
            }
        }
    )
}
