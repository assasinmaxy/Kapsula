package app.kapsula.ui

import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.kapsula.R
import app.kapsula.data.repo.AttachmentItem
import app.kapsula.data.repo.VaultRepository
import app.kapsula.export.StreamingSafWriter
import app.kapsula.security.SecureSession
import app.kapsula.security.SharedMediaTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val MIN_IMAGE_ZOOM = 1f
const val MAX_IMAGE_ZOOM = 6f

/** Clamps pan offset so the zoomed image never leaves the viewport. */
fun clampPan(offset: Offset, zoom: Float, viewport: IntSize): Offset {
    if (zoom <= 1f || viewport.width <= 0 || viewport.height <= 0) return Offset.Zero
    val maxX = (viewport.width * (zoom - 1f)) / 2f
    val maxY = (viewport.height * (zoom - 1f)) / 2f
    return Offset(
        x = offset.x.coerceIn(-maxX, maxX),
        y = offset.y.coerceIn(-maxY, maxY)
    )
}

/** Supplies decrypted image bitmaps to the viewer, cached per attachment id. */
class AttachmentBitmapStore {
    private val cache = HashMap<String, ImageBitmap>()

    fun cached(id: String): ImageBitmap? = cache[id]

    fun put(id: String, bitmap: ImageBitmap) {
        cache[id] = bitmap
    }

    fun remove(id: String) {
        cache.remove(id)
    }

    fun clear() {
        cache.clear()
    }
}

