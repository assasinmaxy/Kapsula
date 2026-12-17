package app.kapsula.crypto

import android.util.Base64
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Standard OpenSSL-compatible password-based encryption:
 *
 *   openssl enc -aes-256-cbc -pbkdf2 -iter 600000 -md sha256 -salt -in plain.json -out vault.enc
 *   openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -md sha256 -in vault.enc -out plain.json
 *
 * Binary layout:
 *   "Salted__" (8 ASCII bytes) || salt (8 bytes) || AES-256-CBC-PKCS5Padding(plaintext)
 *
 * Key derivation:
 *   PBKDF2WithHmacSHA256(password, salt, iterations = 600_000, keyLength = 48 bytes)
 *   - bytes 0..31  -> AES-256 key (32 bytes)
 *   - bytes 32..47 -> AES-CBC IV  (16 bytes)
 */
object OpenSslCrypto {

    private val MAGIC_HEADER = "Salted__".toByteArray(Charsets.US_ASCII)
    const val DEFAULT_ITERATIONS = 600_000

    /**
     * Iteration count used by default. Production stays at [DEFAULT_ITERATIONS];
     * unit tests may lower it temporarily to speed up snapshot round-trips.
     */
    @Volatile
    var activeIterations: Int = DEFAULT_ITERATIONS
    private const val SALT_LEN = 8
    private const val KEY_LEN = 32
    private const val IV_LEN = 16
    const val ENCRYPTED_KEY_PREFIX = "KAPSULA-ENC-1-"

    private val random = SecureRandom()

    fun encryptBytes(
        plaintext: ByteArray,
        password: String,
        iterations: Int = activeIterations
    ): ByteArray {
        require(password.isNotEmpty()) { "Password must not be empty" }
        val salt = ByteArray(SALT_LEN)
        random.nextBytes(salt)
        val keyAndIv = deriveKeyAndIv(password, salt, iterations)
        val key = keyAndIv.copyOfRange(0, KEY_LEN)
        val iv = keyAndIv.copyOfRange(KEY_LEN, KEY_LEN + IV_LEN)
        try {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
            val encrypted = cipher.doFinal(plaintext)
            val result = ByteArray(MAGIC_HEADER.size + SALT_LEN + encrypted.size)
            System.arraycopy(MAGIC_HEADER, 0, result, 0, MAGIC_HEADER.size)
            System.arraycopy(salt, 0, result, MAGIC_HEADER.size, SALT_LEN)
            System.arraycopy(encrypted, 0, result, MAGIC_HEADER.size + SALT_LEN, encrypted.size)
            return result
        } finally {
            Arrays.fill(keyAndIv, 0)
            Arrays.fill(key, 0)
            Arrays.fill(iv, 0)
        }
    }

    fun decryptBytes(
        ciphertext: ByteArray,
        password: String,
        iterations: Int = activeIterations
    ): ByteArray {
        require(password.isNotEmpty()) { "Password must not be empty" }
        require(ciphertext.size > MAGIC_HEADER.size + SALT_LEN) { "Ciphertext is too short" }
        val header = ciphertext.copyOfRange(0, MAGIC_HEADER.size)
        require(header.contentEquals(MAGIC_HEADER)) { "Missing OpenSSL Salted__ header" }

        val salt = ciphertext.copyOfRange(MAGIC_HEADER.size, MAGIC_HEADER.size + SALT_LEN)
        val body = ciphertext.copyOfRange(MAGIC_HEADER.size + SALT_LEN, ciphertext.size)
        val keyAndIv = deriveKeyAndIv(password, salt, iterations)
        val key = keyAndIv.copyOfRange(0, KEY_LEN)
        val iv = keyAndIv.copyOfRange(KEY_LEN, KEY_LEN + IV_LEN)
        try {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
            return cipher.doFinal(body)
        } finally {
            Arrays.fill(keyAndIv, 0)
            Arrays.fill(key, 0)
            Arrays.fill(iv, 0)
        }
    }

    fun encryptToBase64(
        plaintext: String,
        password: String,
        iterations: Int = activeIterations
    ): String {
        val raw = encryptBytes(plaintext.toByteArray(Charsets.UTF_8), password, iterations)
        return Base64.encodeToString(raw, Base64.NO_WRAP)
    }

    fun decryptFromBase64(
        base64Ciphertext: String,
        password: String,
        iterations: Int = activeIterations
    ): String {
        val cleaned = base64Ciphertext
            .trim()
            .removePrefix(ENCRYPTED_KEY_PREFIX)
            .replace("\r", "")
            .replace("\n", "")
            .trim()
        val raw = Base64.decode(cleaned, Base64.DEFAULT)
        return String(decryptBytes(raw, password, iterations), Charsets.UTF_8)
    }

    fun isEncryptedKeyFormat(input: String): Boolean {
        val cleaned = extractKeyLine(input)
        return cleaned.startsWith(ENCRYPTED_KEY_PREFIX) || cleaned.startsWith("U2FsdGVkX1")
    }

    /**
     * Extracts the actual key token from a saved key file, backup email, or pasted text
     * that may contain headings, instructions, or comments.
     */
    fun extractKeyLine(input: String): String {
        val lines = input.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        val prefixed = lines.firstOrNull { line ->
            !line.contains(' ') && !line.contains('\t') && line.length >= 24 && (
                line.startsWith(ENCRYPTED_KEY_PREFIX) ||
                    line.startsWith("KAPSULA-1-") ||
                    line.startsWith("U2FsdGVkX1")
                )
        }
        return prefixed ?: input.trim()
    }

    private fun deriveKeyAndIv(password: String, salt: ByteArray, iterations: Int): ByteArray {
        val chars = password.toCharArray()
        val spec = PBEKeySpec(chars, salt, iterations, (KEY_LEN + IV_LEN) * 8)
        try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            return factory.generateSecret(spec).encoded
        } finally {
            Arrays.fill(chars, '\u0000')
            spec.clearPassword()
        }
    }
}
