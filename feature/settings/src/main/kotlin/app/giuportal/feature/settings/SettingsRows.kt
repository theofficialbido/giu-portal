package app.giuportal.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.giuportal.core.ui.GlassDialog
import app.giuportal.core.ui.GlassSheet
import app.giuportal.core.ui.ListRow
import app.giuportal.core.ui.PrimaryButton
import app.giuportal.core.ui.glassSwitchColors
import app.giuportal.core.ui.rememberHaptics
import app.giuportal.core.ui.theme.GiuTheme

private const val ICON_TINT_ALPHA = 0.14f

/** The row's icon: rounded, in the accent, on a soft accent tile, the same size in every row. */
@Composable
internal fun RowIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
) {
    val accent = GiuTheme.colors.signalText
    Box(
        modifier
            .size(36.dp)
            .clip(MaterialTheme.shapes.small)
            .background(accent.copy(alpha = ICON_TINT_ALPHA)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
    }
}

/** The current value at the end of a row, muted, on one line. */
@Composable
private fun RowValue(value: String) {
    Text(
        value,
        style = MaterialTheme.typography.bodyMedium,
        color = GiuTheme.colors.inkMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.widthIn(max = 160.dp),
    )
}

/**
 * A one-line settings row: icon, title and the current [value]. With [onClick] it opens something (a sheet, a
 * dialog) and shows a chevron.
 */
@Composable
internal fun SettingRow(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    supporting: String? = null,
    onClick: (() -> Unit)? = null,
) {
    ListRow(
        title,
        modifier = modifier,
        supporting = supporting,
        leading = { RowIcon(icon) },
        trailing =
            if (value == null && onClick == null) {
                null
            } else {
                {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (value != null) RowValue(value)
                        if (onClick != null) {
                            Icon(
                                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = GiuTheme.colors.inkMuted,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
            },
        onClick = onClick,
    )
}

/**
 * A row the whole of which toggles [checked]; the Switch is a passive indicator. [onInfo] adds a round "About this"
 * button that opens the full explanation, so the row itself can stay short.
 */
@Composable
internal fun SwitchSettingRow(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    onInfo: (() -> Unit)? = null,
) {
    ListRow(
        title,
        modifier = modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        supporting = supporting,
        leading = { RowIcon(icon) },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onInfo != null) InfoButton(title, onInfo)
                Switch(checked = checked, onCheckedChange = null, colors = glassSwitchColors())
            }
        },
    )
}

@Composable
private fun InfoButton(
    about: String,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = "About $about" }) {
        Icon(
            Icons.Rounded.Info,
            contentDescription = null,
            tint = GiuTheme.colors.inkMuted,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** A sheet that picks one of [options] (value to label), with a check on the current one. Closes on a pick. */
@Composable
internal fun <T> OptionSheet(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    footnote: String? = null,
) {
    val haptics = rememberHaptics()
    GlassSheet(onDismissRequest = onDismiss, title = title) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp)
                .selectableGroup(),
        ) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clip(MaterialTheme.shapes.small)
                        .selectable(selected = isSelected, role = Role.RadioButton) {
                            haptics.tick()
                            onSelect(value)
                            onDismiss()
                        }.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (isSelected) GiuTheme.colors.signalText else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (isSelected) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = null,
                            tint = GiuTheme.colors.signalText,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
            if (footnote != null) {
                Text(
                    footnote,
                    style = MaterialTheme.typography.bodySmall,
                    color = GiuTheme.colors.inkMuted,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp),
                )
            }
        }
    }
}

/** A titled sheet with padded, scrolling content, for the longer or rarer settings. */
@Composable
internal fun SettingsSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassSheet(onDismissRequest = onDismiss, title = title) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
    }
}

/** What a setting means, in full: the long explanations that used to sit under the switches. */
@Composable
internal fun InfoDialog(
    title: String,
    text: String,
    onDismiss: () -> Unit,
) {
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { PrimaryButton(text = "Got it", onClick = onDismiss) },
    )
}
