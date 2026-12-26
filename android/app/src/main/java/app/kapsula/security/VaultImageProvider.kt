package app.kapsula.security

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import app.kapsula.KapsulaApp
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.Arrays

/**
 * Non-exported provider that streams one decrypted attachment (never more)
 * for a short-lived token. An external viewer receives only
 * `content://<pkg>.vaultimage/attachment/<token>`, never a filesystem path
 * and never access to any other attachment.
 */
class VaultImageProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    private fun appContext(): Context = requireNotNull(context)

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("Read-only provider")
        val entry = resolveEntry(uri) ?: throw FileNotFoundException("Unknown or expired token")
        val ctx = appContext()
        val repository = repositoryResolver?.invoke(ctx)
            ?: (ctx.applicationContext as? KapsulaApp)?.repository
            ?: throw FileNotFoundException("Application not initialized")
        val bytes = repository.loadAttachmentBytesBlocking(entry.attachmentId)
            ?: throw FileNotFoundException("Attachment unavailable")
        val pipe = ParcelFileDescriptor.createPipe()
        val readEnd = pipe[0]
        val writeEnd = pipe[1]
        Thread(
            {
                try {
                    ParcelFileDescriptor.AutoCloseOutputStream(writeEnd).use { out ->
                        out.write(bytes)
                        out.flush()
                    }
                } catch (_: IOException) {
                    // Viewer closed the pipe early.
                } finally {
                    Arrays.fill(bytes, 0)
                    runCatching { writeEnd.close() }
                }
            },
            "VaultImageProvider-pipe"
        ).apply {
            isDaemon = true
            start()
        }
        return readEnd
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        val entry = resolveEntry(uri) ?: return null
        val cols = projection?.takeIf { it.isNotEmpty() }
            ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val cursor = MatrixCursor(cols)
        val row = cols.map { col ->
            when (col) {
                OpenableColumns.DISPLAY_NAME -> entry.fileName
                OpenableColumns.SIZE -> 0L
                else -> null
            }
        }.toTypedArray()
        cursor.addRow(row)
        return cursor
    }

    override fun getType(uri: Uri): String = resolveEntry(uri)?.mimeType ?: "application/octet-stream"

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException("Read-only provider")

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("Read-only provider")

    override fun update(
        uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?
    ): Int = throw UnsupportedOperationException("Read-only provider")

    private fun resolveEntry(uri: Uri): SharedMediaTokens.Entry? {
        val token = uri.lastPathSegment ?: return null
        return SharedMediaTokens.resolve(token)
    }

    companion object {
        /** Test seam allowing a repository instance to be supplied without an Application. */
        @Volatile
        var repositoryResolver: ((Context) -> app.kapsula.data.repo.VaultRepository?)? = null

        /** Removes any decrypted temp files left by external viewing. */
        fun clearSharedCache(context: Context) {
            runCatching {
                File(context.cacheDir, "shared_media").deleteRecursively()
            }
        }
    }
}
