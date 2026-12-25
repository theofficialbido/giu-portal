package app.giuportal.core.security

import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.crypto.Cipher
import kotlin.coroutines.resume

sealed interface AuthResult {
    /** The cipher is now usable; for a [BiometricPrompt.CryptoObject] prompt it's the authenticated one. */
    data class Success(
        val cipher: Cipher?,
    ) : AuthResult

    data object Cancelled : AuthResult

    data class Error(
        val message: String,
    ) : AuthResult
}

/**
 * BiometricPrompt as a suspend function. With a cipher, the prompt authenticates a Keystore operation (the CryptoObject),
 * so skipping the prompt (e.g. hooking the callback with Frida) leaves an unusable cipher instead of an open app.
 */
object BiometricGate {
    /**
     * True while a prompt is showing. The device-credential screen is a separate system activity, which sends this app
     * to the background; the auto-lock must not fire then, or it would wipe the secrets the prompt is unlocking.
     */
    @Volatile
    var inProgress: Boolean = false
        private set

    /** When the last prompt closed ([SystemClock.elapsedRealtime]). */
    @Volatile
    var endedAt: Long = 0
        private set

    private fun ended() {
        inProgress = false
        endedAt = SystemClock.elapsedRealtime()
    }

    /** Strong biometrics, or the device PIN/pattern/password. API 29 can't combine a CryptoObject with a credential. */
    private val authenticators: Int
        get() =
            if (Build.VERSION.SDK_INT >=
                Build.VERSION_CODES.R
            ) {
                BIOMETRIC_STRONG or DEVICE_CREDENTIAL
            } else {
                BIOMETRIC_STRONG
            }

    fun availability(context: Context): String? =
        when (BiometricManager.from(context).canAuthenticate(authenticators)) {
            BiometricManager.BIOMETRIC_SUCCESS -> {
                null
            }

            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    "Set up a screen lock (PIN, pattern or password) first."
                } else {
                    "Enroll a fingerprint or face first (Android 10 needs a strong biometric)."
                }
            }

            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE, BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> {
                "This device has no usable strong authenticator."
            }

            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> {
                "A security update is required first."
            }

            else -> {
                "Device authentication is unavailable."
            }
        }

    suspend fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        cipher: Cipher?,
    ): AuthResult =
        suspendCancellableCoroutine { cont ->
            val prompt =
                BiometricPrompt(
                    activity,
                    ContextCompat.getMainExecutor(activity),
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            ended()
                            if (cipher != null && result.cryptoObject?.cipher == null) {
                                cont.resume(AuthResult.Error("Authentication did not unlock the key"))
                            } else {
                                cont.resume(AuthResult.Success(result.cryptoObject?.cipher))
                            }
                        }

                        override fun onAuthenticationError(
                            errorCode: Int,
                            errString: CharSequence,
                        ) {
                            ended()
                            val cancelled =
                                errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                                    errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                                    errorCode == BiometricPrompt.ERROR_CANCELED
                            cont.resume(if (cancelled) AuthResult.Cancelled else AuthResult.Error(errString.toString()))
                        }
                    },
                )
            val info =
                BiometricPrompt.PromptInfo
                    .Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setAllowedAuthenticators(authenticators)
                    .setConfirmationRequired(false)
                    .apply { if (authenticators and DEVICE_CREDENTIAL == 0) setNegativeButtonText("Cancel") }
                    .build()
            inProgress = true
            if (cipher !=
                null
            ) {
                prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
            } else {
                prompt.authenticate(info)
            }
            cont.invokeOnCancellation {
                ended()
                prompt.cancelAuthentication()
            }
        }
}
