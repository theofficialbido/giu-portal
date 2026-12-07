package app.giuportal.core.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory

object KeyAliases {
    /** Wraps the vault when the app lock is off, or when background sync needs it unattended. */
    const val VAULT_DEVICE = "giu.vault.device.v1"

    /** Wraps the vault when the app lock is on: every use needs a fresh biometric/device-credential authentication. */
    const val VAULT_USER = "giu.vault.user.v1"

    /** Encrypts the settings DataStore. */
    const val SETTINGS = "giu.settings.v1"

    /** Encrypts the widget's schedule snapshot (readable while the app is locked). */
    const val WIDGET = "giu.widget.v1"

    /** Encrypts the planned class and exam reminders (readable by the alarm while the app is locked). */
    const val REMINDERS = "giu.reminders.v1"

    val ALL = listOf(VAULT_DEVICE, VAULT_USER, SETTINGS, WIDGET, REMINDERS)
}

/** Seam for tests: the vault only needs keys by alias. */
interface KeyProvider {
    fun getOrCreate(
        alias: String,
        requireUserAuth: Boolean = false,
    ): SecretKey

    /** The existing key, or null if it was never made or Android deleted it. Never creates one. */
    fun get(alias: String): SecretKey?

    fun delete(alias: String)
}

/**
 * AES-256-GCM keys in Android Keystore: non-exportable, StrongBox-backed when the device has it, TEE otherwise.
 */
class KeystoreKeys(
    private val context: Context,
) : KeyProvider {
    private val keyStore: KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    // Synchronized: two first-time callers (a sync and a widget refresh) must not each generate a key, because the
    // second would replace the first and leave whatever the first encrypted unreadable.
    @Synchronized
    override fun getOrCreate(
        alias: String,
        requireUserAuth: Boolean,
    ): SecretKey {
        (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }
        val strongBox = context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
        return try {
            generate(alias, requireUserAuth, strongBox)
        } catch (e: ProviderException) {
            // StrongBoxUnavailableException is one of these, but some StrongBox chips fail with a plain
            // ProviderException instead: fall back to the TEE either way. Without StrongBox there is nothing to retry.
            if (!strongBox) throw e
            generate(alias, requireUserAuth, strongBox = false)
        }
    }

    override fun get(alias: String): SecretKey? = keyStore.getKey(alias, null) as? SecretKey

    fun exists(alias: String): Boolean = keyStore.containsAlias(alias)

    @Synchronized
    override fun delete(alias: String) {
        if (keyStore.containsAlias(alias)) keyStore.deleteEntry(alias)
    }

    fun deleteAll() = KeyAliases.ALL.forEach(::delete)

    /** For the Settings screen and the MASVS write-up: where the key actually lives. */
    fun securityLevel(alias: String): String {
        val key = keyStore.getKey(alias, null) as? SecretKey ?: return "absent"
        val info =
            SecretKeyFactory
                .getInstance(
                    key.algorithm,
                    ANDROID_KEYSTORE,
                ).getKeySpec(key, KeyInfo::class.java) as KeyInfo
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            when (info.securityLevel) {
                KeyProperties.SECURITY_LEVEL_STRONGBOX -> "StrongBox"
                KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> "TEE"
                KeyProperties.SECURITY_LEVEL_SOFTWARE -> "software"
                else -> "unknown"
            }
        } else {
            @Suppress("DEPRECATION")
            if (info.isInsideSecureHardware) "secure hardware" else "software"
        }
    }

    private fun generate(
        alias: String,
        requireUserAuth: Boolean,
        strongBox: Boolean,
    ): SecretKey {
        val spec =
            KeyGenParameterSpec
                .Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .setIsStrongBoxBacked(strongBox)
                .apply {
                    if (requireUserAuth) {
                        setUserAuthenticationRequired(true)
                        setInvalidatedByBiometricEnrollment(true)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            // Timeout 0 = authentication per use, bound through BiometricPrompt's CryptoObject.
                            setUserAuthenticationParameters(
                                0,
                                KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL,
                            )
                        } else {
                            @Suppress("DEPRECATION")
                            setUserAuthenticationValidityDurationSeconds(-1) // per use, biometric only on API 29
                        }
                    }
                }.build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(spec)
            generateKey()
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
    }
}
