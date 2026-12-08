package app.giuportal.core.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.giuportal.core.ui.theme.GiuTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SHOW_MS = 4_000L
private const val SHOW_WITH_ACTION_MS = 7_000L
private const val IN_MS = 220
private const val OUT_MS = 180
private val MaxWidth = 560.dp
private val Drop = 24.dp

/** One message for the top feedback banner. [id] makes a repeat of the same text show again. */
data class FeedbackMessage(
    val text: String,
    val tone: Tone,
    val actionLabel: String?,
    val onAction: (() -> Unit)?,
    val id: Long,
)

/** Holds the banner on screen. One at a time: a new message replaces the current one. */
@Stable
class FeedbackState {
    var current by mutableStateOf<FeedbackMessage?>(null)
        private set
    private var counter = 0L

    /**
     * Shows [text] at the top of the screen for a few seconds. Use for the result of something the user just did
     * ("Saved", "Couldn't save"); inline [Banner]s stay the place for lasting problems.
     */
    fun show(
        text: String,
        tone: Tone = Tone.Success,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
    ) {
        current = FeedbackMessage(text, tone, actionLabel, onAction, ++counter)
    }

    fun dismiss() {
        current = null
    }
}

/** Provided by the app shell. Null in previews and tests; [rememberFeedback] falls back to a local state there. */
val LocalFeedback = staticCompositionLocalOf<FeedbackState?> { null }

@Composable
fun rememberFeedback(): FeedbackState = LocalFeedback.current ?: remember { FeedbackState() }

/**
 * The banner itself; the shell places it over everything at the top. Drops in, stays [SHOW_MS] (longer with an
 * action), fades out; tap to dismiss early. Reduced motion: fade only. Announced politely to TalkBack.
 */
@Composable
fun FeedbackHost(
    state: FeedbackState,
    modifier: Modifier = Modifier,
) {
    val message = state.current ?: return
    val reduced = rememberReducedMotion()
    val haptics = rememberHaptics()
    val alpha = remember(message.id) { Animatable(0f) }
    val drop = remember(message.id) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(message.id) {
        if (message.tone == Tone.Danger) haptics.reject()
        if (!reduced) launch { drop.animateTo(1f, tween(IN_MS, easing = FastOutSlowInEasing)) }
        alpha.animateTo(1f, tween(IN_MS, easing = FastOutSlowInEasing))
        delay(if (message.actionLabel != null) SHOW_WITH_ACTION_MS else SHOW_MS)
        alpha.animateTo(0f, tween(OUT_MS, easing = LinearEasing))
        state.dismiss()
    }
    Box(
        modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        FeedbackCard(
            message,
            onDismiss = state::dismiss,
            modifier =
                Modifier.graphicsLayer {
                    this.alpha = alpha.value
                    translationY = -(1f - drop.value) * Drop.toPx()
                },
        )
    }
}

/**
 * Floating glass toast (blurs what is under it, like the website's cards) with a border and icon in the tone's
 * colour; the text stays in the normal ink so it passes contrast over anything.
 */
@Composable
private fun FeedbackCard(
    message: FeedbackMessage,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = message.tone.accent()
    val content = MaterialTheme.colorScheme.onSurface
    val icon =
        when (message.tone) {
            Tone.Danger -> Icons.Outlined.ErrorOutline
            Tone.Signal, Tone.Warning -> Icons.Outlined.WarningAmber
            Tone.Success -> Icons.Outlined.CheckCircle
            else -> Icons.Outlined.Info
        }
    Row(
        modifier
            .widthIn(max = MaxWidth)
            .fillMaxWidth()
            .glass(MaterialTheme.shapes.medium, GlassDefaults.chrome().copy(border = accent.copy(alpha = 0.6f)))
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClickLabel = "Dismiss", onClick = onDismiss)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .heightIn(min = 48.dp)
            .padding(start = 16.dp, end = if (message.actionLabel != null) 4.dp else 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
        Text(message.text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = content)
        if (message.actionLabel != null && message.onAction != null) {
            TextButton(onClick = {
                message.onAction.invoke()
                onDismiss()
            }) {
                Text(
                    message.actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = GiuTheme.colors.signalText,
                )
            }
        }
    }
}
