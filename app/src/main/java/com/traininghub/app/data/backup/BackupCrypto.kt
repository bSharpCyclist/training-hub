package com.traininghub.app.data.backup

import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class BackupDecryptionException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Pure-JVM passphrase-based authenticated encryption for optional API key / OAuth backups.
 * Uses PBKDF2-HMAC-SHA256 key derivation + AES-256-GCM (random 16-byte salt & 12-byte IV).
 */
object BackupCrypto {
    const val ALGORITHM_ID = "PBKDF2-HMAC-SHA256+AES-256-GCM"
    private const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
    const val DEFAULT_ITERATIONS = 210_000
    private const val MIN_ITERATIONS = 10_000
    private const val MAX_ITERATIONS = 2_000_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128

    private val secureRandom = SecureRandom()

    fun encrypt(
        plaintext: String,
        passphrase: String,
        iterations: Int = DEFAULT_ITERATIONS
    ): EncryptedCredentialsBlock {
        require(passphrase.isNotEmpty()) { "Passphrase cannot be empty." }
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) {
            "Invalid PBKDF2 iteration count: $iterations"
        }

        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { secureRandom.nextBytes(it) }
        val keyBytes = deriveKeyBytes(passphrase, salt, iterations)

        return try {
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, iv)
            )
            val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
            val b64 = Base64.getEncoder()
            EncryptedCredentialsBlock(
                algorithm = ALGORITHM_ID,
                iterations = iterations,
                saltBase64 = b64.encodeToString(salt),
                ivBase64 = b64.encodeToString(iv),
                ciphertextBase64 = b64.encodeToString(ciphertext)
            )
        } finally {
            keyBytes.fill(0)
        }
    }

    fun decrypt(
        block: EncryptedCredentialsBlock,
        passphrase: String
    ): String {
        if (passphrase.isEmpty()) {
            throw BackupDecryptionException("Enter the backup passphrase to unlock API keys.")
        }
        if (block.algorithm != ALGORITHM_ID) {
            throw BackupDecryptionException("Unsupported credential encryption algorithm: ${block.algorithm}")
        }
        if (block.iterations !in MIN_ITERATIONS..MAX_ITERATIONS) {
            throw BackupDecryptionException("Unsupported PBKDF2 iteration count: ${block.iterations}")
        }

        val decoder = Base64.getDecoder()
        val salt = try {
            decoder.decode(block.saltBase64)
        } catch (e: IllegalArgumentException) {
            throw BackupDecryptionException("Corrupted credential salt.", e)
        }
        val iv = try {
            decoder.decode(block.ivBase64)
        } catch (e: IllegalArgumentException) {
            throw BackupDecryptionException("Corrupted credential IV.", e)
        }
        val ciphertext = try {
            decoder.decode(block.ciphertextBase64)
        } catch (e: IllegalArgumentException) {
            throw BackupDecryptionException("Corrupted credential ciphertext.", e)
        }

        if (salt.size < 8 || iv.size != IV_BYTES || ciphertext.size < GCM_TAG_BITS / 8) {
            throw BackupDecryptionException("Corrupted encrypted credential block.")
        }

        val keyBytes = deriveKeyBytes(passphrase, salt, block.iterations)
        return try {
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, iv)
            )
            val plainBytes = cipher.doFinal(ciphertext)
            String(plainBytes, StandardCharsets.UTF_8)
        } catch (e: AEADBadTagException) {
            throw BackupDecryptionException("Incorrect passphrase or tampered backup credentials.", e)
        } catch (e: Exception) {
            throw BackupDecryptionException("Could not decrypt backup credentials: ${e.message}", e)
        } finally {
            keyBytes.fill(0)
        }
    }

    private fun deriveKeyBytes(passphrase: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, KEY_LENGTH_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance(KDF_ALGORITHM)
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
