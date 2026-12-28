package com.xnotes.tasks

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-256-GCM field encryption under an AndroidKeyStore key for tasks linked to notes in
 * encrypted folders. Their plaintext titles/bodies never sit in the unencrypted task database.
 */
object TaskCrypto {
    /** Versioned envelope for newly written values. */
    private const val PREFIX = "tx1:"
    /** Legacy envelope prefix; existing rows still decrypt. */
    private const val LEGACY_PREFIX = "enc:"
    private const val KEY_ALIAS = "polars_tasks_field_key"

    fun isEncrypted(value: String?): Boolean =
        value?.startsWith(PREFIX) == true || value?.startsWith(LEGACY_PREFIX) == true

    @Synchronized
    fun encrypt(plain: String): String {
        // Always encrypt when the caller marked the row encrypted, even if the
        // plaintext happens to start with an envelope-looking prefix.
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return PREFIX + Base64.encodeToString(cipher.iv + ct, Base64.NO_WRAP)
    }

    @Synchronized
    fun decrypt(stored: String): String {
        val body = when {
            stored.startsWith(PREFIX) -> stored.removePrefix(PREFIX)
            stored.startsWith(LEGACY_PREFIX) -> stored.removePrefix(LEGACY_PREFIX)
            else -> return stored
        }
        val raw = Base64.decode(body, Base64.NO_WRAP)
        if (raw.size < 13) return ""
        val iv = raw.copyOfRange(0, 12)
        val ct = raw.copyOfRange(12, raw.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }
}
