package app.kapsula.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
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

    fun generateAndSaveNewMasterKey(): String {
        val rawKey = ByteArray(32)
        random.nextBytes(rawKey)
        saveMasterKeyBytes(rawKey)
        return encodeExportKey(rawKey)
    }

    fun importMasterKey(exportedKey: String): Boolean {
        val raw = decodeExportKey(exportedKey) ?: return false
        if (raw.size != 32) return false
        saveMasterKeyBytes(raw)
        return true
    }

    fun exportMasterKey(): String? {
        val raw = getMasterKeyBytes() ?: return null
        return encodeExportKey(raw)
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
        val iv = ByteArray(12)
        random.nextBytes(iv)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    fun decrypt(cipherTextB64: String): String {
        val key = getMasterKeyBytes() ?: error("Master key is not initialized")
        val combined = Base64.decode(cipherTextB64, Base64.NO_WRAP)
        require(combined.size > 12) { "Invalid ciphertext" }
        val iv = combined.copyOfRange(0, 12)
        val encrypted = combined.copyOfRange(12, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        val plain = cipher.doFinal(encrypted)
        return String(plain, Charsets.UTF_8)
    }

    fun setPin(pin: String) {
        val salt = ByteArray(16)
        random.nextBytes(salt)
        val hash = hashPin(pin, salt)
        prefs.edit()
            .putString(KEY_PIN_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_PIN_HASH, hash)
            .apply()
    }

    fun verifyPin(pin: String): Boolean {
        val saltB64 = prefs.getString(KEY_PIN_SALT, null) ?: return false
        val expected = prefs.getString(KEY_PIN_HASH, null) ?: return false
        val salt = Base64.decode(saltB64, Base64.NO_WRAP)
        return hashPin(pin, salt) == expected
    }

    var biometricEnabled: Boolean
        get() = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_BIOMETRIC_ENABLED, value).apply()

    var backupLimit: Int
        get() = prefs.getInt(KEY_BACKUP_LIMIT, 3).coerceIn(1, 50)
        set(value) = prefs.edit().putInt(KEY_BACKUP_LIMIT, value.coerceIn(1, 50)).apply()

    var syncEnabled: Boolean
        get() = prefs.getBoolean(KEY_SYNC_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_SYNC_ENABLED, value).apply()

    var serverUrl: String
        get() = prefs.getString(KEY_SERVER_URL, "") ?: ""
        set(value) {
            val trimmed = value.trim().trimEnd('/')
            val normalized = if (trimmed.isNotEmpty() &&
                !trimmed.startsWith("http://", ignoreCase = true) &&
                !trimmed.startsWith("https://", ignoreCase = true)
            ) {
                "http://$trimmed"
            } else {
                trimmed
            }
            prefs.edit().putString(KEY_SERVER_URL, normalized).apply()
        }

    var serverToken: String
        get() = prefs.getString(KEY_SERVER_TOKEN, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SERVER_TOKEN, value.trim()).apply()

    var lastSyncTime: Long
        get() = prefs.getLong(KEY_LAST_SYNC, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_SYNC, value).apply()

    private fun hashPin(pin: String, salt: ByteArray): String {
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
        cachedMasterKey = rawKey.copyOf()
        if (!useKeyStore) {
            prefs.edit()
                .putString(KEY_WRAPPED_MASTER, Base64.encodeToString(rawKey, Base64.NO_WRAP))
                .putString(KEY_WRAPPED_IV, "")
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
        private const val KEY_WRAPPED_MASTER = "wrapped_master"
        private const val KEY_WRAPPED_IV = "wrapped_iv"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        private const val KEY_BACKUP_LIMIT = "backup_limit"
        private const val KEY_SYNC_ENABLED = "sync_enabled"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_SERVER_TOKEN = "server_token"
        private const val KEY_LAST_SYNC = "last_sync"
    }
}
