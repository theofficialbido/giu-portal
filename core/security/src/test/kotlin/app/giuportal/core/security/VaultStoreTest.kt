package app.giuportal.core.security

import android.security.keystore.KeyPermanentlyInvalidatedException
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.GeneralSecurityException
import java.security.InvalidKeyException
import javax.crypto.IllegalBlockSizeException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** Keystore isn't available on the JVM; plain AES keys exercise the same format and checks. */
private class FakeKeys : KeyProvider {
    val keys = mutableMapOf<String, SecretKey>()

    /** Aliases whose current key Android has invalidated. */
    val invalidated = mutableSetOf<String>()

    override fun getOrCreate(
        alias: String,
        requireUserAuth: Boolean,
    ): SecretKey {
        if (alias in invalidated) throw KeyPermanentlyInvalidatedException("invalidated")
        return keys.getOrPut(alias) { KeyGenerator.getInstance("AES").apply { init(256) }.generateKey() }
    }

    override fun get(alias: String): SecretKey? = keys[alias]

    override fun delete(alias: String) {
        keys.remove(alias)
        invalidated.remove(alias)
    }
}

class VaultStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val keys = FakeKeys()
    private val file get() = File(tmp.root, "vault.bin")
    private val store get() = VaultStore(file, keys)

    private fun secrets() = VaultSecrets("student", "GIU", ByteArray(16) { it.toByte() }, ByteArray(32) { 7 })

    @Test
    fun `device vault round-trips`() {
        store.storeDevice(secrets())
        val opened = store.openDevice()
        assertThat(opened.user).isEqualTo("student")
        assertThat(opened.domain).isEqualTo("GIU")
        assertThat(opened.ntHash).isEqualTo(ByteArray(16) { it.toByte() })
        assertThat(store.protection()).isEqualTo(Protection.DEVICE)
    }

    @Test
    fun `file holds ciphertext only`() {
        store.storeDevice(secrets())
        val raw = file.readBytes()
        assertThat(String(raw, Charsets.ISO_8859_1)).doesNotContain("student")
        assertThat(raw.toList().windowed(16).none { it == ByteArray(16) { i -> i.toByte() }.toList() }).isTrue()
    }

    @Test
    fun `user vault round-trips through the cipher API`() {
        store.storeUser(store.userEncryptCipher(), secrets())
        assertThat(store.protection()).isEqualTo(Protection.USER)
        assertThat(keys.keys).doesNotContainKey(KeyAliases.VAULT_DEVICE)
        assertThat(store.openUser(store.userDecryptCipher()).user).isEqualTo("student")
    }

    @Test
    fun `switching to user protection removes the device-key path`() {
        store.storeDevice(secrets())
        store.storeUser(store.userEncryptCipher(), secrets())
        assertThrows(IllegalStateException::class.java) { store.openDevice() }
    }

    @Test
    fun `tampering with the protection byte breaks decryption`() {
        store.storeUser(store.userEncryptCipher(), secrets())
        keys.getOrCreate(KeyAliases.VAULT_DEVICE) // attacker can't use the device key to read a user vault
        val bytes = file.readBytes().also { it[3] = Protection.DEVICE.code }
        file.writeBytes(bytes)
        assertThrows(GeneralSecurityException::class.java) { store.openDevice() }
    }

    @Test
    fun `tampered ciphertext is rejected`() {
        store.storeDevice(secrets())
        val bytes = file.readBytes().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        file.writeBytes(bytes)
        assertThrows(GeneralSecurityException::class.java) { store.openDevice() }
    }

    @Test
    fun `opening a vault whose key is gone reports a lost key and makes no new one`() {
        store.storeDevice(secrets())
        keys.delete(KeyAliases.VAULT_DEVICE)
        assertThrows(KeyPermanentlyInvalidatedException::class.java) { store.openDevice() }
        assertThat(keys.keys).isEmpty()
    }

    @Test
    fun `unlocking a user vault whose key is gone reports a lost key`() {
        store.storeUser(store.userEncryptCipher(), secrets())
        keys.delete(KeyAliases.VAULT_USER)
        assertThrows(KeyPermanentlyInvalidatedException::class.java) { store.userDecryptCipher() }
        assertThat(keys.keys).isEmpty()
    }

    @Test
    fun `an unused user key that was invalidated is replaced`() {
        store.storeDevice(secrets())
        store.userEncryptCipher() // the prompt was cancelled, and then a fingerprint was added
        keys.invalidated += KeyAliases.VAULT_USER
        store.storeUser(store.userEncryptCipher(), secrets())
        assertThat(store.openUser(store.userDecryptCipher()).user).isEqualTo("student")

        // The key the vault is under is never replaced: that would lose the vault.
        keys.invalidated += KeyAliases.VAULT_USER
        assertThrows(KeyPermanentlyInvalidatedException::class.java) { store.userEncryptCipher() }
        assertThat(keys.keys).containsKey(KeyAliases.VAULT_USER)
    }

    @Test
    fun `only a missing key or a damaged vault is final`() {
        store.storeDevice(secrets())
        val sealed = file.readBytes()

        fun failure() = runCatching { store.openDevice() }.exceptionOrNull()!!
        file.writeBytes(sealed.copyOf(10))
        assertThat(failure().isVaultLost()).isTrue()
        file.writeBytes(sealed.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() })
        assertThat(failure().isVaultLost()).isTrue()
        file.writeBytes(sealed)
        keys.delete(KeyAliases.VAULT_DEVICE)
        assertThat(failure().isVaultLost()).isTrue()

        assertThat(IllegalBlockSizeException("Keystore operation failed").isVaultLost()).isFalse()
        assertThat(InvalidKeyException("Keystore busy").isVaultLost()).isFalse()
    }

    @Test
    fun `delete removes the file and both keys`() {
        store.storeDevice(secrets())
        store.delete()
        assertThat(file.exists()).isFalse()
        assertThat(keys.keys).isEmpty()
    }

    @Test
    fun `wiped secrets never replace the stored ones`() {
        store.storeDevice(secrets())
        val wiped = secrets().apply { wipe() }
        assertThrows(IllegalStateException::class.java) { store.storeUser(store.userEncryptCipher(), wiped) }
        assertThrows(IllegalStateException::class.java) { store.storeDevice(wiped) }
        assertThat(store.openDevice().ntHash).isEqualTo(ByteArray(16) { it.toByte() })
    }

    @Test
    fun `wipe zeroes secret bytes`() {
        val s = secrets()
        s.wipe()
        assertThat(s.ntHash.all { it == 0.toByte() }).isTrue()
        assertThat(s.databaseKey.all { it == 0.toByte() }).isTrue()
        assertThat(s.toString()).doesNotContain("student")
    }
}
