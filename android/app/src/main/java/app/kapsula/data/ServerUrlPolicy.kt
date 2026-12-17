package app.kapsula.data

/**
 * Cleartext (HTTP) policy for the sync server.
 *
 * HTTPS is enforced for any non-local address. Plain HTTP remains allowed only
 * for loopback and private LAN addresses, where self-hosted servers usually
 * run without TLS (e.g. http://192.168.1.10:8080).
 */
object ServerUrlPolicy {

    private val LAN_172_16_31 = Regex("^172\\.(1[6-9]|2[0-9]|3[01])\\.")

    fun isLocalHostName(host: String): Boolean {
        val h = host.lowercase().trimEnd('.')
        return h == "localhost" || h == "127.0.0.1" || h == "::1" ||
            h.endsWith(".local") ||
            h.startsWith("192.168.") ||
            h.startsWith("10.") ||
            LAN_172_16_31.containsMatchIn(h)
    }

    fun isLocalServerUrl(url: String): Boolean {
        val clean = url.trim()
        if (clean.isEmpty()) return false
        if (clean.startsWith("https://", ignoreCase = true)) return true
        if (!clean.startsWith("http://", ignoreCase = true)) return false
        val host = clean.substringAfter("://").substringBefore('/').substringBefore(':')
        return isLocalHostName(host)
    }

    /** Returns null when the URL is allowed, or a stable error token otherwise. */
    fun policyError(url: String): String? {
        val clean = url.trim()
        if (clean.isEmpty()) return null
        return if (isLocalServerUrl(clean)) null else "http_non_local"
    }
}
