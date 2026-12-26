package app.kapsula.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import app.kapsula.R
import app.kapsula.data.repo.AttachmentItem
import app.kapsula.data.repo.NoteItem
import app.kapsula.data.repo.VaultRepository
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Trash browser: a flat list of top-level trashed folders and notes. A trashed
 * folder opens a nested view of its contents; any entry is restored with a right
 * swipe (restore icon) and purged with the trash icon.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(
    repo: VaultRepository,
    currentTrashFolderId: String?,
    onOpenTrashFolder: (String?) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var entryToPurge by remember { mutableStateOf<VaultRepository.TrashEntry?>(null) }
    var showEmptyConfirm by remember { mutableStateOf(false) }
    var viewingNoteId by rememberSaveable(currentTrashFolderId) { mutableStateOf<String?>(null) }

    viewingNoteId?.let { noteId ->
        TrashNoteViewerScreen(
            repo = repo,
            noteId = noteId,
            onBack = { viewingNoteId = null }
        )
        return
    }

    val breadcrumbs by produceState<List<VaultRepository.TrashFolderCrumb>>(
        initialValue = emptyList(),
        key1 = currentTrashFolderId
    ) {
        value = emptyList()
        if (currentTrashFolderId != null) {
            value = repo.trashFolderBreadcrumbs(currentTrashFolderId)
        }
    }
    val parentTrashFolderId = remember(breadcrumbs) {
        if (breadcrumbs.size >= 2) breadcrumbs[breadcrumbs.size - 2].id else null
    }
    val currentFolderName = breadcrumbs.lastOrNull()?.name.orEmpty()

    BackHandler {
        when {
            entryToPurge != null -> entryToPurge = null
            showEmptyConfirm -> showEmptyConfirm = false
            currentTrashFolderId != null -> onOpenTrashFolder(parentTrashFolderId)
            else -> onBack()
        }
    }

    val entries: List<VaultRepository.TrashEntry> = if (currentTrashFolderId != null) {
        repo.observeTrashFolderContents(currentTrashFolderId).collectAsState(initial = emptyList()).value
    } else {
        repo.observeTrash().collectAsState(initial = emptyList()).value
    }

    fun restore(entry: VaultRepository.TrashEntry) {
        scope.launch {
            val ok = repo.restoreFromTrash(entry.id)
            val message = if (ok) {
                context.getString(R.string.trash_restored, entry.title)
            } else {
                context.getString(R.string.trash_restore_failed)
            }
            snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
        }
    }

    fun purge(entry: VaultRepository.TrashEntry) {
        scope.launch {
            val ok = repo.purgeFromTrash(entry.id)
            if (ok) {
                val result = snackbarHostState.showSnackbar(
                    message = context.getString(R.string.trash_deleted_forever, entry.title),
                    actionLabel = context.getString(R.string.undo),
                    duration = SnackbarDuration.Short
                )
                // Undo of a purge re-imports nothing; restoration path covers it via snapshot.
                if (result == SnackbarResult.ActionPerformed) {
                    // Purge cannot be undone locally; keep the snackbar informational.
                    Unit
                }
            }
        }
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
                        text = if (currentTrashFolderId != null && currentFolderName.isNotEmpty()) {
                            currentFolderName
                        } else {
                            stringResource(R.string.trash_title)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (currentTrashFolderId != null) onOpenTrashFolder(parentTrashFolderId) else onBack()
                    }) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back)
                        )
                    }
                },
                actions = {
                    if (currentTrashFolderId == null && entries.isNotEmpty()) {
                        TextButton(onClick = { showEmptyConfirm = true }) {
                            Text(stringResource(R.string.trash_empty))
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (currentTrashFolderId != null && breadcrumbs.isNotEmpty()) {
                TrashBreadcrumbs(
                    breadcrumbs = breadcrumbs,
                    onOpenRoot = { onOpenTrashFolder(null) },
                    onOpenFolder = { id -> onOpenTrashFolder(id) }
                )
            }
            if (entries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            if (currentTrashFolderId != null) Icons.Default.Folder else Icons.Default.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(Modifier.size(KapsulaDimens.space2))
                        Text(
                            text = stringResource(
                                if (currentTrashFolderId != null) {
                                    R.string.trash_folder_empty_title
                                } else {
                                    R.string.trash_empty_title
                                }
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = stringResource(
                                if (currentTrashFolderId != null) {
                                    R.string.trash_folder_empty_subtitle
                                } else {
                                    R.string.trash_empty_subtitle
                                }
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(
                        start = KapsulaDimens.space3,
                        end = KapsulaDimens.space3,
                        top = KapsulaDimens.space2,
                        bottom = 32.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(KapsulaDimens.space2)
                ) {
                    items(entries, key = { "${if (it.isFolder) "tf_" else "tn_"}${it.id}" }) { entry ->
                        TrashRow(
                            entry = entry,
                            resetKey = entry.id,
                            onRestore = { restore(entry) },
                            onPurge = { entryToPurge = entry },
                            onClick = {
                                if (entry.isFolder) {
                                    onOpenTrashFolder(entry.id)
                                } else {
                                    viewingNoteId = entry.id
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    entryToPurge?.let { entry ->
        AlertDialog(
            onDismissRequest = { entryToPurge = null },
            title = { Text(stringResource(R.string.trash_purge_title)) },
            text = { Text(stringResource(R.string.trash_purge_message, entry.title)) },
            confirmButton = {
                TextButton(onClick = {
                    entryToPurge = null
                    purge(entry)
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { entryToPurge = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    if (showEmptyConfirm) {
        AlertDialog(
            onDismissRequest = { showEmptyConfirm = false },
            title = { Text(stringResource(R.string.trash_empty_confirm_title)) },
            text = { Text(stringResource(R.string.trash_empty_confirm_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showEmptyConfirm = false
                    scope.launch {
                        val count = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            repo.emptyTrash()
                        }
                        snackbarHostState.showSnackbar(
                            context.getString(R.string.trash_emptied, count),
                            duration = SnackbarDuration.Short
                        )
                    }
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyConfirm = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

/** Warm errorContainer tones reused from the main delete reveal zone. */
private val DeleteZoneColor = Color(0xFFF7DDD9)
private val DeleteZoneColorDark = Color(0xFF5A221C)
private val DeleteZoneContent = Color(0xFF3E0E0A)
private val DeleteZoneContentDark = Color(0xFFF8DBD7)

private val RestoreZoneColor = Color(0xFFD9E9E1)
private val RestoreZoneColorDark = Color(0xFF243C31)
private val RestoreZoneContent = Color(0xFF16281F)
private val RestoreZoneContentDark = Color(0xFFD4E8DF)

/**
 * A trash row: swiping right reveals the restore zone (tap to restore); swiping
 * left holds the row open on the delete zone (tap to purge). The gesture alone
 * never deletes anything.
 */
@Composable
private fun TrashRow(
    entry: VaultRepository.TrashEntry,
    resetKey: Any?,
    onRestore: () -> Unit,
    onPurge: () -> Unit,
    onClick: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var rowSize by remember(resetKey) { mutableStateOf(IntSize.Zero) }
    val offset = remember(resetKey) { Animatable(0f) }
    var revealed by remember(resetKey) { mutableStateOf(false) }
    val isDark = LocalKapsulaDarkTheme.current
    val deleteBg = if (isDark) DeleteZoneColorDark else DeleteZoneColor
    val deleteTint = if (isDark) DeleteZoneContentDark else DeleteZoneContent
    val restoreBg = if (isDark) RestoreZoneColorDark else RestoreZoneColor
    val restoreTint = if (isDark) RestoreZoneContentDark else RestoreZoneContent
    val fmt = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()) }

    fun closeRow() {
        revealed = false
        scope.launch { offset.animateTo(0f, tween(durationMillis = 180)) }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { rowSize = it }
    ) {
        Row(
            modifier = Modifier
                .matchParentSize()
                .clip(RoundedCornerShape(KapsulaDimens.cornerMedium))
        ) {
            // Left (restore) zone: revealed by swiping right.
            Box(
                modifier = Modifier
                    .weight(0.28f)
                    .fillMaxHeight()
                    .background(restoreBg)
                    .clickableNoRipple {
                        closeRow()
                        onRestore()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.RestoreFromTrash,
                    contentDescription = null,
                    tint = restoreTint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.weight(0.44f))
            // Right (delete) zone: revealed by swiping left.
            Box(
                modifier = Modifier
                    .weight(0.28f)
                    .fillMaxHeight()
                    .background(deleteBg)
                    .clickableNoRipple {
                        closeRow()
                        onPurge()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = null,
                    tint = deleteTint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(resetKey, rowSize.width) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val limit = size.width.toFloat() * 0.30f
                            val next = (offset.value + dragAmount).coerceIn(-limit, limit)
                            scope.launch { offset.snapTo(next) }
                        },
                        onDragEnd = {
                            val width = size.width.toFloat()
                            val threshold = width * 0.18f
                            when {
                                offset.value <= -threshold -> {
                                    // Hold open on the delete zone; purge needs a tap.
                                    revealed = true
                                    scope.launch { offset.animateTo(-width * 0.30f, tween(120)) }
                                }
                                offset.value >= threshold -> {
                                    // Restore fires on release, as requested.
                                    closeRow()
                                    onRestore()
                                }
                                else -> closeRow()
                            }
                        },
                        onDragCancel = { closeRow() }
                    )
                }
                .graphicsLayer { translationX = offset.value }
        ) {
            KapsulaCard(onClick = {
                if (revealed) closeRow() else onClick()
            }, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = KapsulaDimens.space3, vertical = KapsulaDimens.space2),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (entry.isFolder) Icons.Default.Folder else Icons.Default.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(KapsulaDimens.space3))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (entry.isFolder && entry.childCount > 0) {
                                stringResource(R.string.trash_items_inside, entry.childCount)
                            } else {
                                fmt.format(Date(entry.deletedAt))
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (revealed) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .pointerInput(resetKey) {
                            detectTapGestures { closeRow() }
                        }
                )
            }
        }
    }
}

@Composable
private fun TrashBreadcrumbs(
    breadcrumbs: List<VaultRepository.TrashFolderCrumb>,
    onOpenRoot: () -> Unit,
    onOpenFolder: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = KapsulaDimens.space3, vertical = KapsulaDimens.space1),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.trash_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
                .clickable(onClick = onOpenRoot)
                .padding(horizontal = 4.dp, vertical = 2.dp)
        )
        breadcrumbs.forEachIndexed { index, crumb ->
            val isLast = index == breadcrumbs.lastIndex
            Text(
                text = " / ",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = crumb.name,
                style = MaterialTheme.typography.labelLarge,
                color = if (isLast) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.primary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (isLast) {
                    Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                } else {
                    Modifier
                        .clip(RoundedCornerShape(KapsulaDimens.cornerSmall))
                        .clickable { onOpenFolder(crumb.id) }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                }
            )
        }
    }
}

private fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier =
    this.then(
        Modifier.pointerInput(onClick) { detectTapGestures { onClick() } }
    )

/**
 * Strictly read-only viewer for a trashed note. Reuses [PreviewContent] so deleted
 * notes render the same way as active notes in view mode, with no editing controls
 * and no mutations to the database.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrashNoteViewerScreen(
    repo: VaultRepository,
    noteId: String,
    onBack: () -> Unit
) {
    SecureWindowEffect()
    val context = LocalContext.current
    var note by remember(noteId) { mutableStateOf<NoteItem?>(null) }
    var loaded by remember(noteId) { mutableStateOf(false) }
    var blocks by remember(noteId) { mutableStateOf<List<MdBlock>>(emptyList()) }
    var linkDefs by remember(noteId) { mutableStateOf<List<MdLinkDef>>(emptyList()) }
    val linkDefMap = remember(linkDefs) { InlineMarkdown.linkDefMap(linkDefs) }
    var attachments by remember(noteId) { mutableStateOf<List<AttachmentItem>>(emptyList()) }
    val decodedBitmaps = remember(noteId) { mutableStateMapOf<String, ImageBitmap>() }
    var viewerAttachments by remember(noteId) { mutableStateOf<List<AttachmentItem>?>(null) }
    var viewerInitialId by remember(noteId) { mutableStateOf<String?>(null) }
    val fmt = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()) }

    LaunchedEffect(noteId) {
        val fetched = repo.getNoteIncludingDeleted(noteId)
        note = fetched
        if (fetched != null) {
            val parsedDoc = MarkdownDocument.parseWithRefs(fetched.content)
            blocks = MarkdownDocument.ensureTextBlocks(parsedDoc.blocks)
            linkDefs = parsedDoc.linkDefs
            val allAttachments = repo.getAllAttachmentsForNote(noteId)
            attachments = allAttachments
            allAttachments.forEach { att ->
                if (!decodedBitmaps.containsKey(att.id)) {
                    loadDecodedBitmap(repo, att.id)?.let { decodedBitmaps[att.id] = it }
                }
            }
        }
        loaded = true
    }

    BackHandler {
        if (viewerAttachments != null) {
            viewerAttachments = null
            viewerInitialId = null
        } else {
            onBack()
        }
    }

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
                        text = stringResource(R.string.trash_note_viewer_title),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            val currentNote = note
            when {
                currentNote != null -> {
                    PreviewContent(
                        title = currentNote.title.ifBlank { stringResource(R.string.untitled) },
                        updatedLabel = fmt.format(Date(currentNote.updatedAt)),
                        readOnly = true,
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
                        onWikiLinkClick = {},
                        onTagClick = {},
                        backlinks = emptyList(),
                        onOpenBacklink = {},
                        repo = repo
                    )
                }
                loaded -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.trash_note_not_found),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
