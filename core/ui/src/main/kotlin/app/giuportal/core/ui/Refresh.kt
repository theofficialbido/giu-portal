package app.giuportal.core.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.giuportal.core.ui.theme.GiuTheme
import kotlinx.coroutines.delay

/** How long the pull indicator stays after a pull before it retracts, even if the sync is still running. */
private const val INDICATOR_HOLD_MS = 1000L
private const val DROP_IN_MS = 220
private const val HOLD_MS = 380L
private const val FADE_OUT_MS = 200
private const val STATIC_HOLD_MS = 700L
private const val STATIC_FADE_MS = 120
private const val IDLE_BAR_FRACTION = 0.35f
private val DropDistance = 24.dp

private enum class Completion { Updated, Failed }

/**
 * Pull-to-refresh wrapper for synced screens.
 *
 * - The pull indicator shows for about a second after a pull, then retracts even if the sync is still running; while it
 *   runs, a thin line along the top edge shows (static under reduced motion) and the content stays usable.
 * - When [refreshing] goes true to false, a short pill drops in ("Updated" with a check, or "Couldn't update" when
 *   [error] is non-null at that moment) and fades out. Reduced motion: no movement, a brief static pill.
 * - The pill follows a pull the user made; [showCompletion] = true also shows it for syncs the user did not start.
 * - A pulled refresh ends with a confirm (or reject) haptic.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefreshableContent(
    refreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    showCompletion: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val reduced = rememberReducedMotion()
    val refreshingNow by rememberUpdatedState(refreshing)
    val errorNow by rememberUpdatedState(if (LocalShowErrors.current) error else null)
    val showAlways by rememberUpdatedState(showCompletion)
    var pulled by remember { mutableStateOf(false) }
    var indicatorHeld by remember { mutableStateOf(false) }
    var wasRefreshing by remember { mutableStateOf(refreshing) }
    var completion by remember { mutableStateOf<Completion?>(null) }

    LaunchedEffect(indicatorHeld) {
        if (indicatorHeld) {
            delay(INDICATOR_HOLD_MS)
            indicatorHeld = false
            if (!refreshingNow) pulled = false
        }
    }
    val haptics = rememberHaptics()
    LaunchedEffect(refreshing) {
        if (wasRefreshing && !refreshing) {
            if (pulled) {
                if (errorNow != null) haptics.reject() else haptics.confirm()
            }
            if (pulled || showAlways) completion = if (errorNow != null) Completion.Failed else Completion.Updated
            pulled = false
        }
        wasRefreshing = refreshing
    }

    PullToRefreshBox(
        isRefreshing = indicatorHeld,
        onRefresh = {
            pulled = true
            indicatorHeld = true
            onRefresh()
        },
        modifier = modifier,
    ) {
        content()
        if (refreshing && !indicatorHeld) {
            if (reduced) {
                LinearProgressIndicator(
                    progress = { IDLE_BAR_FRACTION },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                )
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
            }
        }
        completion?.let { kind ->
            AnimatedCompletion(kind, reduced, Modifier.align(Alignment.TopCenter)) { completion = null }
        }
    }
}

@Composable
private fun AnimatedCompletion(
    kind: Completion,
    reduced: Boolean,
    modifier: Modifier,
    onDone: () -> Unit,
) {
    val alpha = remember { Animatable(0f) }
    val drop = remember { Animatable(0f) }
    LaunchedEffect(kind) {
        if (reduced) {
            alpha.animateTo(1f, tween(STATIC_FADE_MS, easing = LinearEasing))
            delay(STATIC_HOLD_MS)
            alpha.animateTo(0f, tween(STATIC_FADE_MS, easing = LinearEasing))
        } else {
            val dropIn = tween<Float>(DROP_IN_MS, easing = FastOutSlowInEasing)
            alpha.animateTo(1f, dropIn)
            drop.animateTo(1f, dropIn)
            delay(HOLD_MS)
            alpha.animateTo(0f, tween(FADE_OUT_MS, easing = LinearEasing))
        }
        onDone()
    }
    RefreshPill(
        failed = kind == Completion.Failed,
        modifier =
            modifier
                .padding(top = 8.dp)
                .graphicsLayer {
                    this.alpha = alpha.value
                    translationY = if (reduced) 0f else -(1f - drop.value) * DropDistance.toPx()
                },
    )
}

/** The confirmation pill: a glass "Updated" with a green check, or "Couldn't update" with a red border. */
@Composable
fun RefreshPill(
    failed: Boolean,
    modifier: Modifier = Modifier,
) {
    val content = MaterialTheme.colorScheme.onSurface
    val icon = if (failed) Icons.Outlined.ErrorOutline else Icons.Outlined.CheckCircle
    val tint = if (failed) GiuTheme.colors.danger else GiuTheme.colors.success
    val look = GlassDefaults.chrome()
    Row(
        modifier
            .glass(CircleShape, if (failed) look.copy(border = tint.copy(alpha = 0.6f)) else look)
            .padding(start = 10.dp, end = 14.dp, top = 6.dp, bottom = 6.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        Text(if (failed) "Couldn't update" else "Updated", style = MaterialTheme.typography.labelLarge, color = content)
    }
}
