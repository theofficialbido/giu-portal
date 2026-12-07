package app.giuportal.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.giuportal.core.ui.theme.GiuTheme

private const val DISABLED_ALPHA = 0.45f
private val ButtonHeight = 50.dp
private val ButtonShape = RoundedCornerShape(12.dp)

/**
 * A filter chip: an outlined pill; selected is a solid marigold pill with black text. Use for filters
 * ([role] Checkbox) and for single choices ([role] RadioButton, the default) in place of segmented buttons.
 */
@Composable
fun PillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    role: Role = Role.RadioButton,
) {
    val scheme = MaterialTheme.colorScheme
    val c = GiuTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val haptics = rememberHaptics()
    val content = if (selected) scheme.onPrimary else scheme.onSurface
    Row(
        modifier
            .heightIn(min = 40.dp)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .pressScale(interaction)
            .clip(CircleShape)
            .then(
                if (selected) {
                    Modifier.background(scheme.primary)
                } else {
                    Modifier.background(c.glassFill).border(1.dp, c.glassBorder, CircleShape)
                },
            ).selectable(
                selected = selected,
                enabled = enabled,
                role = role,
                interactionSource = interaction,
                indication = null,
                onClick = {
                    haptics.tick()
                    onClick()
                },
            ).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1)
    }
}

/**
 * A glass track with one marigold segment selected. For two to
 * four short options; each segment is a 44dp tall radio button.
 */
@Composable
fun SegmentedPills(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberHaptics()
    Row(
        modifier
            .heightIn(min = 52.dp)
            .glass(MaterialTheme.shapes.medium, GlassDefaults.card())
            .padding(4.dp)
            .selectableGroup(),
    ) {
        options.forEachIndexed { i, label ->
            val selected = i == selectedIndex
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .fillMaxHeight()
                    .clip(MaterialTheme.shapes.small)
                    .background(if (selected) scheme.primary else Color.Transparent)
                    .selectable(selected = selected, role = Role.RadioButton) {
                        if (!selected) {
                            haptics.tick()
                            onSelect(i)
                        }
                    }.padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) scheme.onPrimary else GiuTheme.colors.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun BaseButton(
    text: String,
    onClick: () -> Unit,
    fill: Color,
    content: Color,
    modifier: Modifier,
    enabled: Boolean,
    loading: Boolean,
    icon: ImageVector?,
    border: Color? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .heightIn(min = ButtonHeight)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .pressScale(interaction)
            .clip(ButtonShape)
            .background(fill)
            .then(if (border != null) Modifier.border(1.dp, border, ButtonShape) else Modifier)
            .clickable(
                enabled = enabled && !loading,
                role = Role.Button,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(18.dp), color = content, strokeWidth = 2.dp)
        } else if (icon != null) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1)
    }
}

/** The main action on a screen or sheet: solid marigold with black text ("Sign in", "Save", "Add coursework"). */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
) = BaseButton(
    text,
    onClick,
    MaterialTheme.colorScheme.primary,
    MaterialTheme.colorScheme.onPrimary,
    modifier,
    enabled,
    loading,
    icon,
)

/** A secondary action: glass with a hairline border ("Cancel", "Use device lock"). */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
) = BaseButton(
    text,
    onClick,
    GiuTheme.colors.glassFill,
    MaterialTheme.colorScheme.onSurface,
    modifier,
    enabled,
    loading,
    icon,
    border = GiuTheme.colors.glassBorder,
)

/** A tinted action in [color] at low alpha with full-colour text. */
@Composable
fun TonalButton(
    text: String,
    onClick: () -> Unit,
    color: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
) = BaseButton(text, onClick, color.copy(alpha = TONAL_ALPHA), color, modifier, enabled, loading, icon)

private const val TONAL_ALPHA = 0.14f

/** Colours for any Material outlined text field so it matches: glass fill, hairline border, marigold when focused. */
@Composable
fun glassTextFieldColors(): TextFieldColors {
    val c = GiuTheme.colors
    val scheme = MaterialTheme.colorScheme
    return OutlinedTextFieldDefaults.colors(
        focusedContainerColor = c.glassFill,
        unfocusedContainerColor = c.glassFill,
        disabledContainerColor = c.glassFill,
        errorContainerColor = c.glassFill,
        focusedBorderColor = scheme.primary,
        unfocusedBorderColor = c.glassBorder,
        focusedLabelColor = c.signalText,
        cursorColor = scheme.primary,
    )
}

/** The rounded shape text fields use, so they line up with buttons. */
val GlassFieldShape = ButtonShape

/** Switch colours: marigold track with a black thumb when on, glass track when off. */
@Composable
fun glassSwitchColors(): SwitchColors {
    val scheme = MaterialTheme.colorScheme
    val c = GiuTheme.colors
    return SwitchDefaults.colors(
        checkedThumbColor = scheme.onPrimary,
        checkedTrackColor = scheme.primary,
        checkedBorderColor = scheme.primary,
        uncheckedThumbColor = c.inkMuted,
        uncheckedTrackColor = c.glassFill,
        uncheckedBorderColor = c.glassBorder,
    )
}
