package app.kapsula.ui

import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.kapsula.R
import app.kapsula.data.repo.AttachmentItem
import app.kapsula.data.repo.VaultRepository
import app.kapsula.export.SafeFileSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** Records a voice note to a cache file using MediaRecorder. */
class AudioRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAtMs: Long = 0L

    var isPaused: Boolean = false
        private set

    fun start(): File {
        val file = File(File(context.cacheDir, "audio").apply { mkdirs() }, "rec_${System.currentTimeMillis()}.m4a")
        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        mr.setAudioSource(MediaRecorder.AudioSource.MIC)
        mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        mr.setAudioSamplingRate(44_100)
        mr.setAudioEncodingBitRate(96_000)
        mr.setOutputFile(file.absolutePath)
        mr.prepare()
        mr.start()
        recorder = mr
        outputFile = file
        startedAtMs = System.currentTimeMillis()
        isPaused = false
        return file
    }

    fun pause() {
        val mr = recorder ?: return
        if (isPaused) return
        mr.pause()
        isPaused = true
    }

    fun resume() {
        val mr = recorder ?: return
        if (!isPaused) return
        mr.resume()
        isPaused = false
    }

    /** Stops recording and returns the recorded file, or null on failure. */
    fun stop(): File? {
        val mr = recorder ?: return null
        recorder = null
        isPaused = false
        val file = outputFile
        outputFile = null
        runCatching { mr.stop() }
        runCatching { mr.release() }
        if (file != null && file.exists() && file.length() > 0) return file
        file?.delete()
        return null
    }

    fun cancel() {
        val mr = recorder ?: return
        recorder = null
        isPaused = false
        runCatching { mr.stop() }
        runCatching { mr.release() }
        outputFile?.delete()
        outputFile = null
    }

    /** Current microphone level (0 when not recording or paused). */
    fun amplitude(): Int = if (isPaused) 0 else recorder?.maxAmplitude ?: 0
}

/** Returns duration in milliseconds for an audio file, or 0 if unknown. */
fun audioDurationMs(file: File): Long {
    return runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } finally {
            runCatching { retriever.release() }
        }
    }.getOrDefault(0L)
}

fun formatAudioDuration(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%d:%02d", minutes, seconds)
}

/** Maps a raw recorder amplitude to a 0..1 bar height for the level meter. */
fun normalizeAmplitude(raw: Int): Float {
    if (raw <= 0) return 0f
    // MediaRecorder amplitudes are roughly 0..32767; keep a soft floor so quiet
    // speech still produces visible bars.
    val scaled = raw.toFloat() / 32767f
    return (scaled.coerceIn(0f, 1f) * 0.9f + 0.1f).coerceAtMost(1f)
}

/**
 * Recording level meter: a row of bars showing the loudness of the last
 * [windowSeconds] of recording, Telegram voice-note style.
 */
@Composable
fun LevelMeter(
    levels: List<Float>,
    modifier: Modifier = Modifier,
    barCount: Int = 24,
    windowSeconds: Int = 5
) {
    val colors = MaterialTheme.colorScheme
    // Keep only the most recent windowSeconds of levels (each level ~100ms).
    val recent = levels.takeLast(windowSeconds * 10)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        val shown = recent.takeLast(barCount)
        if (shown.isEmpty()) {
            repeat(barCount) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(0.08f)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.onSurfaceVariant.copy(alpha = 0.25f))
                )
            }
        } else {
            shown.forEach { level ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(level.coerceIn(0.05f, 1f))
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.primary)
                )
            }
        }
    }
}

/**
 * Voice-note block player. Loads the decrypted attachment into a private cache
 * file on first play, plays it with MediaPlayer, and releases resources on dispose.
 * Shows a Telegram-style progress line with elapsed and total durations, plus
 * rename (when [onRename] is provided) and save-to-device actions.
 */
