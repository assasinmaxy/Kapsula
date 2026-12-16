package app.kapsula.export

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object SafeFileSaver {

    suspend fun writeBytesToUri(context: Context, uri: Uri, bytes: ByteArray): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val stream = context.contentResolver.openOutputStream(uri, "wt")
                    ?: context.contentResolver.openOutputStream(uri)
                    ?: error("Cannot open output stream for selected file")
                stream.use { out ->
                    out.write(bytes)
                    out.flush()
                }
            }
        }

    /**
     * Fallback when system SAF picker (ACTION_CREATE_DOCUMENT) is unavailable or fails.
     * On Android 10+ (API 29+), writes directly to public Downloads without needing permissions.
     * On Android 8-9, writes to the app's external Documents directory.
     */
    suspend fun saveToDownloadsFallback(
        context: Context,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Failed to create file in Downloads")
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                    out.flush()
                } ?: error("Failed to write file in Downloads")
                "Downloads/$fileName"
            } else {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
                dir.mkdirs()
                val outFile = File(dir, fileName)
                outFile.writeBytes(bytes)
                outFile.absolutePath
            }
        }
    }
}
