package app.kapsula.data

data class SelfHostedServerAddress(
    val host: String,
    val port: String
)

/**
 * Strict HTTPS-only transport policy and URL helpers for the sync server.
 *
 * Cleartext HTTP is disabled everywhere, including localhost and LAN addresses.
 * Self-hosted ("My server") connections always use HTTPS with a default port
 * of 9443 when the user leaves the port field blank.
 */
object ServerUrlPolicy {

    const val DEFAULT_SELF_HOSTED_PORT = 9443

    private val LAN_172_16_31 = Regex("^172\\.(1[6-9]|2[0-9]|3[01])\\.")
    private val SCHEME_PREFIX = Regex("^https?://", RegexOption.IGNORE_CASE)

    fun isLocalHostName(host: String): Boolean {
        val h = host.lowercase().trimEnd('.')
        return h == "localhost" || h == "127.0.0.1" || h == "::1" ||
            h.endsWith(".local") ||
            h.startsWith("192.168.") ||
            h.startsWith("10.") ||
            LAN_172_16_31.containsMatchIn(h)
    }

    /**
     * Kept for API compatibility. Under the strict HTTPS-only policy, only `https://`
     * URLs with a non-empty host return `true`; all `http://` URLs (including localhost,
     * loopback, `.local`, and private LAN ranges) return `false`.
     */
    fun isLocalServerUrl(url: String): Boolean {
        val clean = url.trim()
        if (!clean.startsWith("https://", ignoreCase = true)) return false
        val authority = clean.substringAfter("://")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .trim()
        val host = if (authority.startsWith("[")) {
            authority.substringBefore(']', "").removePrefix("[").trim()
        } else {
            authority.substringBefore(':').trim()
        }
        return host.isNotEmpty()
    }

    /** Returns null when the URL is blank or uses HTTPS with a non-empty host, or a stable error token otherwise. */
    fun policyError(url: String): String? {
        val clean = url.trim()
        if (clean.isEmpty()) return null
        return if (isLocalServerUrl(clean)) null else "http_non_local"
    }

    /** Returns true if [rawPort] is empty (use default) or a valid TCP port (1..65535). */
    fun isValidSelfHostedPort(rawPort: String): Boolean {
        val trimmed = rawPort.trim()
        if (trimmed.isEmpty()) return true
        val port = trimmed.toIntOrNull() ?: return false
        return port in 1..65535
    }

    /**
     * Parses a saved or pasted server address (with or without `http://` / `https://`,
     * optional `:port`, and optional trailing path) into clean host and port fields.
     *
     * Default port 9443 is returned as empty string so the optional port field shows
     * its default placeholder cleanly.
     */
    fun parseSelfHostedServerUrl(raw: String): SelfHostedServerAddress {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return SelfHostedServerAddress("", "")
        val withoutScheme = trimmed.replaceFirst(SCHEME_PREFIX, "")
        val authority = withoutScheme
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .trim()
        if (authority.isEmpty()) return SelfHostedServerAddress("", "")

        val host: String
        val rawPortPart: String
        if (authority.startsWith("[")) {
            val closeIdx = authority.indexOf(']')
            if (closeIdx > 0) {
                host = authority.substring(1, closeIdx).trim()
                val rest = authority.substring(closeIdx + 1).trim()
                rawPortPart = if (rest.startsWith(":")) rest.substring(1).trim() else ""
            } else {
                host = authority.trim('[', ']')
                rawPortPart = ""
            }
        } else if (authority.count { it == ':' } == 1) {
            host = authority.substringBefore(':').trim()
            rawPortPart = authority.substringAfter(':').trim()
        } else {
            host = authority
            rawPortPart = ""
        }

        val normalizedPort = rawPortPart.toIntOrNull()
            ?.takeIf { it in 1..65535 && it != DEFAULT_SELF_HOSTED_PORT }
            ?.toString()
            ?: ""

        return SelfHostedServerAddress(host = host, port = normalizedPort)
    }

    /**
     * Builds an `https://` URL for the self-hosted server from separate host/IP and
     * optional port inputs. Strips any pasted `http://` or `https://` scheme and
     * returns an empty string when host is blank or port is invalid.
     */
    fun buildSelfHostedServerUrl(rawHost: String, rawPort: String = ""): String {
        val parsed = parseSelfHostedServerUrl(rawHost)
        if (parsed.host.isBlank()) return ""

        val trimmedPort = rawPort.trim()
        val effectivePort = when {
            trimmedPort.isNotEmpty() -> {
                val parsedPort = trimmedPort.toIntOrNull() ?: return ""
                if (parsedPort !in 1..65535) return ""
                parsedPort
            }
            parsed.port.isNotEmpty() -> parsed.port.toInt()
            else -> DEFAULT_SELF_HOSTED_PORT
        }

        val formattedHost = if (parsed.host.contains(':') && !parsed.host.startsWith("[")) {
            "[${parsed.host}]"
        } else {
            parsed.host
        }
        return "https://$formattedHost:$effectivePort"
    }

    /**
     * Normalizes any stored or pasted self-hosted URL (`http://`, `https://`, or bare
     * `host[:port]`) to `https://host:port`. Returns empty string for blank/invalid input.
     */
    fun normalizeSelfHostedUrl(raw: String): String = buildSelfHostedServerUrl(raw, "")
}
