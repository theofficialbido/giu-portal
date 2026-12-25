package app.giuportal.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.giuportal.core.data.auth.AuthRepository
import app.giuportal.core.data.auth.LoginResult
import app.giuportal.core.data.demo.DemoMode
import app.giuportal.core.ui.Banner
import app.giuportal.core.ui.GlassDefaults
import app.giuportal.core.ui.GlassFieldShape
import app.giuportal.core.ui.PrimaryButton
import app.giuportal.core.ui.SecondaryButton
import app.giuportal.core.ui.Tone
import app.giuportal.core.ui.WhatsNew
import app.giuportal.core.ui.glass
import app.giuportal.core.ui.glassTextFieldColors
import app.giuportal.core.ui.theme.GiuTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LoginUi(
    val busy: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class LoginViewModel
    @Inject
    constructor(
        private val auth: AuthRepository,
        private val demo: DemoMode,
    ) : ViewModel() {
        private val _ui = MutableStateFlow(LoginUi())
        val ui: StateFlow<LoginUi> = _ui.asStateFlow()

        /** Opens the app on the invented demo account (offline; nothing is signed in or saved). */
        fun exploreDemo() {
            if (_ui.value.busy) return
            _ui.value = LoginUi(busy = true)
            viewModelScope.launch {
                val opened = runCatching { demo.start() }.getOrDefault(false)
                _ui.value = LoginUi(busy = false, error = if (opened) null else "Couldn't open the demo. Try again.")
            }
        }

        /** Takes ownership of [password] and zeroes it (AuthRepository does so right after hashing). */
        fun login(
            identity: String,
            password: CharArray,
        ) {
            if (_ui.value.busy) return
            _ui.value = LoginUi(busy = true)
            viewModelScope.launch {
                val error =
                    try {
                        describe(auth.login(identity, password, WhatsNew.VERSION))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // Saving the sign-in failed (Keystore, disk), or GIU sent a page that can't be read.
                        "Couldn't finish signing in on this phone. Try again."
                    }
                _ui.value = LoginUi(busy = false, error = error)
            }
        }

        private fun describe(result: LoginResult): String? =
            when (result) {
                LoginResult.Success -> {
                    null
                }

                LoginResult.InvalidCredentials -> {
                    "Wrong username or password."
                }

                LoginResult.PinMismatch -> {
                    "The server's certificate didn't match. Someone may be intercepting this network. Nothing was sent."
                }

                is LoginResult.Refused -> {
                    "Refused for safety: ${result.reason}"
                }

                is LoginResult.NetworkError -> {
                    "Couldn't reach GIU. ${result.reason}"
                }
            }
    }

@Composable
fun LoginScreen(viewModel: LoginViewModel = hiltViewModel()) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val username = rememberTextFieldState()
    // Not rememberTextFieldState(): that saves the text into the saved-instance-state Bundle, and a password mustn't be.
    val password = remember { TextFieldState() }
    var showPassword by remember { mutableStateOf(false) }
    val canSubmit = !ui.busy && username.text.isNotBlank() && password.text.isNotEmpty()
    val submit = { if (canSubmit) viewModel.login(username.text.toString(), takeChars(password)) }

    Box(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .glass(MaterialTheme.shapes.extraLarge, GlassDefaults.card())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(64.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.School,
                    null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(34.dp),
                )
            }
            Text("GIU Portal", style = MaterialTheme.typography.headlineMedium, color = GiuTheme.colors.signalText)
            Text(
                "Sign in with your GIU portal account. Your password stays on this phone.",
                style = MaterialTheme.typography.bodyMedium,
                color = GiuTheme.colors.inkMuted,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            OutlinedTextField(
                shape = GlassFieldShape,
                colors = glassTextFieldColors(),
                state = username,
                label = { Text("Username") },
                placeholder = { Text("firstname.lastname") },
                supportingText = { Text("Your portal username, without GIUAS\\") },
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions =
                    KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next,
                        autoCorrectEnabled = false,
                    ),
                modifier = Modifier.fillMaxWidth(),
            )
            // SecureTextField keeps the text in an edit buffer, not a String, and disables copy and IME learning.
            OutlinedSecureTextField(
                state = password,
                shape = GlassFieldShape,
                colors = glassTextFieldColors(),
                label = { Text("Password") },
                textObfuscationMode =
                    if (showPassword) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
                // Passing options replaces the secure field's defaults, so the password type has to be named here.
                keyboardOptions =
                    KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                        autoCorrectEnabled = false,
                    ),
                onKeyboardAction = { submit() },
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (showPassword) "Hide password" else "Show password",
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            ui.error?.let { Banner(it, Tone.Danger, Modifier.fillMaxWidth(), essential = true) }
            PrimaryButton(
                "Sign in",
                onClick = { submit() },
                enabled = canSubmit || ui.busy,
                loading = ui.busy,
                modifier = Modifier.fillMaxWidth(),
            )
            HorizontalDivider(color = GiuTheme.colors.glassBorder)
            SecondaryButton(
                "Explore the demo",
                onClick = viewModel::exploreDemo,
                enabled = !ui.busy,
                icon = Icons.Outlined.Explore,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "No account needed: a made-up student's week, grades and courses. Works offline, and nothing is saved.",
                style = MaterialTheme.typography.bodySmall,
                color = GiuTheme.colors.inkMuted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Copies the password out character by character (never via toString) and clears the field. */
private fun takeChars(state: TextFieldState): CharArray {
    val text = state.text
    val chars = CharArray(text.length) { text[it] }
    state.clearText()
    return chars
}
