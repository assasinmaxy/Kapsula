package app.kapsula.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.TableRows
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.kapsula.R
import app.kapsula.data.repo.AttachmentItem
import app.kapsula.data.repo.BackupItem
import app.kapsula.data.repo.NoteItem
import app.kapsula.data.repo.VaultRepository
import app.kapsula.export.ImportExportManager
import app.kapsula.export.SafeFileSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val ATTACHMENT_SCHEME = "kapsula-attachment://"

internal class TakePictureWithPermissionsContract : ActivityResultContracts.TakePicture() {
    override fun createIntent(context: Context, input: Uri): Intent {
        return super.createIntent(context, input).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            clipData = ClipData.newRawUri("photo", input)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    repo: VaultRepository,
    importExport: ImportExportManager,
    noteId: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var note by remember { mutableStateOf<NoteItem?>(null) }
    var title by remember { mutableStateOf("") }
    var bodyField by remember { mutableStateOf(TextFieldValue("")) }
    var isPreview by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showProperties by remember { mutableStateOf(false) }
    var backups by remember { mutableStateOf<List<BackupItem>>(emptyList()) }
    var selectedBackup by remember { mutableStateOf<BackupItem?>(null) }
    var snapshotTaken by remember { mutableStateOf(false) }

    var attachments by remember { mutableStateOf<List<AttachmentItem>>(emptyList()) }
    val decodedBitmaps = remember { mutableStateMapOf<String, ImageBitmap>() }
    var previewImageId by remember { mutableStateOf<String?>(null) }
    var pendingPhotoPath by rememberSaveable { mutableStateOf<String?>(null) }

    suspend fun reloadAttachments() {
        val list = repo.getAttachmentsForNote(noteId)
        attachments = list
        list.forEach { att ->
            if (!decodedBitmaps.containsKey(att.id)) {
                val bmp = withContext(Dispatchers.IO) {
                    val bytes = repo.loadAttachmentBytes(att.id) ?: return@withContext null
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }
                if (bmp != null) {
                    decodedBitmaps[att.id] = bmp
                }
            }
        }
    }

    LaunchedEffect(noteId) {
        val loaded = repo.getNote(noteId)
        note = loaded
        if (loaded != null) {
            title = loaded.title
            bodyField = TextFieldValue(loaded.content)
        }
        reloadAttachments()
    }

    // Autosave with debounce and hidden backup snapshot before the first edit
    LaunchedEffect(title, bodyField.text) {
        val loaded = note ?: return@LaunchedEffect
        if (title == loaded.title && bodyField.text == loaded.content) return@LaunchedEffect
        if (!snapshotTaken) {
            repo.createBackupSnapshotIfNeeded(noteId)
            snapshotTaken = true
        }
        delay(600)
        repo.updateNote(noteId, title, bodyField.text)?.let { note = it }
    }

    fun saveAndExit() {
        scope.launch {
            val loaded = note
            if (loaded != null && (title != loaded.title || bodyField.text != loaded.content)) {
                if (!snapshotTaken) {
                    repo.createBackupSnapshotIfNeeded(noteId)
                    snapshotTaken = true
                }
                repo.updateNote(noteId, title, bodyField.text)
            }
            onBack()
        }
    }

    fun insertAttachmentTag(attachment: AttachmentItem) {
        val text = bodyField.text
        val cursor = bodyField.selection.end.coerceIn(0, text.length)
        val prefix = if (cursor > 0 && text[cursor - 1] != '\n') "\n" else ""
        val tag = "$prefix![${attachment.fileName}]($ATTACHMENT_SCHEME${attachment.id})\n"
        val updated = text.substring(0, cursor) + tag + text.substring(cursor)
        bodyField = TextFieldValue(updated, TextRange(cursor + tag.length))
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

    BackHandler { saveAndExit() }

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
            loaded.onSuccess { (bytes, name, mime) ->
                attachImageBytes(bytes, name, mime)
            }.onFailure { err ->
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
    ) { uri -> handlePickedImageUri(uri) }

    val openImageDocLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> handlePickedImageUri(uri) }

    val takePhotoLauncher = rememberLauncherForActivityResult(
        TakePictureWithPermissionsContract()
    ) { success ->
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
        val current = note
        if (uri != null && current != null) {
            scope.launch {
                val updatedNote = current.copy(title = title, content = bodyField.text)
                importExport.exportNoteToUri(updatedNote, uri)
                    .onSuccess {
                        Toast.makeText(context, context.getString(R.string.note_exported), Toast.LENGTH_SHORT).show()
                    }
                    .onFailure {
                        val safe = title.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "note" }
                        val markdown = "# ${updatedNote.title}\n\n${updatedNote.content}\n"
                        SafeFileSaver.saveToDownloadsFallback(
                            context,
                            "$safe.md",
                            "text/markdown",
                            markdown.toByteArray(Charsets.UTF_8)
                        ).onSuccess {
                            Toast.makeText(context, context.getString(R.string.note_exported), Toast.LENGTH_SHORT).show()
                        }.onFailure { err ->
                            Toast.makeText(
                                context,
                                context.getString(R.string.error_prefix, err.message ?: ""),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
            }
        }
    }

    val col1Label = stringResource(R.string.table_col_1)
    val col2Label = stringResource(R.string.table_col_2)
    val cell1Label = stringResource(R.string.table_cell_1)
    val cell2Label = stringResource(R.string.table_cell_2)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (isPreview) stringResource(R.string.preview_title)
                        else stringResource(R.string.editor_title)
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
                    IconButton(onClick = { isPreview = !isPreview }) {
                        Icon(
                            if (isPreview) Icons.Default.Edit else Icons.Default.Visibility,
                            contentDescription = stringResource(R.string.toggle_mode)
                        )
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
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.fmt_table)) },
                            onClick = {
                                showMenu = false
                                bodyField = MarkdownFormatter.insertTable(
                                    bodyField,
                                    col1 = col1Label,
                                    col2 = col2Label,
                                    cell1 = cell1Label,
                                    cell2 = cell2Label
                                )
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.export_note_md)) },
                            onClick = {
                                showMenu = false
                                val safe = title.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "note" }
                                runCatching { exportNoteLauncher.launch("$safe.md") }
                                    .onFailure {
                                        scope.launch {
                                            val markdown = "# $title\n\n${bodyField.text}\n"
                                            SafeFileSaver.saveToDownloadsFallback(
                                                context,
                                                "$safe.md",
                                                "text/markdown",
                                                markdown.toByteArray(Charsets.UTF_8)
                                            ).onSuccess {
                                                Toast.makeText(
                                                    context,
                                                    context.getString(R.string.note_exported),
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }.onFailure { err ->
                                                Toast.makeText(
                                                    context,
                                                    context.getString(R.string.error_prefix, err.message ?: ""),
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                        }
                                    }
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
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            if (isPreview) {
                Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    NotePreviewRenderer(
                        text = bodyField.text,
                        bitmaps = decodedBitmaps,
                        onImageClick = { id -> previewImageId = id },
                        onLinkClick = { url ->
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }
                        }
                    )
                    // Also display attachments not explicitly referenced inline in markdown
                    val unreferenced = attachments.filter { !bodyField.text.contains("$ATTACHMENT_SCHEME${it.id}") }
                    if (unreferenced.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            stringResource(R.string.attachments_label, unreferenced.size),
                            style = MaterialTheme.typography.labelLarge
                        )
                        Spacer(Modifier.height(6.dp))
                        unreferenced.forEach { att ->
                            decodedBitmaps[att.id]?.let { bmp ->
                                Image(
                                    bitmap = bmp,
                                    contentDescription = att.fileName,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 260.dp)
                                        .padding(vertical = 4.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { previewImageId = att.id }
                                )
                            }
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.note_title_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))

                // Formatting & media toolbar
                FormattingToolbar(
                    onBold = { bodyField = MarkdownFormatter.toggleBold(bodyField) },
                    onUnderline = { bodyField = MarkdownFormatter.toggleUnderline(bodyField) },
                    onBulletList = { bodyField = MarkdownFormatter.insertBulletListItem(bodyField) },
                    onNumberedList = { bodyField = MarkdownFormatter.insertNumberedListItem(bodyField) },
                    onInsertTable = {
                        bodyField = MarkdownFormatter.insertTable(
                            bodyField,
                            col1 = col1Label,
                            col2 = col2Label,
                            cell1 = cell1Label,
                            cell2 = cell2Label
                        )
                    },
                    onAddColumn = {
                        bodyField = MarkdownFormatter.addTableColumn(bodyField) { idx ->
                            context.getString(R.string.table_new_col, idx)
                        }
                    },
                    onAddRow = { bodyField = MarkdownFormatter.addTableRow(bodyField) },
                    onPickImage = {
                        runCatching { pickImageLauncher.launch("image/*") }
                            .onFailure { firstErr ->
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
                            takePhotoLauncher.launch(uri)
                        }.onFailure { err ->
                            pendingPhotoPath?.let { File(it).delete() }
                            pendingPhotoPath = null
                            val msg = if (err is ActivityNotFoundException) {
                                context.getString(R.string.camera_unavailable)
                            } else {
                                context.getString(R.string.camera_open_failed, err.message ?: err.javaClass.simpleName)
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    }
                )
                Spacer(Modifier.height(6.dp))

                OutlinedTextField(
                    value = bodyField,
                    onValueChange = { next ->
                        bodyField = MarkdownFormatter.applyAutoFormatting(bodyField, next)
                    },
                    label = { Text(stringResource(R.string.note_body_label)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )

                if (attachments.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.attachments_label, attachments.size),
                        style = MaterialTheme.typography.labelMedium
                    )
                    Spacer(Modifier.height(4.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(attachments, key = { it.id }) { att ->
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                                    .clickable { previewImageId = att.id }
                            ) {
                                val bmp = decodedBitmaps[att.id]
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = att.fileName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        Icons.Default.Image,
                                        contentDescription = att.fileName,
                                        modifier = Modifier.align(Alignment.Center)
                                    )
                                }
                                Surface(
                                    color = Color.Black.copy(alpha = 0.6f),
                                    shape = RoundedCornerShape(bottomStart = 6.dp),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .clickable {
                                            scope.launch {
                                                repo.deleteAttachment(att.id)
                                                decodedBitmaps.remove(att.id)
                                                val tagRegex = Regex("\\n?!\\[[^\\]]*]\\($ATTACHMENT_SCHEME${Regex.escape(att.id)}\\)\\n?")
                                                val cleaned = bodyField.text.replace(tagRegex, "\n").trimEnd()
                                                if (cleaned != bodyField.text) {
                                                    bodyField = TextFieldValue(cleaned, TextRange(cleaned.length))
                                                }
                                                reloadAttachments()
                                            }
                                        }
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = stringResource(R.string.remove_image),
                                        tint = Color.White,
                                        modifier = Modifier
                                            .padding(2.dp)
                                            .size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    previewImageId?.let { id ->
        val bmp = decodedBitmaps[id]
        val att = attachments.firstOrNull { it.id == id }
        if (bmp != null) {
            AlertDialog(
                onDismissRequest = { previewImageId = null },
                title = { Text(att?.fileName ?: "") },
                text = {
                    Image(
                        bitmap = bmp,
                        contentDescription = att?.fileName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp)
                    )
                },
                confirmButton = {
                    TextButton(onClick = { previewImageId = null }) {
                        Text(stringResource(R.string.close))
                    }
                }
            )
        }
    }

    if (showProperties) {
        val fmt = remember { SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()) }
        val currentNote = note
        val emptyPlaceholder = stringResource(R.string.empty_placeholder)
        AlertDialog(
            onDismissRequest = { showProperties = false },
            title = { Text(stringResource(R.string.properties_dialog_title)) },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (currentNote != null) {
                        Text(
                            stringResource(R.string.created_at, fmt.format(Date(currentNote.createdAt))),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            stringResource(R.string.updated_at, fmt.format(Date(currentNote.updatedAt))),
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
                                        Text(fmt.format(Date(b.createdAt)), fontWeight = FontWeight.Medium)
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
        val fmt = remember { SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()) }
        AlertDialog(
            onDismissRequest = { selectedBackup = null },
            title = { Text(stringResource(R.string.backup_from_title, fmt.format(Date(backup.createdAt)))) },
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
                            bodyField = TextFieldValue(restored.content)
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
private fun FormattingToolbar(
    onBold: () -> Unit,
    onUnderline: () -> Unit,
    onBulletList: () -> Unit,
    onNumberedList: () -> Unit,
    onInsertTable: () -> Unit,
    onAddColumn: () -> Unit,
    onAddRow: () -> Unit,
    onPickImage: () -> Unit,
    onTakePhoto: () -> Unit
) {
    Surface(
        tonalElevation = 2.dp,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToolbarIconButton(
                icon = Icons.Default.FormatBold,
                description = stringResource(R.string.fmt_bold),
                onClick = onBold
            )
            ToolbarIconButton(
                icon = Icons.Default.FormatUnderlined,
                description = stringResource(R.string.fmt_underline),
                onClick = onUnderline
            )
            ToolbarIconButton(
                icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                description = stringResource(R.string.fmt_bullet_list),
                onClick = onBulletList
            )
            ToolbarIconButton(
                icon = Icons.Default.FormatListNumbered,
                description = stringResource(R.string.fmt_numbered_list),
                onClick = onNumberedList
            )
            ToolbarIconButton(
                icon = Icons.Default.TableChart,
                description = stringResource(R.string.fmt_table),
                onClick = onInsertTable
            )
            ToolbarIconButton(
                icon = Icons.Default.ViewColumn,
                description = stringResource(R.string.fmt_add_column),
                onClick = onAddColumn
            )
            ToolbarIconButton(
                icon = Icons.Default.TableRows,
                description = stringResource(R.string.fmt_add_row),
                onClick = onAddRow
            )
            ToolbarIconButton(
                icon = Icons.Default.Image,
                description = stringResource(R.string.fmt_add_image),
                onClick = onPickImage
            )
            ToolbarIconButton(
                icon = Icons.Default.CameraAlt,
                description = stringResource(R.string.fmt_take_photo),
                onClick = onTakePhoto
            )
        }
    }
}

@Composable
private fun ToolbarIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit
) {
    FilledTonalIconButton(
        onClick = onClick,
        modifier = Modifier
            .size(38.dp)
            .semantics { contentDescription = description }
    ) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(20.dp))
    }
}

private fun resolveDisplayName(resolver: android.content.ContentResolver, uri: Uri): String? {
    return runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else {
                null
            }
        }
    }.getOrNull()
}

@Composable
private fun NotePreviewRenderer(
    text: String,
    bitmaps: Map<String, ImageBitmap>,
    onImageClick: (String) -> Unit,
    onLinkClick: (String) -> Unit
) {
    val lines = text.lines()
    val attachmentRegex = Regex("^!\\[([^\\]]*)]\\($ATTACHMENT_SCHEME([A-Za-z0-9_-]+)\\)$")
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()

        // Inline encrypted attachment image
        val attMatch = attachmentRegex.matchEntire(trimmed)
        if (attMatch != null) {
            val alt = attMatch.groupValues[1]
            val attId = attMatch.groupValues[2]
            val bmp = bitmaps[attId]
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = alt.ifEmpty { attId },
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .padding(vertical = 6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onImageClick(attId) }
                )
            }
            i++
            continue
        }

        // Code block ```
        if (trimmed.startsWith("```")) {
            val codeLines = mutableListOf<String>()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                codeLines.add(lines[i])
                i++
            }
            if (i < lines.size) i++
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                    .padding(10.dp)
            ) {
                Text(
                    text = codeLines.joinToString("\n"),
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            continue
        }

        // Markdown table
        val parsedTable = MarkdownFormatter.parseTableAt(lines, i)
        if (parsedTable != null) {
            val allRows = listOf(parsedTable.header) + parsedTable.rows
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
                    .horizontalScroll(rememberScrollState())
            ) {
                Column(
                    modifier = Modifier
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
                ) {
                    allRows.forEachIndexed { rowIdx, row ->
                        Row(
                            modifier = Modifier.background(
                                if (rowIdx == 0) MaterialTheme.colorScheme.surfaceVariant
                                else Color.Transparent
                            )
                        ) {
                            row.forEachIndexed { colIdx, cell ->
                                Text(
                                    text = buildInlineFormattedString(cell, onLinkClick),
                                    fontWeight = if (rowIdx == 0) FontWeight.Bold else FontWeight.Normal,
                                    modifier = Modifier
                                        .width(120.dp)
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                                if (colIdx < row.lastIndex) {
                                    Box(
                                        modifier = Modifier
                                            .width(1.dp)
                                            .height(32.dp)
                                            .background(MaterialTheme.colorScheme.outlineVariant)
                                    )
                                }
                            }
                        }
                        if (rowIdx < allRows.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
            i = parsedTable.nextLineIndex
            continue
        }

        // Headings and blockquotes
        val (displayLine, textStyle, weight) = when {
            trimmed.startsWith("### ") -> Triple(trimmed.removePrefix("### "), MaterialTheme.typography.titleMedium, FontWeight.SemiBold)
            trimmed.startsWith("## ") -> Triple(trimmed.removePrefix("## "), MaterialTheme.typography.titleLarge, FontWeight.Bold)
            trimmed.startsWith("# ") -> Triple(trimmed.removePrefix("# "), MaterialTheme.typography.headlineSmall, FontWeight.Bold)
            trimmed.startsWith("> ") -> Triple("│ " + trimmed.removePrefix("> "), MaterialTheme.typography.bodyLarge, FontWeight.Normal)
            else -> Triple(line, MaterialTheme.typography.bodyLarge, FontWeight.Normal)
        }

        val annotated = buildInlineFormattedString(displayLine, onLinkClick)
        Text(
            text = annotated,
            style = textStyle.copy(
                color = if (trimmed.startsWith("> ")) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground,
                fontWeight = weight,
                fontStyle = if (trimmed.startsWith("> ")) FontStyle.Italic else FontStyle.Normal
            )
        )
        Spacer(Modifier.height(4.dp))
        i++
    }
}

private fun buildInlineFormattedString(line: String, onLinkClick: (String) -> Unit) = buildAnnotatedString {
    val tokenRegex = Regex(
        "(\\[[^\\]]+\\]\\(https?://[^)\\s]+\\))|" +
            "(https?://[^\\s)]+)|" +
            "(<u>.*?</u>)|" +
            "(\\*\\*[^*]+\\*\\*)|" +
            "(~~[^~]+~~)|" +
            "(`[^`]+`)|" +
            "(\\*[^*\\n]+\\*)"
    )
    var idx = 0
    for (m in tokenRegex.findAll(line)) {
        if (m.range.first > idx) {
            append(line.substring(idx, m.range.first))
        }
        val token = m.value
        when {
            token.startsWith("[") -> {
                val md = Regex("^\\[([^\\]]+)\\]\\((https?://[^)\\s]+)\\)$").find(token)
                if (md != null) {
                    val label = md.groupValues[1]
                    val url = md.groupValues[2]
                    val link = LinkAnnotation.Url(
                        url = url,
                        styles = TextLinkStyles(
                            style = SpanStyle(color = Color(0xFF1565C0), textDecoration = TextDecoration.Underline)
                        ),
                        linkInteractionListener = { onLinkClick(url) }
                    )
                    withLink(link) { append(label) }
                } else {
                    append(token)
                }
            }
            token.startsWith("http://") || token.startsWith("https://") -> {
                val link = LinkAnnotation.Url(
                    url = token,
                    styles = TextLinkStyles(
                        style = SpanStyle(color = Color(0xFF1565C0), textDecoration = TextDecoration.Underline)
                    ),
                    linkInteractionListener = { onLinkClick(token) }
                )
                withLink(link) { append(token) }
            }
            token.startsWith("<u>") && token.endsWith("</u>") -> {
                val start = length
                append(token.substring(3, token.length - 4))
                addStyle(SpanStyle(textDecoration = TextDecoration.Underline), start, length)
            }
            token.startsWith("**") && token.endsWith("**") -> {
                val start = length
                append(token.substring(2, token.length - 2))
                addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, length)
            }
            token.startsWith("~~") && token.endsWith("~~") -> {
                val start = length
                append(token.substring(2, token.length - 2))
                addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), start, length)
            }
            token.startsWith("`") && token.endsWith("`") -> {
                val start = length
                append(token.substring(1, token.length - 1))
                addStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = Color(0x22888888)), start, length)
            }
            token.startsWith("*") && token.endsWith("*") -> {
                val start = length
                append(token.substring(1, token.length - 1))
                addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, length)
            }
            else -> append(token)
        }
        idx = m.range.last + 1
    }
    if (idx < line.length) {
        append(line.substring(idx))
    }
}
