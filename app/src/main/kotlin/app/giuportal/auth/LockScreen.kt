package app.giuportal.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import app.giuportal.core.data.auth.AuthRepository
import app.giuportal.core.data.wipe.WipeManager
import app.giuportal.core.security.AuthResult
import app.giuportal.core.security.BiometricGate
import app.giuportal.core.security.Protection
import app.giuportal.core.security.isVaultLost
import app.giuportal.core.ui.Banner
import app.giuportal.core.ui.GlassDefaults
import app.giuportal.core.ui.GlassDialog
import app.giuportal.core.ui.PrimaryButton
import app.giuportal.core.ui.SecondaryButton
import app.giuportal.core.ui.TonalButton
import app.giuportal.core.ui.Tone
import app.giuportal.core.ui.findActivity
import app.giuportal.core.ui.glass
import app.giuportal.core.ui.theme.GiuTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.crypto.Cipher
import javax.inject.Inject

@HiltViewModel
class LockViewModel
    @Inject
    constructor(
        private val auth: AuthRepository,
        private val wipe: WipeManager,
    ) : ViewModel() {
        /**
         * Null with [Protection.DEVICE] (lock kept as a screen lock while background sync is on). Runs off the main
         * thread: it reads the vault file and initialises a Keystore cipher.
         */
        suspend fun cipherFor(protection: Protection): Cipher? =
            withContext(Dispatchers.Default) {
                if (protection == Protection.USER) auth.userDecryptCipher() else null
            }

        /** Off the main thread: decrypting the vault, loading SQLCipher and building the database take a while. */
        suspend fun complete(
            protection: Protection,
            cipher: Cipher?,
        ) = withContext(Dispatchers.Default) {
            if (protection == Protection.USER) auth.completeUnlock(checkNotNull(cipher)) else auth.unlockDevice()
        }

        suspend fun wipeEverything() = wipe.wipeEverything()
    }

@Composable
fun LockScreen(
    protection: Protection,
    onWiped: () -> Unit,
    /** False when the app lock is off: no prompt until the user taps Unlock. */
    autoPrompt: Boolean = true,
    viewModel: LockViewModel = hiltViewModel(),
) {
    val activity = LocalContext.current.findActivity() as FragmentActivity
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var keyLost by remember { mutableStateOf(false) }

    // The key could not be used for some other reason: retry, or start over, rather than crash on every launch.
    var canReset by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }

    suspend fun unlock() {
        error = null
        val cipher =
            try {
                viewModel.cipherFor(protection)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e.isVaultLost()) {
                    // A new fingerprint/face was enrolled (or the screen lock removed): Keystore destroyed the key by
                    // design.
                    keyLost = true
                } else {
                    error = "Couldn't prepare the unlock: ${e.message}"
                    canReset = true
                }
                return
            }
        when (val result = BiometricGate.authenticate(activity, "Unlock GIU Portal", "Confirm it's you", cipher)) {
            is AuthResult.Success -> {
                runCatching { viewModel.complete(protection, result.cipher) }
                    .onFailure {
                        if (it is CancellationException) throw it
                        if (it.isVaultLost()) {
                            // The key no longer opens the vault (it was recreated after being lost): nothing to retry.
                            keyLost = true
                        } else {
                            error = "Couldn't open the vault: ${it.message}"
                            canReset = true
                        }
                    }
            }

            AuthResult.Cancelled -> {
                error = null
            }

            is AuthResult.Error -> {
                // With the screen lock removed, Unlock can never work: say what to set up, or offer to start over.
                val missing = BiometricGate.availability(activity)
                error = missing ?: "Couldn't verify it's you. ${result.message}".trim()
                if (missing != null) canReset = true
            }
        }
    }

    LaunchedEffect(autoPrompt) { if (autoPrompt) unlock() }

    Box(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .glass(MaterialTheme.shapes.extraLarge, GlassDefaults.card())
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(64.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Lock,
                    null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(32.dp),
                )
            }
            Text("GIU Portal is locked", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            val signInAgain: () -> Unit = {
                scope.launch {
                    // Non-cancellable: the wipe changes the session state, which swaps this screen out mid-way.
                    runCatching {
                        withContext(NonCancellable) { viewModel.wipeEverything() }
                        onWiped()
                    }.onFailure { error = "Couldn't clear this phone's data: ${it.message}" }
                }
            }
            val errorBanner: @Composable () -> Unit = {
                error?.let { Banner(it, Tone.Danger, Modifier.fillMaxWidth(), essential = true) }
            }
            if (keyLost) {
                Text(
                    "Your fingerprints, face or screen lock changed, so Android deleted the key that protected your " +
                        "credentials. Sign in again to continue.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GiuTheme.colors.inkMuted,
                    textAlign = TextAlign.Center,
                )
                errorBanner()
                SecondaryButton("Sign in again", { confirmReset = true }, Modifier.fillMaxWidth())
            } else {
                errorBanner()
                PrimaryButton(
                    "Unlock",
                    onClick = { scope.launch { unlock() } },
                    icon = Icons.Outlined.Fingerprint,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (canReset) {
                    SecondaryButton("Sign in again", { confirmReset = true }, Modifier.fillMaxWidth())
                }
            }
            if (confirmReset) {
                GlassDialog(
                    onDismissRequest = { confirmReset = false },
                    title = { Text("Sign in again?") },
                    text = {
                        Text(
                            "This deletes everything the app keeps on this phone first: your sign-in, schedule " +
                                "edits, settings and downloads. Nothing is deleted from the portal, and this can't be undone.",
                        )
                    },
                    confirmButton = {
                        TonalButton(
                            text = "Delete and sign in",
                            color = GiuTheme.colors.danger,
                            onClick = {
                                confirmReset = false
                                signInAgain()
                            },
                        )
                    },
                    dismissButton = { SecondaryButton(text = "Cancel", onClick = { confirmReset = false }) },
                )
            }
        }
    }
}
