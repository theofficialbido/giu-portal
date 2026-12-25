package app.giuportal.core.security

import android.security.keystore.KeyPermanentlyInvalidatedException
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.GeneralSecurityException
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKey

/**
 * Everything secret, in one place: the NTLM identity, the NT hash, and the random SQLCipher passphrase. Byte arrays are
 * zeroed by [wipe]; Strings (user, domain) can't be, which is why the password never becomes one.
 */
class VaultSecrets(
    val user: String,
    val domain: String,
    val ntHash: ByteArray,
    val databaseKey: ByteArray,
) {
    private var wiped = false

    @Synchronized
    fun wipe() {
        wiped = true
        ntHash.fill(0)
        databaseKey.fill(0)
    }

    /**
     * The caller zeroes the result; the stream's own buffer is zeroed here. Fails once [wipe]d (the app locked while a
     * setting was being changed): a vault of zeros would replace the real one, and with it the only database key.
     */
    @Synchronized
    internal fun encode(): ByteArray {
        check(!wiped) { "the app locked" }
        // Big enough up front (modified UTF-8 is at most 3 bytes a char) so the buffer never grows and leaves a copy.
        val strings = MAX_UTF_BYTES * (user.length + domain.length)
        val capacity = LENGTH_PREFIX * 4 + strings + ntHash.size + databaseKey.size
        val bytes = WipeableBytes(capacity)
        try {
            DataOutputStream(bytes).use { out ->
                out.writeUTF(user)
                out.writeUTF(domain)
                out.writeShort(ntHash.size)
                out.write(ntHash)
                out.writeShort(databaseKey.size)
                out.write(databaseKey)
            }
            return bytes.toByteArray()
        } finally {
            bytes.wipe()
        }
    }

    private class WipeableBytes(
        size: Int,
    ) : ByteArrayOutputStream(size) {
        fun wipe() = buf.fill(0)
    }

    override fun toString() = "VaultSecrets(<redacted>)"

    internal companion object {
        /** The 2-byte length before each string and byte array. */
        private const val LENGTH_PREFIX = 2
        private const val MAX_UTF_BYTES = 3

        fun decode(bytes: ByteArray): VaultSecrets =
            DataInputStream(bytes.inputStream()).use { input ->
                val user = input.readUTF()
                val domain = input.readUTF()
                val hash = ByteArray(input.readUnsignedShort()).also(input::readFully)
                val dbKey = ByteArray(input.readUnsignedShort()).also(input::readFully)
                VaultSecrets(user, domain, hash, dbKey)
            }
    }
}

/**
 * True when this failure to open the vault is final: its key is gone, or the file is damaged. Any other Keystore error
 * (busy, timed out) can pass, and the vault may well open on the next try.
 */
fun Throwable.isVaultLost(): Boolean =
    this is KeyPermanentlyInvalidatedException || this is AEADBadTagException || this is CorruptSealException ||
        // How older Android versions report an invalidated key.
        (this is UnrecoverableKeyException && cause is KeyPermanentlyInvalidatedException)

enum class Protection(
    internal val code: Byte,
) {
    /** Keystore key without user authentication: readable whenever the app runs (needed for background sync). */
    DEVICE(1),

    /** Keystore key that needs biometric/device credential per use, through BiometricPrompt's CryptoObject. */
    USER(2),
}

/**
 * The vault file in `noBackupFilesDir`: `[G V][version][protection][AES-GCM sealed secrets]`. The header is the AAD, so
 * flipping the protection byte to trick the app into using the other key makes decryption fail.
 */