@Composable
fun AttachmentViewerScreen(
    attachments: List<AttachmentItem>,
    initialAttachmentId: String,
    repo: VaultRepository,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { AttachmentBitmapStore() }
    var loadedIds by remember { mutableStateOf(setOf<String>()) }
    val startIndex = attachments.indexOfFirst { it.id == initialAttachmentId }.coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = startIndex) { attachments.size }
    var zoomLevel by remember { mutableStateOf(1f) }

    LaunchedEffect(attachments.map { it.id }) {
        attachments.forEach { att ->
            if (store.cached(att.id) == null) {
                val bmp = withContext(Dispatchers.IO) {
                    val bytes = repo.loadAttachmentBytes(att.id) ?: return@withContext null
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }
                if (bmp != null) store.put(att.id, bmp)
            }
        }
        loadedIds = attachments.map { it.id }.toSet()
    }

    BackHandler { onClose() }

    val current = attachments.getOrNull(pagerState.currentPage)

    // Save via SAF: bytes are streamed to the chosen document; an active
    // SecureSession handoff keeps the vault unlocked while the picker is open.
    var pendingSaveId by remember { mutableStateOf<String?>(null) }
    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/*")
    ) { uri ->
        val id = pendingSaveId
        pendingSaveId = null
        SecureSession.endHandoff()
        if (uri != null && id != null) {
            scope.launch {
                val source = withContext(Dispatchers.IO) {
                    repo.loadAttachmentBytes(id)?.inputStream()
                }
                if (source == null) {
                    Toast.makeText(context, context.getString(R.string.saved_failed, ""), Toast.LENGTH_LONG).show()
                    return@launch
                }
                StreamingSafWriter.copyStream(context, uri, source)
                    .onSuccess {
                        Toast.makeText(context, context.getString(R.string.image_saved), Toast.LENGTH_SHORT).show()
                    }
                    .onFailure { err ->
                        Toast.makeText(
                            context,
                            context.getString(R.string.saved_failed, err.message ?: ""),
                            Toast.LENGTH_LONG
                        ).show()
                    }
            }
        }
    }

    Surface(
        color = Color(0xFF101214),
        modifier = Modifier.fillMaxSize()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = KapsulaDimens.space1, vertical = KapsulaDimens.space1),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(KapsulaDimens.touchTarget)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.back),
                        tint = Color.White
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = current?.fileName ?: "",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        maxLines = 1
                    )
                    if (attachments.size > 1) {
                        Text(
                            text = "${pagerState.currentPage + 1} / ${attachments.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFB8BEC6)
                        )
                    }
                }
                IconButton(
                    onClick = {
                        val att = current ?: return@IconButton
                        val safeName = att.fileName.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "image.jpg" }
                        pendingSaveId = att.id
                        SecureSession.beginHandoff()
                        runCatching { saveLauncher.launch(safeName) }
                            .onFailure {
                                SecureSession.endHandoff()
                                pendingSaveId = null
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.saved_failed, it.message ?: ""),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                    },
                    enabled = current != null,
                    modifier = Modifier
                        .size(KapsulaDimens.touchTarget)
                        .semantics { contentDescription = context.getString(R.string.save_image) }
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, tint = Color.White)
                }
                IconButton(
                    onClick = {
                        val att = current ?: return@IconButton
                        scope.launch {
                            val token = SharedMediaTokens.issue(att.id, att.mimeType, att.fileName)
                            val uri = SharedMediaTokens.buildUri(context, token)
                            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                                setDataAndType(uri, att.mimeType)
                                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            SecureSession.beginHandoff()
                            runCatching { context.startActivity(intent) }
                                .onFailure {
                                    SecureSession.endHandoff()
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.open_with_failed, it.message ?: ""),
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                        }
                    },
                    enabled = current != null,
                    modifier = Modifier
                        .size(KapsulaDimens.touchTarget)
                        .semantics { contentDescription = context.getString(R.string.open_external) }
                ) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null, tint = Color.White)
                }
            }

            HorizontalPager(
                state = pagerState,
                userScrollEnabled = zoomLevel <= 1f,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { page ->
                val att = attachments.getOrNull(page) ?: return@HorizontalPager
                val bitmap = store.cached(att.id)
                if (bitmap != null) {
                    ZoomableImage(
                        bitmap = bitmap,
                        contentDescription = att.fileName,
                        onZoomChanged = { zoomLevel = it }
                    )
                } else {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (att.id in loadedIds) stringResource(R.string.image_unavailable)
                            else stringResource(R.string.loading),
                            color = Color(0xFFB8BEC6),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = KapsulaDimens.space3, vertical = KapsulaDimens.space2),
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = stringResource(R.string.viewer_zoom_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF8C949E)
                )
            }
        }
    }
}

@Composable
private fun ZoomableImage(
    bitmap: ImageBitmap,
    contentDescription: String,
    onZoomChanged: (Float) -> Unit
) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }

    fun applyZoom(newZoom: Float, centroid: Offset = Offset.Zero) {
        val clamped = newZoom.coerceIn(MIN_IMAGE_ZOOM, MAX_IMAGE_ZOOM)
        if (clamped <= 1f) {
            offset = Offset.Zero
        } else {
            val scaleChange = clamped / zoom
            val newOffset = Offset(
                (offset.x - centroid.x) * scaleChange + centroid.x,
                (offset.y - centroid.y) * scaleChange + centroid.y
            )
            offset = clampPan(newOffset, clamped, viewport)
        }
        zoom = clamped
        onZoomChanged(clamped)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { viewport = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { tap ->
                        val target = if (zoom > 1f) 1f else 2.5f
                        applyZoom(target, Offset(viewport.width / 2f, viewport.height / 2f) - tap)
                    }
                )
            }
            .pointerInput(viewport) {
                detectTransformGestures { centroid, pan, gestureZoom, _ ->
                    val newZoom = (zoom * gestureZoom).coerceIn(MIN_IMAGE_ZOOM, MAX_IMAGE_ZOOM)
                    if (newZoom <= 1f) {
                        zoom = 1f
                        offset = Offset.Zero
                        onZoomChanged(1f)
                    } else {
                        val scaleChange = newZoom / zoom
                        val raw = Offset(
                            (offset.x - centroid.x) * scaleChange + centroid.x + pan.x,
                            (offset.y - centroid.y) * scaleChange + centroid.y + pan.y
                        )
                        offset = clampPan(raw, newZoom, viewport)
                        zoom = newZoom
                        onZoomChanged(newZoom)
                    }
                }
            }
    ) {
        Image(
            bitmap = bitmap,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                    translationX = offset.x
                    translationY = offset.y
                    clip = true
                }
        )
    }
}

/** Loads a decrypted bitmap off the main thread for in-editor previews. */
suspend fun loadDecodedBitmap(repo: VaultRepository, attachmentId: String): ImageBitmap? =
    withContext(Dispatchers.IO) {
        val bytes = repo.loadAttachmentBytes(attachmentId) ?: return@withContext null
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }

