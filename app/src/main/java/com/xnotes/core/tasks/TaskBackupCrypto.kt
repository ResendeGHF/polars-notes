package com.xnotes.core.tasks

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Password-encrypted task backup archive (PBKDF2-HMAC-SHA256 + AES-256-GCM). */
object TaskBackupCrypto {
    const val PREFIX = "POLARS-TASKS-ENC-v1:"
    private const val ITERATIONS = 600_000
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    fun isEncrypted(raw: String): Boolean = raw.trimStart().startsWith(PREFIX)

    fun encrypt(json: String, password: CharArray): String {
        require(password.isNotEmpty()) { "password required" }
        val rng = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { rng.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { rng.nextBytes(it) }
        val key = derive(password, salt, ITERATIONS)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val ct = cipher.doFinal(json.toByteArray(Charsets.UTF_8))
        val blob = ByteArray(4 + salt.size + iv.size + ct.size)
        blob[0] = (ITERATIONS ushr 24).toByte()
        blob[1] = (ITERATIONS ushr 16).toByte()
        blob[2] = (ITERATIONS ushr 8).toByte()
        blob[3] = ITERATIONS.toByte()
        System.arraycopy(salt, 0, blob, 4, salt.size)
        System.arraycopy(iv, 0, blob, 4 + salt.size, iv.size)
        System.arraycopy(ct, 0, blob, 4 + salt.size + iv.size, ct.size)
        return PREFIX + Base64.getEncoder().encodeToString(blob)
    }

    fun decrypt(raw: String, password: CharArray): String? = runCatching {
        val text = raw.trim()
        if (!text.startsWith(PREFIX)) return null
        val blob = Base64.getDecoder().decode(text.removePrefix(PREFIX))
        if (blob.size < 4 + SALT_BYTES + IV_BYTES + 16) return null
        val iterations = ((blob[0].toInt() and 0xFF) shl 24) or ((blob[1].toInt() and 0xFF) shl 16) or
            ((blob[2].toInt() and 0xFF) shl 8) or (blob[3].toInt() and 0xFF)
        if (iterations < 1000 || iterations > 5_000_000) return null
        val salt = blob.copyOfRange(4, 4 + SALT_BYTES)
        val iv = blob.copyOfRange(4 + SALT_BYTES, 4 + SALT_BYTES + IV_BYTES)
        val ct = blob.copyOfRange(4 + SALT_BYTES + IV_BYTES, blob.size)
        val key = derive(password, salt, iterations)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        String(cipher.doFinal(ct), Charsets.UTF_8)
    }.getOrNull()

    private fun derive(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val bytes = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return try {
            SecretKeySpec(bytes, "AES")
        } finally {
            bytes.fill(0)
        }
    }
}