class VaultStore(
    private val file: File,
    private val keys: KeyProvider,
) {
    fun exists(): Boolean = file.exists()

    fun protection(): Protection? {
        if (!file.exists()) return null
        val header = ByteArray(HEADER_SIZE)
        val read = file.inputStream().use { it.read(header) }
        if (read != HEADER_SIZE || header[0] != MAGIC_0 || header[1] != MAGIC_1) return null
        return Protection.entries.firstOrNull { it.code == header[3] }
    }

    fun storeDevice(secrets: VaultSecrets) {
        val key = keys.getOrCreate(KeyAliases.VAULT_DEVICE)
        val plain = secrets.encode()
        try {
            write(Protection.DEVICE, AesGcm.encrypt(key, plain, header(Protection.DEVICE)))
        } finally {
            plain.fill(0)
        }
        keys.delete(KeyAliases.VAULT_USER)
    }

    fun openDevice(): VaultSecrets {
        check(protection() == Protection.DEVICE) { "vault is not device-protected" }
        val key = existingKey(KeyAliases.VAULT_DEVICE)
        return decodeAndWipe(AesGcm.decrypt(key, body(), header(Protection.DEVICE)))
    }

    /** Step 1 of turning the app lock on: authenticate this cipher with BiometricPrompt, then call [storeUser]. */
    fun userEncryptCipher(): Cipher =
        try {
            newUserCipher()
        } catch (e: KeyPermanentlyInvalidatedException) {
            replaceDeadUserKey(e)
        } catch (e: UnrecoverableKeyException) {
            replaceDeadUserKey(e)
        }

    /**
     * A key left by a prompt that was cancelled dies when a fingerprint is added: replaces it, unless it is the one the
     * vault is under. Only a dead one, as a second tap must not delete the key of a prompt still showing.
     */
    private fun replaceDeadUserKey(failure: GeneralSecurityException): Cipher {
        if (protection() == Protection.USER) throw failure
        keys.delete(KeyAliases.VAULT_USER)
        return newUserCipher()
    }

    private fun newUserCipher() = AesGcm.encryptCipher(keys.getOrCreate(KeyAliases.VAULT_USER, requireUserAuth = true))

    fun storeUser(
        authenticatedCipher: Cipher,
        secrets: VaultSecrets,
    ) {
        val plain = secrets.encode()
        try {
            write(Protection.USER, AesGcm.seal(authenticatedCipher, plain, header(Protection.USER)))
        } finally {
            plain.fill(0)
        }
        keys.delete(KeyAliases.VAULT_DEVICE)
    }

    /** Step 1 of unlocking: authenticate this cipher with BiometricPrompt, then call [openUser]. */
    fun userDecryptCipher(): Cipher {
        check(protection() == Protection.USER) { "vault is not user-protected" }
        return AesGcm.decryptCipher(existingKey(KeyAliases.VAULT_USER), body())
    }

    /**
     * Opening must never mint a fresh key: a vault whose key is gone can't be read, and a new key would only fail later
     * as an unexplained decryption error (after a biometric prompt, for the user key). Reported as a lost key, which
     * the lock screen turns into "Sign in again".
     */
    private fun existingKey(alias: String): SecretKey =
        keys.get(alias) ?: throw KeyPermanentlyInvalidatedException("Key $alias is missing")

    fun openUser(authenticatedCipher: Cipher): VaultSecrets =
        decodeAndWipe(AesGcm.open(authenticatedCipher, body(), header(Protection.USER)))

    fun delete() {
        if (file.exists()) {
            // Overwrite before deleting. On flash this is best effort (wear levelling); the real protection is that
            // the wrapping keys are deleted from Keystore at the same time, which makes any remnant undecryptable.
            file.writeBytes(ByteArray(file.length().toInt()))
            file.delete()
        }
        keys.delete(KeyAliases.VAULT_DEVICE)
        keys.delete(KeyAliases.VAULT_USER)
    }

    private fun decodeAndWipe(plain: ByteArray): VaultSecrets =
        try {
            VaultSecrets.decode(plain)
        } catch (e: java.io.IOException) {
            throw CorruptSealException("corrupt vault", e)
        } finally {
            plain.fill(0)
        }

    private fun header(protection: Protection) = byteArrayOf(MAGIC_0, MAGIC_1, VERSION, protection.code)

    private fun body(): ByteArray = file.readBytes().let { it.copyOfRange(HEADER_SIZE, it.size) }

    private fun write(
        protection: Protection,
        sealed: ByteArray,
    ) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        // Synced before the rename: otherwise a power cut can leave the renamed vault empty, i.e. a forced sign-in.
        FileOutputStream(tmp).use { out ->
            out.write(header(protection) + sealed)
            out.fd.sync()
        }
        if (!tmp.renameTo(file)) {
            file.delete()
            check(tmp.renameTo(file)) { "could not write vault" }
        }
    }

    private companion object {
        const val MAGIC_0 = 'G'.code.toByte()
        const val MAGIC_1 = 'V'.code.toByte()
        const val VERSION: Byte = 1
        const val HEADER_SIZE = 4
    }
}