@Composable
fun AudioBlockPlayer(
    attachment: AttachmentItem?,
    attachmentId: String,
    repo: VaultRepository,
    locked: Boolean,
    modifier: Modifier = Modifier,
    displayName: String? = null,
    onRename: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var durationMs by remember { mutableStateOf(0L) }
    var positionMs by remember { mutableIntStateOf(0) }
    var missing by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    fun releasePlayer() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        playing = false
        positionMs = 0
    }

    DisposableEffect(attachmentId) {
        onDispose { releasePlayer() }
    }

    // Track playback position while playing (Telegram-style elapsed counter).
    LaunchedEffect(playing, player) {
        if (!playing) return@LaunchedEffect
        while (playing) {
            runCatching { positionMs = (player?.currentPosition ?: 0).toInt() }
            delay(200L)
        }
    }

    fun togglePlay() {
        if (playing) {
            runCatching { player?.pause() }
            playing = false
            return
        }
        val existing = player
        if (existing != null) {
            runCatching { existing.start() }
            playing = true
            return
        }
        if (loading) return
        loading = true
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                val bytes = repo.loadAttachmentBytes(attachmentId)
                if (bytes == null || bytes.isEmpty()) {
                    null
                } else {
                    val dir = File(context.cacheDir, "audio_play").apply { mkdirs() }
                    val f = File(dir, "play_$attachmentId.m4a")
                    f.writeBytes(bytes)
                    f
                }
            }
            loading = false
            if (file == null) {
                missing = true
                return@launch
            }
            durationMs = audioDurationMs(file)
            runCatching {
                val mp = MediaPlayer()
                mp.setDataSource(file.absolutePath)
                mp.prepare()
                mp.setOnCompletionListener {
                    playing = false
                    runCatching { it.seekTo(0) }
                    positionMs = 0
                }
                player = mp
                mp.start()
                playing = true
            }.onFailure {
                missing = true
            }
        }
    }

    fun saveToDevice() {
        if (saving) return
        saving = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                val bytes = repo.loadAttachmentBytes(attachmentId)
                if (bytes == null || bytes.isEmpty()) {
                    Result.failure(IllegalStateException("empty"))
                } else {
                    SafeFileSaver.saveToDownloadsFallback(
                        context,
                        (displayName ?: attachment?.fileName ?: "audio.m4a"),
                        attachment?.mimeType ?: "audio/mp4",
                        bytes
                    )
                }
            }
            saving = false
            result.onSuccess {
                Toast.makeText(context, context.getString(R.string.audio_saved), Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(
                    context,
                    context.getString(R.string.audio_save_failed, err.message ?: ""),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    val colors = MaterialTheme.colorScheme
    val name = displayName ?: attachment?.fileName
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(KapsulaDimens.cornerMedium))
            .background(colors.surfaceContainerLow)
            .padding(horizontal = KapsulaDimens.space2),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = { if (!missing) togglePlay() },
            modifier = Modifier
                .size(KapsulaDimens.touchTarget)
                .semantics {
                    contentDescription = context.getString(if (playing) R.string.audio_pause else R.string.audio_play)
                }
        ) {
            Icon(
                if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = null,
                tint = colors.primary
            )
        }
        Spacer(Modifier.width(KapsulaDimens.space1))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Mic,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(KapsulaDimens.space1))
                Text(
                    text = name ?: stringResource(R.string.fmt_audio),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
            Spacer(Modifier.height(2.dp))
            // Telegram-style progress line: elapsed / total while known.
            if (durationMs > 0L && !missing) {
                LinearProgressIndicator(
                    progress = {
                        if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                        else 0f
                    },
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.primary,
                    trackColor = colors.surfaceContainerHighest
                )
                Spacer(Modifier.height(2.dp))
            }
            Text(
                text = when {
                    missing -> stringResource(R.string.audio_missing)
                    loading -> stringResource(R.string.loading)
                    durationMs > 0L -> "${formatAudioDuration(positionMs.toLong())} / ${formatAudioDuration(durationMs)}"
                    else -> stringResource(R.string.fmt_audio)
                },
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant
            )
        }
        if (onRename != null) {
            IconButton(
                onClick = { showRenameDialog = true },
                modifier = Modifier
                    .size(KapsulaDimens.touchTarget)
                    .semantics { contentDescription = context.getString(R.string.audio_rename) }
            ) {
                Icon(
                    Icons.Default.Edit,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        IconButton(
            onClick = { saveToDevice() },
            modifier = Modifier
                .size(KapsulaDimens.touchTarget)
                .semantics { contentDescription = context.getString(R.string.audio_save) }
        ) {
            Icon(
                Icons.Default.SaveAlt,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
        if (locked) {
            Text(
                text = stringResource(R.string.block_locked),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(end = KapsulaDimens.space2)
            )
        }
    }

    if (showRenameDialog && onRename != null) {
        AudioRenameDialog(
            initialName = name ?: "",
            onConfirm = { newName ->
                val clean = newName.trim()
                if (clean.isNotEmpty()) {
                    scope.launch {
                        runCatching { repo.renameAttachment(attachmentId, clean) }
                            .onSuccess { onRename(clean) }
                            .onFailure { err ->
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.audio_rename_failed, err.message ?: ""),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                    }
                }
                showRenameDialog = false
            },
            onDismiss = { showRenameDialog = false }
        )
    }
}

@Composable
private fun AudioRenameDialog(
    initialName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var value by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.audio_rename)) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                label = { Text(stringResource(R.string.audio_rename_hint)) }
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(value) },
                enabled = value.trim().isNotEmpty()
            ) {
                Text(stringResource(R.string.apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

/** Compact visual used in read-only preview for audio blocks. */
@Composable
fun AudioBlockPreview(
    attachment: AttachmentItem?,
    attachmentId: String,
    repo: VaultRepository,
    modifier: Modifier = Modifier
) {
    AudioBlockPlayer(
        attachment = attachment,
        attachmentId = attachmentId,
        repo = repo,
        locked = false,
        modifier = modifier
    )
}
