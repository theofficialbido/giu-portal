package app.giuportal.core.security

import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The sealed data itself is damaged: no key will ever open it. */
class CorruptSealException(
    message: String,
    cause: Throwable? = null,
) : GeneralSecurityException(message, cause)

/**
 * AES-GCM with a Keystore-generated IV. Sealed format: `[ivLength:1][iv][ciphertext+tag]`. [aad] binds the ciphertext to
 * its context (file header, purpose), so a blob can't be moved to a different slot and still decrypt.
 */
object AesGcm {
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_BITS = 128
    private const val MIN_IV = 12
    private const val MAX_IV = 16

    fun encrypt(
        key: SecretKey,
        plaintext: ByteArray,
        aad: ByteArray,
    ): ByteArray = seal(encryptCipher(key), plaintext, aad)

    fun decrypt(
        key: SecretKey,
        sealed: ByteArray,
        aad: ByteArray,
    ): ByteArray = open(decryptCipher(key, sealed), sealed, aad)

    /** A cipher ready to encrypt; for an auth-bound key, hand it to BiometricPrompt before calling [seal]. */
    fun encryptCipher(key: SecretKey): Cipher =
        Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, key)
        }

    /** A cipher ready to decrypt [sealed]; for an auth-bound key, hand it to BiometricPrompt before calling [open]. */
    fun decryptCipher(
        key: SecretKey,
        sealed: ByteArray,
    ): Cipher {
        val ivLength = sealed.firstOrNull()?.toInt() ?: throw CorruptSealException("empty blob")
        if (ivLength !in MIN_IV..MAX_IV ||
            sealed.size < 1 + ivLength + TAG_BITS / 8
        ) {
            throw CorruptSealException("bad blob")
        }
        return Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 1, ivLength))
        }
    }

    fun seal(
        cipher: Cipher,
        plaintext: ByteArray,
        aad: ByteArray,
    ): ByteArray {
        cipher.updateAAD(aad)
        val ciphertext = cipher.doFinal(plaintext)
        val iv = cipher.iv
        return ByteBuffer
            .allocate(1 + iv.size + ciphertext.size)
            .put(iv.size.toByte())
            .put(iv)
            .put(ciphertext)
            .array()
    }

    fun open(
        cipher: Cipher,
        sealed: ByteArray,
        aad: ByteArray,
    ): ByteArray {
        val ivLength = sealed[0].toInt()
        cipher.updateAAD(aad)
        return cipher.doFinal(sealed, 1 + ivLength, sealed.size - 1 - ivLength)
    }
}
