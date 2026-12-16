package app.kapsula.security

import android.content.Context
import android.net.Uri
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Registry of short-lived, unguessable tokens that grant read-only access to a
 * single decrypted attachment through [VaultImageProvider]. Tokens are never
 * persisted and expire after two minutes.
 */
object SharedMediaTokens {
    const val AUTHORITY_SUFFIX = ".vaultimage"
    const val TTL_MS = 120_000L

    data class Entry(
        val attachmentId: String,
        val mimeType: String,
        val fileName: String,
        val expiresAt: Long
    )

    private val tokens = ConcurrentHashMap<String, Entry>()

    fun issue(attachmentId: String, mimeType: String, fileName: String): String {
        purgeExpired()
        val token = UUID.randomUUID().toString().replace("-", "")
        tokens[token] = Entry(attachmentId, mimeType, fileName, System.currentTimeMillis() + TTL_MS)
        return token
    }

    fun resolve(token: String): Entry? {
        val entry = tokens[token] ?: return null
        if (entry.expiresAt < System.currentTimeMillis()) {
            tokens.remove(token)
            return null
        }
        return entry
    }

    fun revoke(token: String) {
        tokens.remove(token)
    }

    fun revokeAll() {
        tokens.clear()
    }

    fun purgeExpired(nowMs: Long = System.currentTimeMillis()): Int {
        var removed = 0
        val iterator = tokens.entries.iterator()
        while (iterator.hasNext()) {
            val e = iterator.next()
            if (e.value.expiresAt <= nowMs) {
                iterator.remove()
                removed++
            }
        }
        return removed
    }

    fun buildUri(context: Context, token: String): Uri =
        Uri.Builder()
            .scheme("content")
            .authority(context.packageName + AUTHORITY_SUFFIX)
            .appendPath("attachment")
            .appendPath(token)
            .build()
}
