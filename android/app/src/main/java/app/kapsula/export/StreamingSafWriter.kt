package app.kapsula.export

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * Streams plaintext bytes into a user-chosen SAF destination without ever
 * buffering the whole file in memory. If the copy fails or is cancelled the
 * partially written document is deleted, so no half-written plaintext is left
 * in the destination.
 */
object StreamingSafWriter {

    /**
     * Copies from [source] into a destination abstraction. [onProgress] reports
     * total bytes written. On failure the partially written destination is
     * discarded via [cleanup] before the error propagates.
     */
    suspend fun copyTo(
        source: InputStream,
        openOutput: () -> OutputStream?,
        cleanup: () -> Unit,
        onProgress: (Long) -> Unit = {}
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            var total = 0L
            var opened = false
            try {
                val out = openOutput() ?: error("Cannot open destination for writing")
                opened = true
                out.use { stream ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        stream.write(buffer, 0, read)
                        total += read
                        onProgress(total)
                    }
                    stream.flush()
                }
                total
            } catch (t: Throwable) {
                if (opened) runCatching { cleanup() }
                throw t
            } finally {
                runCatching { source.close() }
            }
        }
    }

    /** Streams [source] to the SAF document identified by [targetUri]. */
    suspend fun copyStream(
        context: Context,
        targetUri: Uri,
        source: InputStream,
        onProgress: (Long) -> Unit = {}
    ): Result<Long> {
        val resolver = context.contentResolver
        return copyTo(
            source = source,
            openOutput = {
                resolver.openOutputStream(targetUri, "wt") ?: resolver.openOutputStream(targetUri)
            },
            cleanup = { runCatching { resolver.delete(targetUri, null, null) } },
            onProgress = onProgress
        )
    }

    /** Writes [bytes] to the SAF document identified by [targetUri]. */
    suspend fun writeBytes(
        context: Context,
        targetUri: Uri,
        bytes: ByteArray
    ): Result<Long> = copyStream(context, targetUri, bytes.inputStream())

    /** Writes [bytes] to a plain file, deleting the file if anything fails. */
    suspend fun writeToFile(file: File, bytes: ByteArray): Result<Long> = copyTo(
        source = bytes.inputStream(),
        openOutput = { file.outputStream() },
        cleanup = { file.delete() }
    )

    /** Writes [bytes] to an in-memory sink (used for tests and small exports). */
    suspend fun writeToStream(bytes: ByteArray, sink: OutputStream): Result<Long> = copyTo(
        source = bytes.inputStream(),
        openOutput = { sink },
        cleanup = {}
    )
}
