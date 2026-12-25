package app.giuportal.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import app.giuportal.core.ui.theme.GiuTheme

/** Opens webmail. No longer drawn by [ScreenHeader] (Mail lives on Home and in the menu); kept so code compiles. */
val LocalOpenMail = staticCompositionLocalOf<(() -> Unit)?> { null }

/** Opens the app menu; provided by the app shell. When non-null every [ScreenHeader] shows a leading menu button. */
val LocalOpenMenu = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * Height the floating tab bar (and the gesture bar under it) covers at the bottom of a tab. Tabs scroll underneath
 * the glass bar, so add this to the bottom content padding of the tab's scrolling container; 0 off the tabs.
 */
val LocalFloatingBarPadding = staticCompositionLocalOf { 0.dp }

/**
 * The header at the top of each tab: a round glass menu button at the left ([LocalOpenMenu]), the title centred,
 * [actions] (usually [GlassIconButton]s) at the right. [subtitle] is usually the "Updated 5 min ago" line.
 */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val openMenu = LocalOpenMenu.current
    HeaderBar(
        title = title,
        subtitle = subtitle,
        modifier = modifier,
        leading = {
            if (openMenu != null) {
                GlassIconButton(Icons.Rounded.Menu, contentDescription = "Open menu", onClick = openMenu)
            }
        },
        actions = actions,
    )
}

/** The same header for drill-down screens, with a back button in place of the menu. Pads for the status bar. */
@Composable
fun DetailTopBar(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
) {
    HeaderBar(
        title = title,
        subtitle = null,
        modifier = Modifier.statusBarsPadding(),
        leading = {
            GlassIconButton(
                Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
            )
        },
        actions = actions,
    )
}

/**
 * Leading button, centred title block, trailing actions. The title stays centred on the screen: both sides reserve
 * the wider of the two button groups, and the title ellipsises in between.
 */
@Composable
private fun HeaderBar(
    title: String,
    subtitle: String?,
    modifier: Modifier,
    leading: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit,
) {
    Layout(
        contents =
            listOf(
                { Row { leading() } },
                {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            title,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.semantics { heading() },
                        )
                        if (subtitle != null) {
                            Text(
                                subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = GiuTheme.colors.inkMuted,
                                textAlign = TextAlign.Center,
                                // Two lines: the date and the sync time don't fit one on a narrow phone.
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                { Row(horizontalArrangement = Arrangement.spacedBy(4.dp), content = actions) },
            ),
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
    ) { (lead, mid, end), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val l = lead.first().measure(loose)
        val e = end.first().measure(loose)
        val gap = 8.dp.roundToPx()
        val side = maxOf(l.width, e.width)
        val midWidth = (constraints.maxWidth - 2 * (side + gap)).coerceAtLeast(0)
        val m = mid.first().measure(Constraints(maxWidth = midWidth))
        val height = maxOf(l.height, e.height, m.height, 48.dp.roundToPx())
        layout(constraints.maxWidth, height) {
            l.place(0, (height - l.height) / 2)
            m.place((constraints.maxWidth - m.width) / 2, (height - m.height) / 2)
            e.place(constraints.maxWidth - e.width, (height - e.height) / 2)
        }
    }
}
