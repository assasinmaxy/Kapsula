package app.kapsula.ui

import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** Records a voice note to a cache file using MediaRecorder. */
class AudioRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAtMs: Long = 0L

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
        return file
    }

    /** Stops recording and returns the recorded file, or null on failure. */
    fun stop(): File? {
        val mr = recorder ?: return null
        recorder = null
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
        runCatching { mr.stop() }
        runCatching { mr.release() }
        outputFile?.delete()
        outputFile = null
    }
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

/**
 * Voice-note block player. Loads the decrypted attachment into a private cache
 * file on first play, plays it with MediaPlayer, and releases resources on dispose.
 */
@Composable
fun AudioBlockPlayer(
    attachment: AttachmentItem?,
    attachmentId: String,
    repo: VaultRepository,
    locked: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var durationMs by remember { mutableStateOf(0L) }
    var missing by remember { mutableStateOf(false) }

    fun releasePlayer() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        playing = false
    }

    DisposableEffect(attachmentId) {
        onDispose { releasePlayer() }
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
                }
                player = mp
                mp.start()
                playing = true
            }.onFailure {
                missing = true
            }
        }
    }

    val colors = MaterialTheme.colorScheme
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
        Spacer(Modifier.width(KapsulaDimens.space2))
        Icon(
            Icons.Default.Mic,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(KapsulaDimens.space2))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = attachment?.fileName ?: stringResource(R.string.fmt_audio),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = when {
                    missing -> stringResource(R.string.audio_missing)
                    loading -> stringResource(R.string.loading)
                    durationMs > 0L -> formatAudioDuration(durationMs)
                    else -> stringResource(R.string.fmt_audio)
                },
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant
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
