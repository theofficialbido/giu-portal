package app.giuportal

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.giuportal.auth.LockScreen
import app.giuportal.auth.LoginScreen
import app.giuportal.core.data.auth.AuthRepository
import app.giuportal.core.data.session.Session
import app.giuportal.core.data.session.SessionState
import app.giuportal.core.data.settings.SettingsRepository
import app.giuportal.core.security.Protection
import app.giuportal.core.ui.AmbientBackground
import app.giuportal.update.UpdatePrompt
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class AppViewModel
    @Inject
    constructor(
        session: Session,
        private val settings: SettingsRepository,
        private val auth: AuthRepository,
    ) : ViewModel() {
        val state: StateFlow<SessionState> = session.state

        /** Whether the app lock is on; null until settings have loaded. */
        val appLock: StateFlow<Boolean?> =
            settings.settings.map { it.appLock }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

        private val autoUnlockFailedState = MutableStateFlow(false)

        /** The lock-off automatic unlock failed (e.g. the key is gone): the lock screen takes over to explain it. */
        val autoUnlockFailed: StateFlow<Boolean> = autoUnlockFailedState.asStateFlow()

        init {
            // With the lock off the vault is device-protected and opens without a prompt.
            viewModelScope.launch {
                state.collect { s ->
                    if (s is SessionState.Locked && s.protection == Protection.DEVICE &&
                        !settings.settings.first().appLock
                    ) {
                        // Off the main thread: a Keystore decrypt, loading SQLCipher and building the database.
                        val result = runCatching { withContext(Dispatchers.Default) { auth.unlockDevice() } }
                        autoUnlockFailedState.value = result.isFailure
                    }
                }
            }
        }
    }

@Composable
fun AppRoot(
    onWiped: () -> Unit,
    viewModel: AppViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val appLock by viewModel.appLock.collectAsStateWithLifecycle()
    val autoUnlockFailed by viewModel.autoUnlockFailed.collectAsStateWithLifecycle()
    // Provide the content colour explicitly (the backdrop is a Box, not a Surface); otherwise un-coloured text and
    // icons default to black and disappear on the dark background.
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
        when (val s = state) {
            // The main shell draws its own backdrop, inside what its floating glass blurs.
            SessionState.Unlocked -> MainScaffold(onWiped)

            SessionState.LoggedOut -> AmbientBackground(Modifier.fillMaxSize()) { LoginScreen() }

            is SessionState.Locked -> Locked(s.protection, appLock, autoUnlockFailed, onWiped)
        }
        // A newer version found by a check (Settings, Updates, or the daily one): offered over sign-in and the app,
        // never over the lock screen.
        if (state !is SessionState.Locked) UpdatePrompt()
    }
}

/**
 * A device-protected vault with the lock off opens by itself (AppViewModel): until settings say the lock is on, only
 * the backdrop shows, not a lock card and a prompt the user never asked for. If that automatic unlock failed, the lock
 * screen appears (without prompting) so the user can see why and sign in again.
 */
@Composable
private fun Locked(
    protection: Protection,
    appLock: Boolean?,
    autoUnlockFailed: Boolean,
    onWiped: () -> Unit,
) {
    val lockOn = protection == Protection.USER || appLock == true
    AmbientBackground(Modifier.fillMaxSize()) {
        if (lockOn || autoUnlockFailed) LockScreen(protection, onWiped, autoPrompt = lockOn)
    }
}
