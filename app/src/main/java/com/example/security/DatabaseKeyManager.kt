package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Generates and protects the SQLCipher database passphrase using Android Keystore (AES-256-GCM).
 * No encryption key or passphrase is ever hardcoded or written in plaintext.
 */
object DatabaseKeyManager {

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val MASTER_KEY_ALIAS = "wcc_db_master_key_v1"
    private const val PREFS_NAME = "wcc_db_key_store"
    private const val KEY_WRAPPED_PASSPHRASE = "wrapped_db_passphrase_v1"

    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12
    const val PASSPHRASE_BYTES = 32 // 256-bit random passphrase

    private val secureRandom = SecureRandom()

    /**
     * Retrieves the existing Keystore-wrapped database passphrase or generates a new random 256-bit one.
     * Caller should zero the returned ByteArray once consumed.
     */
    fun getOrCreatePassphrase(context: Context): ByteArray {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val masterKey = getOrCreateMasterKey()
        val existingWrapped = prefs.getString(KEY_WRAPPED_PASSPHRASE, null)

        if (!existingWrapped.isNullOrBlank()) {
            val wrappedBytes = Base64.decode(existingWrapped, Base64.NO_WRAP)
            return unwrapWithKey(wrappedBytes, masterKey)
        }

        val freshPassphrase = generateRandomPassphrase()
        return try {
            val wrappedBytes = wrapWithKey(freshPassphrase, masterKey)
            val encoded = Base64.encodeToString(wrappedBytes, Base64.NO_WRAP)
            val committed = prefs.edit().putString(KEY_WRAPPED_PASSPHRASE, encoded).commit()
            if (!committed) {
                throw IllegalStateException("Failed to persist wrapped database key locally.")
            }
            freshPassphrase.copyOf()
        } finally {
            freshPassphrase.fill(0)
        }
    }

    /**
     * Checks whether a wrapped database passphrase already exists in app-private storage.
     */
    fun hasStoredPassphrase(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return !prefs.getString(KEY_WRAPPED_PASSPHRASE, null).isNullOrBlank()
    }

    /**
     * Generates a cryptographically strong 256-bit random passphrase.
     */
    fun generateRandomPassphrase(sizeBytes: Int = PASSPHRASE_BYTES): ByteArray {
        return ByteArray(sizeBytes).also { secureRandom.nextBytes(it) }
    }

    /**
     * Converts raw random bytes into an ASCII hex string (and ByteArray) with zero null bytes,
     * quotes, or control characters so SQLCipher ATTACH KEY and SupportOpenHelperFactory always
     * derive the exact same AES-256 key.
     */
    fun toHexPassphrase(rawBytes: ByteArray): String {
        val hexChars = "0123456789abcdef"
        val out = CharArray(rawBytes.size * 2)
        for (i in rawBytes.indices) {
            val v = rawBytes[i].toInt() and 0xFF
            out[i * 2] = hexChars[v ushr 4]
            out[i * 2 + 1] = hexChars[v and 0x0F]
        }
        return String(out)
    }

    /**
     * Encrypts [plaintext] using AES-256-GCM with a fresh random IV.
     * Format: [ivLength (1 byte) | IV | ciphertext + GCM tag].
     */
    fun wrapWithKey(plaintext: ByteArray, key: SecretKey): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        require(iv.size == GCM_IV_BYTES) { "Unexpected GCM IV length: ${iv.size}" }
        val ciphertext = cipher.doFinal(plaintext)

        return ByteBuffer.allocate(1 + iv.size + ciphertext.size)
            .put(iv.size.toByte())
            .put(iv)
            .put(ciphertext)
            .array()
    }

    /**
     * Decrypts a blob produced by [wrapWithKey], verifying the GCM authentication tag.
     * Throws on tampered or corrupted ciphertext.
     */
    fun unwrapWithKey(wrapped: ByteArray, key: SecretKey): ByteArray {
        require(wrapped.size > 1 + GCM_IV_BYTES) { "Wrapped key blob is truncated." }
        val buffer = ByteBuffer.wrap(wrapped)
        val ivLength = buffer.get().toInt() and 0xFF
        require(ivLength == GCM_IV_BYTES) { "Invalid GCM IV length in stored key blob." }
        val iv = ByteArray(ivLength)
        buffer.get(iv)
        val ciphertext = ByteArray(buffer.remaining())
        buffer.get(ciphertext)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun getOrCreateMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existingKey = keyStore.getKey(MASTER_KEY_ALIAS, null) as? SecretKey
        if (existingKey != null) {
            return existingKey
        }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            MASTER_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }
}
