package app.giuportal.core.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.giuportal.core.ui.theme.GiuTheme

tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

/**
 * Marks the window FLAG_SECURE while this is on screen: no screenshots, no screen recording, blank in recents.
 * Used on Grades, Transcript and Financials.
 */
@Composable
fun SecureScreen() {
    val activity = LocalContext.current.findActivity() ?: return
    DisposableEffect(activity) {
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

/** Section heading (Poppins titleLarge) with an optional trailing [action]; 24dp above, 8dp below. */
@Composable
fun SectionHeader(
    text: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        action?.invoke()
    }
}

private val DividerThickness = 1.dp
private val LocalInListGroup = compositionLocalOf { false }

/** Glass card that holds related [ListRow]s separated by hairline dividers. */
@Composable
fun ListGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier.fillMaxWidth().glass(MaterialTheme.shapes.medium, GlassDefaults.card())) {
        // Rows draw their divider in their last pixel row; trimming that much off the bottom hides the last one.
        Column(
            Modifier
                .layout { measurable, constraints ->
                    val p = measurable.measure(constraints)
                    val trim = DividerThickness.roundToPx()
                    layout(p.width, (p.height - trim).coerceAtLeast(0)) { p.place(0, 0) }
                }.clip(MaterialTheme.shapes.medium),
        ) {
            CompositionLocalProvider(LocalInListGroup provides true) { content() }
        }
    }
}

/** Standard row: headline, optional supporting line, leading/trailing slots. 56dp minimum, merged for TalkBack. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ListRow(
    headline: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val inGroup = LocalInListGroup.current
    val divider = GiuTheme.colors.glassBorder
    val thickness = with(androidx.compose.ui.platform.LocalDensity.current) { DividerThickness.toPx() }
    val inset = with(androidx.compose.ui.platform.LocalDensity.current) { 16.dp.toPx() }
    Row(
        modifier
            .fillMaxWidth()
            .then(
                if (inGroup) {
                    Modifier.drawBehind {
                        drawRect(
                            divider,
                            topLeft = Offset(inset, size.height - thickness),
                            size =
                                androidx.compose.ui.geometry
                                    .Size(size.width - inset, thickness),
                        )
                    }
                } else {
                    Modifier
                },
            ).then(
                if (onClick != null || onLongClick != null) {
                    Modifier.combinedClickable(onClick = onClick ?: {}, onLongClick = onLongClick)
                } else {
                    Modifier
                },
            ).semantics(mergeDescendants = true) {}
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(headline, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            if (supporting != null) {
                Text(supporting, style = MaterialTheme.typography.bodyMedium, color = GiuTheme.colors.inkMuted)
            }
        }
        trailing?.invoke()
    }
}

/**
 * The Upcoming-slot card: glass with a marigold-tinted border. Content colour is
 * [onBoard][app.giuportal.core.ui.theme.GiuExtendedColors.onBoard]; accents use `boardAccent`.
 */
@Composable
fun BoardPanel(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .glass(
                MaterialTheme.shapes.large,
                GlassDefaults.card().copy(
                    fill = GiuTheme.colors.board,
                    border = GiuTheme.colors.boardAccent.copy(alpha = 0.35f),
                ),
            ).padding(20.dp),
    ) {
        CompositionLocalProvider(LocalContentColor provides GiuTheme.colors.onBoard) { content() }
    }
}

/** Meaning of a [StatusPill] or [Banner]. Signal is the marigold accent, kept for "now" and "needs you". */
enum class Tone { Neutral, Info, Signal, Danger, Success, Warning }

/** The full-strength colour of [this] tone, for icons, borders and text. */
@Composable
fun Tone.accent(): Color =
    when (this) {
        Tone.Neutral -> GiuTheme.colors.inkMuted
        Tone.Info -> GiuTheme.colors.info
        Tone.Signal -> GiuTheme.colors.signalText
        Tone.Danger -> GiuTheme.colors.danger
        Tone.Success -> GiuTheme.colors.success
        Tone.Warning -> GiuTheme.colors.warning
    }

/** Small fully-rounded label. Signal is solid marigold with black text; other tones are a tint with full-colour text. */
@Composable
fun StatusPill(
    text: String,
    tone: Tone,
    modifier: Modifier = Modifier,
) {
    val (fill, content) =
        if (tone == Tone.Signal) {
            GiuTheme.colors.signal to GiuTheme.colors.onSignal
        } else {
            tone.accent().copy(alpha = 0.16f) to tone.accent()
        }
    Box(
        modifier
            .heightIn(min = 24.dp)
            .clip(CircleShape)
            .background(fill)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = content)
    }
}

/** Settings, "Show error messages". Off hides sync and download errors; [Banner]s marked essential still show. */
val LocalShowErrors = staticCompositionLocalOf { true }

/**
 * Inline notice for errors and warnings, with an optional text-button action ("Sign in again"). A danger banner is
 * hidden when the user turned error messages off, unless it is [essential] (sign-in, lock and security problems).
 */
@Composable
fun Banner(
    message: String,
    tone: Tone,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    icon: ImageVector? = null,
    essential: Boolean = false,
) {
    if (tone == Tone.Danger && !essential && !LocalShowErrors.current) return
    val accent = tone.accent()
    val vector =
        icon
            ?: when (tone) {
                Tone.Danger -> Icons.Outlined.ErrorOutline
                Tone.Signal -> Icons.Outlined.WarningAmber
                else -> Icons.Outlined.Info
            }
    Row(
        modifier
            .fillMaxWidth()
            .glass(MaterialTheme.shapes.medium, GlassDefaults.tinted(accent))
            .padding(start = 16.dp, end = if (actionLabel != null) 8.dp else 16.dp, top = 10.dp, bottom = 10.dp)
            .heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(vector, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) { Text(actionLabel, color = accent) }
        }
    }
}

/** Glass card for genuinely standalone things (an exam, a course item); prefer [ListGroup] for lists. */
@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    look: GlassLook = GlassDefaults.card(),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassSurface(modifier.fillMaxWidth(), look = look, onClick = onClick) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

/** Centred empty state; pass [actionLabel] and [onAction] to offer the action that fills it ("Refresh now"). */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(48.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = GiuTheme.colors.inkMuted,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            PrimaryButton(actionLabel, onClick = onAction)
        }
    }
}
