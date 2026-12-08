package app.giuportal.update

import android.content.ActivityNotFoundException
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.giuportal.core.data.update.InstallState
import app.giuportal.core.data.update.ReleaseInfo
import app.giuportal.core.data.update.UpdateRepository
import app.giuportal.core.data.update.UpdateStatus
import app.giuportal.core.ui.GlassDialog
import app.giuportal.core.ui.PrimaryButton
import app.giuportal.core.ui.SecondaryButton
import app.giuportal.core.ui.theme.GiuTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class UpdateViewModel
    @Inject
    constructor(
        private val updates: UpdateRepository,
    ) : ViewModel() {
        val prompt: StateFlow<ReleaseInfo?> = updates.prompt.stateIn(viewModelScope, SharingStarted.Eagerly, null)
        val status: StateFlow<UpdateStatus> = updates.status
        val currentVersion: String get() = updates.currentVersion

        fun update(release: ReleaseInfo) = updates.startUpdate(release)

        fun later(release: ReleaseInfo) = updates.later(release)

        fun skip(release: ReleaseInfo) {
            updates.skip(release)
            updates.later(release)
        }

        fun cancel() = updates.cancel()

        fun continueAfterPermission() = updates.continueAfterPermission()

        fun permissionIntent() = updates.permissionIntent()
    }

/**
 * "Version X is available": the release notes with Update, Later and Skip this version, then the download, the
 * signature check and the hand-over to Android's installer, all in the same dialog. Shown over the sign-in screen and
 * the app (not over the lock screen), whenever a check found a newer version the user hasn't put off.
 */
@Composable
fun UpdatePrompt(viewModel: UpdateViewModel = hiltViewModel()) {
    val prompt by viewModel.prompt.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val release = status.installing ?: prompt ?: return
    val install = status.install
    val context = LocalContext.current
    // Back from Android's "Install unknown apps" page: carry on if it is now allowed.
    LifecycleResumeEffect(install) {
        if (install == InstallState.NeedsPermission) viewModel.continueAfterPermission()
        onPauseOrDispose { }
    }
    val close = {
        when (install) {
            InstallState.Idle -> {
                viewModel.later(release)
            }

            is InstallState.Downloading, InstallState.Verifying -> {
                Unit
            }

            else -> {
                viewModel.later(release)
                viewModel.cancel()
            }
        }
    }
    GlassDialog(
        onDismissRequest = close,
        title = {
            Text(
                if (install is InstallState.Failed) {
                    "Update didn't install"
                } else {
                    "Version ${release.version} is available"
                },
            )
        },
        text = { PromptBody(release, install, viewModel.currentVersion) { viewModel.skip(release) } },
        confirmButton = {
            when (install) {
                InstallState.Idle -> {
                    PrimaryButton("Update", onClick = { viewModel.update(release) })
                }

                is InstallState.Downloading, InstallState.Verifying -> {
                    SecondaryButton("Cancel", onClick = viewModel::cancel)
                }

                InstallState.NeedsPermission -> {
                    PrimaryButton("Open settings", onClick = {
                        try {
                            context.startActivity(viewModel.permissionIntent())
                        } catch (_: ActivityNotFoundException) {
                            viewModel.cancel()
                        }
                    })
                }

                InstallState.Installing -> {
                    SecondaryButton("Close", onClick = close)
                }

                is InstallState.Failed -> {
                    PrimaryButton("Try again", onClick = {
                        viewModel.cancel()
                        viewModel.update(release)
                    })
                }
            }
        },
        dismissButton =
            when (install) {
                InstallState.Idle -> {
                    { SecondaryButton("Later", onClick = close) }
                }

                InstallState.NeedsPermission, is InstallState.Failed -> {
                    { SecondaryButton("Cancel", onClick = close) }
                }

                else -> {
                    null
                }
            },
    )
}

@Composable
private fun PromptBody(
    release: ReleaseInfo,
    install: InstallState,
    current: String,
    onSkip: () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (install) {
            InstallState.Idle -> {
                Text("You have version $current.")
                val notes = plainNotes(release.notes)
                if (notes.isNotBlank()) {
                    Text(
                        notes,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
                    )
                }
                Text(
                    "Downloaded from this app's GitHub releases. Before Android installs it, the app checks " +
                        "that it is signed with the same key as this one.",
                    style = MaterialTheme.typography.bodySmall,
                )
                TextButton(onClick = onSkip) { Text("Skip this version", color = GiuTheme.colors.signalText) }
            }

            is InstallState.Downloading -> {
                Text("Downloading… ${(install.progress * 100).toInt()}%")
                LinearProgressIndicator(progress = { install.progress }, modifier = Modifier.fillMaxWidth())
            }

            InstallState.Verifying -> {
                Text("Checking that the download is signed by the same developer…")
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            InstallState.NeedsPermission -> {
                Text(
                    "Android asks you to allow GIU Portal to install apps before it can update itself. Turn on " +
                        "\"Allow from this source\" on the next screen, then come back here.",
                )
            }

            InstallState.Installing -> {
                Text("Android will ask you to confirm the update. GIU Portal restarts once it is installed.")
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            is InstallState.Failed -> {
                Text(install.message)
            }
        }
    }
}

/** Release notes are markdown; shown as plain text, with headings and list markers tidied. */
internal fun plainNotes(markdown: String): String =
    markdown
        .lines()
        .joinToString("\n") { line ->
            val t = line.trimEnd()
            when {
                t.trimStart().startsWith("#") -> t.trimStart().trimStart('#').trim()
                t.trimStart().startsWith("- ") || t.trimStart().startsWith("* ") -> "• " + t.trimStart().drop(2)
                else -> t
            }
        }.replace("**", "")
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()
