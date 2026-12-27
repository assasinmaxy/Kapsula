package app.kapsula.crypto

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import app.kapsula.BuildConfig
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class CryptoManager(
    context: Context,
    private val useKeyStore: Boolean = true
) {

    private val prefs = context.getSharedPreferences("kapsula_secure_prefs", Context.MODE_PRIVATE)
    private val keyStoreAlias = "kapsula_master_wrap_key"
    private val random = SecureRandom()

    @Volatile
    private var cachedMasterKey: ByteArray? = null

    fun isInitialized(): Boolean = prefs.contains(KEY_WRAPPED_MASTER) && prefs.contains(KEY_PIN_HASH)

    fun hasMasterKey(): Boolean = prefs.contains(KEY_WRAPPED_MASTER) || cachedMasterKey != null

    /** True when the unwrapped master key is currently held in memory. */
    fun isKeyLoaded(): Boolean = cachedMasterKey != null

    fun generateAndSaveNewMasterKey(): String {
        val rawKey = ByteArray(32)
        random.nextBytes(rawKey)
        try {
            saveMasterKeyBytes(rawKey)
            return encodeExportKey(rawKey)
        } finally {
            Arrays.fill(rawKey, 0)
        }
    }

    /**
     * Imports either:
     * - Plaintext legacy key: `KAPSULA-1-<base64url>`
     * - Password-protected OpenSSL key: `KAPSULA-ENC-1-<base64>` or raw OpenSSL `U2FsdGVkX1...`
     *   (requires [password] to decrypt)
     */
    fun importMasterKey(exportedKey: String, password: String? = null): Boolean {
        val candidate = OpenSslCrypto.extractKeyLine(exportedKey)
        val rawKeyString = if (OpenSslCrypto.isEncryptedKeyFormat(candidate)) {
            if (password.isNullOrEmpty()) return false
            val decrypted = runCatching {
                OpenSslCrypto.decryptFromBase64(candidate, password)
            }.getOrNull() ?: return false
            OpenSslCrypto.extractKeyLine(decrypted)
        } else {
            candidate
        }
        val raw = decodeExportKey(rawKeyString) ?: return false
        if (raw.size != 32) {
            Arrays.fill(raw, 0)
            return false
        }
        try {
            saveMasterKeyBytes(raw)
            if (!password.isNullOrEmpty()) {
                setVaultPassword(password)
            }
            return true
        } finally {
            Arrays.fill(raw, 0)
        }
    }

    fun exportMasterKey(): String? {
        val raw = getMasterKeyBytes() ?: return null
        return encodeExportKey(raw)
    }

    /**
     * Exports the master key protected with [password] using OpenSSL-compatible
     * AES-256-CBC + PBKDF2-HMAC-SHA256 (600,000 iterations).
     */
    fun exportPasswordProtectedKey(password: String): String? {
        require(password.isNotEmpty()) { "Password must not be empty" }
        val plainKey = exportMasterKey() ?: return null
        val currentVaultPass = getVaultPassword()
        if (currentVaultPass == password) {
            prefs.getString(KEY_CACHED_PROTECTED_KEY, null)?.let { cached ->
                if (cached.startsWith(OpenSslCrypto.ENCRYPTED_KEY_PREFIX)) {
                    return cached
                }
            }
        }
        val encB64 = OpenSslCrypto.encryptToBase64(plainKey, password)
        val token = "${OpenSslCrypto.ENCRYPTED_KEY_PREFIX}$encB64"
        if (currentVaultPass == password) {
            prefs.edit().putString(KEY_CACHED_PROTECTED_KEY, token).apply()
        }
        return token
    }

    /**
     * Returns a stable exported key string for the current vault state:
     * cached `KAPSULA-ENC-1-...` when a vault password is set, or `KAPSULA-1-...` otherwise.
     */
    fun getStableExportedKey(): String? {
        val pass = getVaultPassword()
        return if (!pass.isNullOrEmpty()) {
            exportPasswordProtectedKey(pass)
        } else {
            exportMasterKey()
        }
    }

    /**
     * Formats a clean text file containing the password-protected key (`KAPSULA-ENC-1-...`)
     * on the first line, followed by a concise OpenSSL command for advanced users.
     */
    fun buildKeyBackupFileContent(
        password: String?,
        precomputedKey: String? = null
    ): String? {
        return if (!password.isNullOrBlank()) {
            val token = precomputedKey
                ?.trim()
                ?.takeIf { it.startsWith(OpenSslCrypto.ENCRYPTED_KEY_PREFIX) }
                ?: exportPasswordProtectedKey(password)
                ?: return null
            buildString {
                appendLine(token)
                appendLine()
                appendLine("# Advanced: open the database without the app (requires your vault password and this file):")
                appendLine("# PASSWORD=\"your_vault_password\"")
                appendLine("# KEY=\$(grep -m1 '^KAPSULA-ENC-1-' kapsula-key.enc.txt | sed 's/^KAPSULA-ENC-1-//' | base64 -d | openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -md sha256 -pass pass:\"\$PASSWORD\")")
                appendLine("# openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -md sha256 -pass pass:\"\$PASSWORD\" -in kapsula-vault.enc | openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -md sha256 -pass pass:\"\$KEY\" -out kapsula-vault.json")
            }
        } else {
            val plainKey = precomputedKey
                ?.trim()
                ?.takeIf { it.startsWith(KEY_PREFIX) }
                ?: exportMasterKey()
                ?: return null
            buildString {
                appendLine(plainKey)
            }
        }
    }

    /**
     * Formats a concise, user-friendly email body with the clearly highlighted key token
     * and a separate section at the bottom for advanced users who want to decrypt the
     * database archive without the app using OpenSSL.
     */
    fun buildKeyBackupEmailBody(
        context: Context,
        password: String?,
        precomputedKey: String? = null
    ): String? {
        return if (!password.isNullOrBlank()) {
            val token = precomputedKey
                ?.trim()
                ?.takeIf { it.startsWith(OpenSslCrypto.ENCRYPTED_KEY_PREFIX) }
                ?: exportPasswordProtectedKey(password)
                ?: return null
            context.getString(app.kapsula.R.string.key_backup_email_body, token)
        } else {
            val plainKey = precomputedKey
                ?.trim()
                ?.takeIf { it.startsWith(KEY_PREFIX) }
                ?: exportMasterKey()
                ?: return null
            context.getString(app.kapsula.R.string.key_backup_email_body_plain, plainKey)
        }
    }

    fun isValidVaultPassword(password: String): Boolean =
        password.trim().length >= MIN_VAULT_PASSWORD_LENGTH

    /**
     * Returns the mandatory user vault password required for the outer encryption layer
     * of OpenSSL database archives. Never falls back to the master key, so an archive
     * cannot be decrypted without the password even if the master key is known.
     */
    fun getRequiredVaultPassword(): String? = getVaultPassword()?.takeIf { it.isNotEmpty() }

    fun hasVaultPassword(): Boolean = !getVaultPassword().isNullOrEmpty()

    fun setVaultPassword(password: String?) {
        if (password.isNullOrEmpty()) {
            prefs.edit()
                .remove(KEY_WRAPPED_VAULT_PASS)
                .remove(KEY_WRAPPED_VAULT_PASS_IV)
                .remove(KEY_CACHED_PROTECTED_KEY)
                .apply()
            return
        }
        val plainBytes = password.toByteArray(Charsets.UTF_8)
        try {
            if (!useKeyStore) {
                val key = getMasterKeyBytes()
                    ?: throw IllegalStateException("Vault master key is unavailable to protect password")
                val enc = encryptBytesWithKey(plainBytes, key)
                prefs.edit()
                    .putString(KEY_WRAPPED_VAULT_PASS, Base64.encodeToString(enc, Base64.NO_WRAP))
                    .putString(KEY_WRAPPED_VAULT_PASS_IV, "master")
                    .remove(KEY_CACHED_PROTECTED_KEY)
                    .apply()
                return
            }
            val wrapKey = getOrCreateKeyStoreKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, wrapKey)
            val iv = cipher.iv
            val wrapped = cipher.doFinal(plainBytes)
            prefs.edit()
                .putString(KEY_WRAPPED_VAULT_PASS, Base64.encodeToString(wrapped, Base64.NO_WRAP))
                .putString(KEY_WRAPPED_VAULT_PASS_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
                .remove(KEY_CACHED_PROTECTED_KEY)
                .apply()
        } finally {
            Arrays.fill(plainBytes, 0)
        }
    }

    fun getVaultPassword(): String? {
        val wrappedB64 = prefs.getString(KEY_WRAPPED_VAULT_PASS, null) ?: return null
        val ivB64 = prefs.getString(KEY_WRAPPED_VAULT_PASS_IV, null) ?: return null
        return runCatching {
            if (!useKeyStore) {
                if (ivB64 != "master") return null
                val raw = Base64.decode(wrappedB64, Base64.NO_WRAP)
                val key = getMasterKeyBytes() ?: return null
                String(decryptBytesWithKey(raw, key), Charsets.UTF_8)
            } else {
                val wrapped = Base64.decode(wrappedB64, Base64.NO_WRAP)
                val iv = Base64.decode(ivB64, Base64.NO_WRAP)
                val wrapKey = getOrCreateKeyStoreKey()
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, wrapKey, GCMParameterSpec(128, iv))
                String(cipher.doFinal(wrapped), Charsets.UTF_8)
            }
        }.getOrNull()
    }

    fun getVaultId(): String {
        val raw = getMasterKeyBytes() ?: return ""
        val digest = MessageDigest.getInstance("SHA-256").apply {
            update(raw)
            update(":kapsula-vault-id".toByteArray(Charsets.UTF_8))
        }.digest()
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun encrypt(plainText: String): String {
        val key = getMasterKeyBytes() ?: error("Master key is not initialized")
        val combined = encryptBytesWithKey(plainText.toByteArray(Charsets.UTF_8), key)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    fun decrypt(cipherTextB64: String): String {
        val key = getMasterKeyBytes() ?: error("Master key is not initialized")
        val combined = Base64.decode(cipherTextB64, Base64.NO_WRAP)
        val plain = decryptBytesWithKey(combined, key)
        return String(plain, Charsets.UTF_8)
    }

    fun encryptBytes(plainBytes: ByteArray): ByteArray {
        val key = getMasterKeyBytes() ?: error("Master key is not initialized")
        return encryptBytesWithKey(plainBytes, key)
    }

    fun decryptBytes(cipherBytes: ByteArray): ByteArray {
        val key = getMasterKeyBytes() ?: error("Master key is not initialized")
        return decryptBytesWithKey(cipherBytes, key)
    }

    private fun encryptBytesWithKey(plainBytes: ByteArray, key: ByteArray): ByteArray {
        val iv = ByteArray(12)
        random.nextBytes(iv)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(plainBytes)
        val combined = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
        return combined
    }

    private fun decryptBytesWithKey(combined: ByteArray, key: ByteArray): ByteArray {
        require(combined.size > 12) { "Invalid ciphertext" }
        val iv = combined.copyOfRange(0, 12)
        val encrypted = combined.copyOfRange(12, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        return cipher.doFinal(encrypted)
    }

    fun setPin(pin: String) {
        val salt = ByteArray(16)
        random.nextBytes(salt)
        val hash = hashPinPbkdf2(pin, salt)
        prefs.edit()
            .putString(KEY_PIN_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_PIN_HASH, hash)
            .putInt(KEY_PIN_ALGO_VERSION, PIN_ALGO_PBKDF2_V2)
            .putInt(KEY_FAILED_PIN_ATTEMPTS, 0)
            .putLong(KEY_PIN_LOCKOUT_UNTIL, 0L)
            .putInt(KEY_PIN_LOCKOUT_LEVEL, 0)
            .apply()
    }

    fun getPinLockoutRemainingSeconds(nowMs: Long = System.currentTimeMillis()): Long {
        val until = prefs.getLong(KEY_PIN_LOCKOUT_UNTIL, 0L)
        if (until <= nowMs) return 0L
        return ((until - nowMs) + 999L) / 1000L
    }

    fun verifyPin(pin: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (pin.isEmpty()) return false
        if (getPinLockoutRemainingSeconds(nowMs) > 0L) return false
        val saltB64 = prefs.getString(KEY_PIN_SALT, null) ?: return false
        val expectedB64 = prefs.getString(KEY_PIN_HASH, null) ?: return false
        val salt = Base64.decode(saltB64, Base64.NO_WRAP)
        val expectedBytes = Base64.decode(expectedB64, Base64.NO_WRAP)
        val version = prefs.getInt(KEY_PIN_ALGO_VERSION, PIN_ALGO_LEGACY_V1)

        val actualB64 = if (version >= PIN_ALGO_PBKDF2_V2) {
            hashPinPbkdf2(pin, salt)
        } else {
            hashPinLegacySha256(pin, salt)
        }
        val actualBytes = Base64.decode(actualB64, Base64.NO_WRAP)
        val matched = MessageDigest.isEqual(actualBytes, expectedBytes)
        if (matched) {
            // Transparently upgrade legacy SHA-256 PIN hash to PBKDF2-HMAC-SHA256
            if (version < PIN_ALGO_PBKDF2_V2) {
                setPin(pin)
            } else {
                prefs.edit()
                    .putInt(KEY_FAILED_PIN_ATTEMPTS, 0)
                    .putLong(KEY_PIN_LOCKOUT_UNTIL, 0L)
                    .putInt(KEY_PIN_LOCKOUT_LEVEL, 0)
                    .apply()
            }
        } else {
            val attempts = prefs.getInt(KEY_FAILED_PIN_ATTEMPTS, 0) + 1
            val editor = prefs.edit().putInt(KEY_FAILED_PIN_ATTEMPTS, attempts)
            if (attempts >= MAX_PIN_ATTEMPTS_BEFORE_LOCKOUT) {
                val level = prefs.getInt(KEY_PIN_LOCKOUT_LEVEL, 0)
                val duration = PIN_LOCKOUT_DURATIONS_MS[level.coerceIn(0, PIN_LOCKOUT_DURATIONS_MS.lastIndex)]
                editor.putLong(KEY_PIN_LOCKOUT_UNTIL, nowMs + duration)
                editor.putInt(KEY_PIN_LOCKOUT_LEVEL, level + 1)
                editor.putInt(KEY_FAILED_PIN_ATTEMPTS, 0)
            }
            editor.apply()
        }
        return matched
    }

    fun clearCachedKey() {
        cachedMasterKey?.let { Arrays.fill(it, 0) }
        cachedMasterKey = null
    }

    var biometricEnabled: Boolean
        get() = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_BIOMETRIC_ENABLED, value).apply()

    var biometryOnly: Boolean
        get() = prefs.getBoolean(KEY_BIOMETRY_ONLY, false)
        set(value) = prefs.edit().putBoolean(KEY_BIOMETRY_ONLY, value).apply()

    var biometryOnlyOnboardingAsked: Boolean
        get() = prefs.getBoolean(KEY_BIOMETRY_ONLY_ONBOARDING_ASKED, false)
        set(value) = prefs.edit().putBoolean(KEY_BIOMETRY_ONLY_ONBOARDING_ASKED, value).apply()

    var backupLimit: Int
        get() = prefs.getInt(KEY_BACKUP_LIMIT, 3).coerceIn(1, 50)
        set(value) = prefs.edit().putInt(KEY_BACKUP_LIMIT, value.coerceIn(1, 50)).apply()

    var syncMode: String
        get() {
            val saved = prefs.getString(KEY_SYNC_MODE, null)
            if (saved == SYNC_MODE_OFF || saved == SYNC_MODE_SELF || saved == SYNC_MODE_CLOUD) {
                return saved
            }
            return if (syncEnabled && serverUrl.isNotBlank()) SYNC_MODE_SELF else SYNC_MODE_OFF
        }
        set(value) {
            val normalized = when (value) {
                SYNC_MODE_SELF, SYNC_MODE_CLOUD -> value
                else -> SYNC_MODE_OFF
            }
            prefs.edit().putString(KEY_SYNC_MODE, normalized).apply()
        }

    /**
     * Whether self-hosted sync is turned on by the user. Independent from
     * [cloudSyncEnabled]; both can be enabled at the same time.
     *
     * Legacy migration: if a user previously selected the single self-hosted
     * mode via [syncMode], treat it as enabled on first read.
     */
    var selfHostedSyncEnabled: Boolean
        get() {
            if (prefs.contains(KEY_SELF_HOSTED_SYNC_ENABLED)) {
                return prefs.getBoolean(KEY_SELF_HOSTED_SYNC_ENABLED, false)
            }
            return syncMode == SYNC_MODE_SELF
        }
        set(value) {
            val wasEnabled = selfHostedSyncEnabled
            prefs.edit().putBoolean(KEY_SELF_HOSTED_SYNC_ENABLED, value).apply()
            if (value && !wasEnabled) {
                selfHostedEnabledAt = System.currentTimeMillis()
            }
            // Keep legacy [syncMode] coherent for code paths that still read it.
            val cloudOn = cloudSyncEnabled
            val newMode = when {
                cloudOn -> SYNC_MODE_CLOUD
                value -> SYNC_MODE_SELF
                else -> SYNC_MODE_OFF
            }
            prefs.edit().putString(KEY_SYNC_MODE, newMode).apply()
        }

    /**
     * Whether Kapsula Cloud sync is turned on by the user. Independent from
     * [selfHostedSyncEnabled]; both can be enabled at the same time.
     *
     * Legacy migration: if a user previously selected the single cloud mode
     * via [syncMode], treat it as enabled on first read.
     */
    var cloudSyncEnabled: Boolean
        get() {
            if (prefs.contains(KEY_CLOUD_SYNC_ENABLED)) {
                return prefs.getBoolean(KEY_CLOUD_SYNC_ENABLED, false)
            }
            return syncMode == SYNC_MODE_CLOUD
        }
        set(value) {
            val wasEnabled = cloudSyncEnabled
            prefs.edit().putBoolean(KEY_CLOUD_SYNC_ENABLED, value).apply()
            if (value && !wasEnabled) {
                cloudEnabledAt = System.currentTimeMillis()
            }
            // Keep legacy [syncMode] coherent for code paths that still read it.
            val newMode = when {
                value && selfHostedSyncEnabled -> SYNC_MODE_SELF
                value -> SYNC_MODE_CLOUD
                selfHostedSyncEnabled -> SYNC_MODE_SELF
                else -> SYNC_MODE_OFF
            }
            prefs.edit().putString(KEY_SYNC_MODE, newMode).apply()
        }

    var cloudDeviceToken: String
        get() = getProtectedString(KEY_CLOUD_DEVICE_TOKEN)
        set(value) = putProtectedString(KEY_CLOUD_DEVICE_TOKEN, value.trim())

    var cloudDeviceId: String
        get() = prefs.getString(KEY_CLOUD_DEVICE_ID, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CLOUD_DEVICE_ID, value.trim()).apply()

    var cloudEmail: String
        get() = prefs.getString(KEY_CLOUD_EMAIL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CLOUD_EMAIL, value.trim()).apply()

    var cloudDeviceName: String
        get() {
            val saved = prefs.getString(KEY_CLOUD_DEVICE_NAME, null)
            if (!saved.isNullOrBlank()) return saved
            return Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android"
        }
        set(value) = prefs.edit().putString(KEY_CLOUD_DEVICE_NAME, value.trim()).apply()

    var cloudCursor: String
        get() = prefs.getString(KEY_CLOUD_CURSOR, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CLOUD_CURSOR, value).apply()

    var cloudSyncIdentity: String
        get() = prefs.getString(KEY_CLOUD_SYNC_IDENTITY, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CLOUD_SYNC_IDENTITY, value).apply()

    var cloudLastSyncAt: Long
        get() = prefs.getLong(KEY_CLOUD_LAST_SYNC_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_CLOUD_LAST_SYNC_AT, value).apply()

    val cloudServerUrl: String
        get() = DEFAULT_CLOUD_SERVER_URL

    fun isSelfHostedSyncConfigured(): Boolean =
        selfHostedSyncEnabled && serverUrl.isNotBlank()

    fun isCloudSyncConfigured(): Boolean =
        cloudSyncEnabled && cloudDeviceToken.isNotBlank()

    fun isSyncConfigured(): Boolean = isSelfHostedSyncConfigured() || isCloudSyncConfigured()

    fun isSelfHostedSyncActive(): Boolean = isSelfHostedSyncConfigured()
    fun isCloudSyncActive(): Boolean = isCloudSyncConfigured()

    /** Stable identity string for enabled sync sources (used to invalidate cached push tokens). */
    fun syncSourceIdentity(): String {
        val parts = buildList {
            if (selfHostedSyncEnabled) add("self")
            if (cloudSyncEnabled) add("cloud")
        }
        return parts.joinToString("+").ifEmpty { SYNC_MODE_OFF }
    }

    fun clearCloudAuth() {
        prefs.edit()
            .remove(KEY_CLOUD_DEVICE_TOKEN)
            .remove(KEY_CLOUD_DEVICE_ID)
            .remove(KEY_CLOUD_EMAIL)
            .remove(KEY_CLOUD_CURSOR)
            .remove(KEY_CLOUD_LAST_SYNC_AT)
            .apply()
    }

    var syncEnabled: Boolean
        get() = prefs.getBoolean(KEY_SYNC_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_SYNC_ENABLED, value).apply()

    var serverUrl: String
        get() {
            val saved = prefs.getString(KEY_SERVER_URL, "") ?: ""
            return if (saved.isBlank()) "" else app.kapsula.data.ServerUrlPolicy.normalizeSelfHostedUrl(saved)
        }
        set(value) {
            val normalized = app.kapsula.data.ServerUrlPolicy.normalizeSelfHostedUrl(value)
            prefs.edit().putString(KEY_SERVER_URL, normalized).apply()
        }

    var serverToken: String
        get() = getProtectedString(KEY_SERVER_TOKEN)
        set(value) = putProtectedString(KEY_SERVER_TOKEN, value.trim())

    var lastSyncTime: Long
        get() = prefs.getLong(KEY_LAST_SYNC, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_SYNC, value).apply()

    // --- Per-source sync health tracking (for the K/s title indicators) ---

    var selfHostedLastSuccessAt: Long
        get() = prefs.getLong(KEY_SELF_LAST_SUCCESS_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_SELF_LAST_SUCCESS_AT, value).apply()

    var selfHostedLastErrorAt: Long
        get() = prefs.getLong(KEY_SELF_LAST_ERROR_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_SELF_LAST_ERROR_AT, value).apply()

    var selfHostedConsecutiveFailures: Int
        get() = prefs.getInt(KEY_SELF_CONSECUTIVE_FAILURES, 0)
        set(value) = prefs.edit().putInt(KEY_SELF_CONSECUTIVE_FAILURES, value).apply()

    var selfHostedEnabledAt: Long
        get() = prefs.getLong(KEY_SELF_ENABLED_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_SELF_ENABLED_AT, value).apply()

    var cloudLastSuccessAt: Long
        get() = prefs.getLong(KEY_CLOUD_LAST_SUCCESS_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_CLOUD_LAST_SUCCESS_AT, value).apply()

    var cloudLastErrorAt: Long
        get() = prefs.getLong(KEY_CLOUD_LAST_ERROR_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_CLOUD_LAST_ERROR_AT, value).apply()

    var cloudConsecutiveFailures: Int
        get() = prefs.getInt(KEY_CLOUD_CONSECUTIVE_FAILURES, 0)
        set(value) = prefs.edit().putInt(KEY_CLOUD_CONSECUTIVE_FAILURES, value).apply()

    var cloudEnabledAt: Long
        get() = prefs.getLong(KEY_CLOUD_ENABLED_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_CLOUD_ENABLED_AT, value).apply()

    var snapshotNeedsUpload: Boolean
        get() = prefs.getBoolean(KEY_SNAPSHOT_NEEDS_UPLOAD, false)
        set(value) = prefs.edit().putBoolean(KEY_SNAPSHOT_NEEDS_UPLOAD, value).apply()

    private fun putProtectedString(key: String, value: String) {
        if (value.isEmpty()) {
            prefs.edit().remove(key).apply()
            return
        }
        val plainBytes = value.toByteArray(Charsets.UTF_8)
        try {
            val stored = if (useKeyStore) {
                val wrapKey = getOrCreateKeyStoreKey()
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, wrapKey)
                val ivB64 = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
                val ctB64 = Base64.encodeToString(cipher.doFinal(plainBytes), Base64.NO_WRAP)
                "$PROTECTED_PREFIX_KEYSTORE$ivB64:$ctB64"
            } else {
                val masterKey = getMasterKeyBytes()
                    ?: throw IllegalStateException("Vault master key is unavailable to protect token")
                val ctB64 = Base64.encodeToString(encryptBytesWithKey(plainBytes, masterKey), Base64.NO_WRAP)
                "$PROTECTED_PREFIX_MASTER$ctB64"
            }
            prefs.edit().putString(key, stored).apply()
        } finally {
            Arrays.fill(plainBytes, 0)
        }
    }

    private fun getProtectedString(key: String): String {
        val raw = prefs.getString(key, null) ?: return ""
        if (raw.isEmpty()) return ""
        if (!raw.startsWith(PROTECTED_PREFIX_ANY)) {
            // Transparently migrate legacy plaintext value to encrypted storage on read.
            runCatching { putProtectedString(key, raw) }
            return raw
        }
        return runCatching {
            when {
                raw.startsWith(PROTECTED_PREFIX_KEYSTORE) -> {
                    val payload = raw.removePrefix(PROTECTED_PREFIX_KEYSTORE)
                    val sep = payload.indexOf(':')
                    if (sep <= 0) return ""
                    val iv = Base64.decode(payload.substring(0, sep), Base64.NO_WRAP)
                    val ct = Base64.decode(payload.substring(sep + 1), Base64.NO_WRAP)
                    val wrapKey = getOrCreateKeyStoreKey()
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.DECRYPT_MODE, wrapKey, GCMParameterSpec(128, iv))
                    String(cipher.doFinal(ct), Charsets.UTF_8)
                }
                raw.startsWith(PROTECTED_PREFIX_MASTER) -> {
                    val masterKey = getMasterKeyBytes() ?: return ""
                    val ct = Base64.decode(raw.removePrefix(PROTECTED_PREFIX_MASTER), Base64.NO_WRAP)
                    String(decryptBytesWithKey(ct, masterKey), Charsets.UTF_8)
                }
                else -> ""
            }
        }.getOrDefault("")
    }

    private fun hashPinPbkdf2(pin: String, salt: ByteArray): String {
        val chars = pin.toCharArray()
        val spec = PBEKeySpec(chars, salt, PIN_PBKDF2_ITERATIONS, 256)
        try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val bytes = factory.generateSecret(spec).encoded
            return Base64.encodeToString(bytes, Base64.NO_WRAP)
        } finally {
            Arrays.fill(chars, '\u0000')
            spec.clearPassword()
        }
    }

    private fun hashPinLegacySha256(pin: String, salt: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(salt)
        var bytes = md.digest(pin.toByteArray(Charsets.UTF_8))
        repeat(10_000) {
            md.reset()
            md.update(salt)
            bytes = md.digest(bytes)
        }
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun saveMasterKeyBytes(rawKey: ByteArray) {
        cachedMasterKey?.let { Arrays.fill(it, 0) }
        cachedMasterKey = rawKey.copyOf()
        if (!useKeyStore) {
            prefs.edit()
                .putString(KEY_WRAPPED_MASTER, Base64.encodeToString(rawKey, Base64.NO_WRAP))
                .putString(KEY_WRAPPED_IV, "")
                .remove(KEY_CACHED_PROTECTED_KEY)
                .apply()
            return
        }
        val wrapKey = getOrCreateKeyStoreKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, wrapKey)
        val iv = cipher.iv
        val wrapped = cipher.doFinal(rawKey)
        prefs.edit()
            .putString(KEY_WRAPPED_MASTER, Base64.encodeToString(wrapped, Base64.NO_WRAP))
            .putString(KEY_WRAPPED_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
            .remove(KEY_CACHED_PROTECTED_KEY)
            .apply()
    }

    private fun getMasterKeyBytes(): ByteArray? {
        cachedMasterKey?.let { return it }
        val wrappedB64 = prefs.getString(KEY_WRAPPED_MASTER, null) ?: return null
        if (!useKeyStore) {
            val raw = Base64.decode(wrappedB64, Base64.NO_WRAP)
            cachedMasterKey = raw
            return raw
        }
        val ivB64 = prefs.getString(KEY_WRAPPED_IV, null) ?: return null
        val wrapped = Base64.decode(wrappedB64, Base64.NO_WRAP)
        val iv = Base64.decode(ivB64, Base64.NO_WRAP)
        val wrapKey = getOrCreateKeyStoreKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, wrapKey, GCMParameterSpec(128, iv))
        val raw = cipher.doFinal(wrapped)
        cachedMasterKey = raw
        return raw
    }

    private fun getOrCreateKeyStoreKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(keyStoreAlias, null) as? SecretKey)?.let { return it }
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            keyStoreAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encodeExportKey(rawKey: ByteArray): String {
        val b64 = Base64.encodeToString(rawKey, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        return "KAPSULA-1-$b64"
    }

    private fun decodeExportKey(input: String): ByteArray? {
        val trimmed = input.trim()
        val payload = if (trimmed.startsWith("KAPSULA-1-")) {
            trimmed.removePrefix("KAPSULA-1-")
        } else {
            trimmed
        }
        return try {
            Base64.decode(payload, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        } catch (_: IllegalArgumentException) {
            try {
                Base64.decode(payload, Base64.DEFAULT)
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }

    companion object {
        const val KEY_PREFIX = "KAPSULA-1-"
        private const val KEY_WRAPPED_MASTER = "wrapped_master"
        private const val KEY_WRAPPED_IV = "wrapped_iv"
        private const val KEY_WRAPPED_VAULT_PASS = "wrapped_vault_pass"
        private const val KEY_WRAPPED_VAULT_PASS_IV = "wrapped_vault_pass_iv"
        private const val KEY_CACHED_PROTECTED_KEY = "cached_protected_key"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_PIN_ALGO_VERSION = "pin_algo_version"
        private const val KEY_FAILED_PIN_ATTEMPTS = "failed_pin_attempts"
        private const val KEY_PIN_LOCKOUT_UNTIL = "pin_lockout_until"
        private const val KEY_PIN_LOCKOUT_LEVEL = "pin_lockout_level"
        private const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        private const val KEY_BIOMETRY_ONLY = "biometry_only"
        private const val KEY_BIOMETRY_ONLY_ONBOARDING_ASKED = "biometry_only_onboarding_asked"
        private const val KEY_BACKUP_LIMIT = "backup_limit"
        private const val KEY_SYNC_ENABLED = "sync_enabled"
        private const val KEY_SYNC_MODE = "sync_mode"
        private const val KEY_SELF_HOSTED_SYNC_ENABLED = "self_hosted_sync_enabled"
        private const val KEY_CLOUD_SYNC_ENABLED = "cloud_sync_enabled"
        private const val KEY_CLOUD_DEVICE_TOKEN = "cloud_device_token"
        private const val KEY_CLOUD_DEVICE_ID = "cloud_device_id"
        private const val KEY_CLOUD_EMAIL = "cloud_email"
        private const val KEY_CLOUD_DEVICE_NAME = "cloud_device_name"
        private const val KEY_CLOUD_CURSOR = "cloud_cursor"
        private const val KEY_CLOUD_SYNC_IDENTITY = "cloud_sync_identity"
        private const val KEY_CLOUD_LAST_SYNC_AT = "cloud_last_sync_at"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_SERVER_TOKEN = "server_token"
        private const val KEY_LAST_SYNC = "last_sync"
        private const val KEY_SELF_LAST_SUCCESS_AT = "self_last_success_at"
        private const val KEY_SELF_LAST_ERROR_AT = "self_last_error_at"
        private const val KEY_SELF_CONSECUTIVE_FAILURES = "self_consecutive_failures"
        private const val KEY_SELF_ENABLED_AT = "self_enabled_at"
        private const val KEY_CLOUD_LAST_SUCCESS_AT = "cloud_last_success_at"
        private const val KEY_CLOUD_LAST_ERROR_AT = "cloud_last_error_at"
        private const val KEY_CLOUD_CONSECUTIVE_FAILURES = "cloud_consecutive_failures"
        private const val KEY_CLOUD_ENABLED_AT = "cloud_enabled_at"
        private const val KEY_SNAPSHOT_NEEDS_UPLOAD = "snapshot_needs_upload"

        const val SYNC_MODE_OFF = "off"
        const val SYNC_MODE_SELF = "self"
        const val SYNC_MODE_CLOUD = "cloud"
        /** Default cloud sync server URL injected from external build config. */
        val DEFAULT_CLOUD_SERVER_URL: String = BuildConfig.CLOUD_SERVER_URL.trim().trimEnd('/')

        const val MIN_VAULT_PASSWORD_LENGTH = 6

        private const val PIN_ALGO_LEGACY_V1 = 1
        private const val PIN_ALGO_PBKDF2_V2 = 2
        private const val PIN_PBKDF2_ITERATIONS = 120_000
        private const val PROTECTED_PREFIX_ANY = "enc:"
        private const val PROTECTED_PREFIX_KEYSTORE = "enc:v1:"
        private const val PROTECTED_PREFIX_MASTER = "enc:m1:"
        private const val MAX_PIN_ATTEMPTS_BEFORE_LOCKOUT = 5
        private val PIN_LOCKOUT_DURATIONS_MS = longArrayOf(
            30_000L,       // 30s
            120_000L,      // 2m
            600_000L,      // 10m
            3_600_000L,    // 1h
            86_400_000L    // 24h cap
        )
    }
}
