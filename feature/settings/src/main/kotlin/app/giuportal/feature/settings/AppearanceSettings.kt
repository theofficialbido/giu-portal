package app.giuportal.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.giuportal.core.data.settings.AppSettings
import app.giuportal.core.data.settings.ThemeMode
import app.giuportal.core.ui.GlassDefaults
import app.giuportal.core.ui.PrimaryButton
import app.giuportal.core.ui.SegmentedPills
import app.giuportal.core.ui.glass
import app.giuportal.core.ui.rememberHaptics
import app.giuportal.core.ui.theme.GiuTheme
import app.giuportal.core.ui.theme.WallpaperColorsAvailable
import app.giuportal.model.theme.ThemeSpec
import app.giuportal.model.theme.Themes

internal val THEME_MODES = listOf(ThemeMode.SYSTEM to "System", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark")

/** Names for the Custom swatches, in [Themes.SWATCHES] order, so TalkBack can say which one is which. */
private val SWATCH_NAMES =
    listOf(
        "Marigold",
        "Yellow",
        "Peach",
        "Lime",
        "Teal",
        "Cyan",
        "Sky",
        "Blue",
        "Indigo",
        "Violet",
        "Purple",
        "Fuchsia",
        "Pink",
        "Sand",
        "Slate",
        "Zinc",
    )

/** The name of the colour theme [settings] draws, for the row value and the selected card. */
internal fun themeName(settings: AppSettings): String =
    when {
        settings.wallpaperColors && WallpaperColorsAvailable -> "Wallpaper"
        settings.themePreset == Themes.CUSTOM -> "Custom"
        else -> (Themes.preset(settings.themePreset) ?: Themes.MARIGOLD).name
    }

/**
 * Settings, Appearance: light or dark, the colour theme (preset cards, Custom), and wallpaper colours on Android 12
 * and later. Everything applies the moment it is picked.
 */
@Composable
internal fun AppearanceRows(
    settings: AppSettings,
    onMode: (ThemeMode) -> Unit,
    onPreset: (String) -> Unit,
    onCustom: () -> Unit,
    onWallpaper: (Boolean) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RowIcon(Icons.Rounded.Contrast)
            Text("Theme", style = MaterialTheme.typography.titleMedium)
        }
        SegmentedPills(
            options = THEME_MODES.map { it.second },
            selectedIndex = THEME_MODES.indexOfFirst { it.first == settings.themeMode },
            onSelect = { onMode(THEME_MODES[it].first) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
    val wallpaper = settings.wallpaperColors && WallpaperColorsAvailable
    Column(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RowIcon(Icons.Rounded.Palette)
            Text("Colour", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(themeName(settings), style = MaterialTheme.typography.bodyMedium, color = GiuTheme.colors.inkMuted)
        }
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Themes.PRESETS.forEach { spec ->
                ThemeCard(
                    spec = spec,
                    selected = !wallpaper && settings.themePreset == spec.id,
                    onClick = { onPreset(spec.id) },
                )
            }
            ThemeCard(
                spec = remember(settings.themeAccent) { Themes.custom(settings.themeAccent) },
                selected = !wallpaper && settings.themePreset == Themes.CUSTOM,
                onClick = onCustom,
                custom = true,
            )
        }
    }
    if (WallpaperColorsAvailable) {
        SwitchSettingRow(
            Icons.Rounded.Wallpaper,
            "Wallpaper colours",
            wallpaper,
            onWallpaper,
            supporting = "Takes the accent from your wallpaper. Text stays readable.",
        )
    }
}

/**
 * A preset's preview: a little glass tile with the theme's glow and accent in the current mode, its name, and a check
 * on the selected one. A radio button for TalkBack.
 */
@Composable
private fun ThemeCard(
    spec: ThemeSpec,
    selected: Boolean,
    onClick: () -> Unit,
    custom: Boolean = false,
) {
    val p = spec.palette(GiuTheme.isDark)
    val accent = Color(p.primary)
    val glow = Color(p.glowWarm)
    val cool = Color(p.glowCool)
    val haptics = rememberHaptics()
    val shape = MaterialTheme.shapes.medium
    Column(
        Modifier
            .width(84.dp)
            .glass(shape, GlassDefaults.card())
            .then(if (selected) Modifier.border(2.dp, GiuTheme.colors.signalText, shape) else Modifier)
            .clip(shape)
            .selectable(selected = selected, role = Role.RadioButton) {
                haptics.tick()
                onClick()
            }.semantics { contentDescription = if (custom) "Custom colour" else "${spec.name} theme" }
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(44.dp)
                .drawBehind {
                    drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.9f), Color.Transparent)), size.width)
                    drawCircle(cool.copy(alpha = 0.6f), size.width * 0.22f, center.copy(x = size.width * 0.85f))
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(accent),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    selected -> {
                        Icon(
                            Icons.Rounded.Check,
                            null,
                            tint = Color(p.onPrimary),
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    custom -> {
                        Icon(Icons.Rounded.Add, null, tint = Color(p.onPrimary), modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
        Text(
            if (custom) "Custom" else spec.name,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) GiuTheme.colors.signalText else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

/**
 * Custom colour: 16 swatches and a hue slider. The preview shows the derived theme in the current mode; the shade
 * is adjusted where needed so text on buttons, glass and the board stays at 4.5:1 ([Themes.custom]).
 */
@Composable
internal fun CustomThemeSheet(
    current: Int,
    onSave: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var accent by rememberSaveable { mutableIntStateOf(current) }
    val spec = remember(accent) { Themes.custom(accent) }
    val p = spec.palette(GiuTheme.isDark)
    val haptics = rememberHaptics()
    SettingsSheet(title = "Custom colour", onDismiss = onDismiss) {
        // Preview: a button and accent text on glass, as the theme would draw them.
        Row(
            Modifier
                .fillMaxWidth()
                .glass(MaterialTheme.shapes.medium, GlassDefaults.card())
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .heightIn(min = 40.dp)
                    .clip(CircleShape)
                    .background(Color(p.primary))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("Now", style = MaterialTheme.typography.labelLarge, color = Color(p.onPrimary))
            }
            Column(Modifier.weight(1f)) {
                Text("Slot 3 · 11:45", style = MaterialTheme.typography.titleMedium, color = Color(p.signalText))
                Text(
                    "Preview",
                    style = MaterialTheme.typography.bodySmall,
                    color = GiuTheme.colors.inkMuted,
                )
            }
        }
        FlowRow(
            Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Themes.SWATCHES.forEachIndexed { i, swatch ->
                val selected = swatch == accent
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .selectable(selected = selected, role = Role.RadioButton) {
                            haptics.tick()
                            accent = swatch
                        }.semantics { contentDescription = SWATCH_NAMES.getOrElse(i) { Themes.hex(swatch) } },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(if (selected) 40.dp else 36.dp)
                            .clip(CircleShape)
                            .background(Color(swatch))
                            .then(
                                if (selected) {
                                    Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                } else {
                                    Modifier
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            Icon(Icons.Rounded.Check, null, tint = Color.Black, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
        HueSlider(Themes.hue(accent)) { accent = Themes.accentForHue(it) }
        Text(
            "Your exact shade may be darkened or lightened a little so text stays readable, and it is kept away from " +
                "the red of errors and the green of confirmations.",
            style = MaterialTheme.typography.bodySmall,
            color = GiuTheme.colors.inkMuted,
        )
        PrimaryButton(
            text = "Use this colour",
            onClick = {
                onSave(accent)
                onDismiss()
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private val HUE_STOPS = (0..6).map { Color(Themes.accentForHue(it * 60f)) }
private val HUE_NAMES =
    listOf(
        30f to "Red",
        60f to "Orange",
        90f to "Yellow",
        150f to "Green",
        195f to "Cyan",
        255f to "Blue",
        285f to "Indigo",
        330f to "Purple",
        360f to "Pink",
    )

private fun hueName(hue: Float): String = HUE_NAMES.firstOrNull { hue < it.first }?.second ?: "Red"

/** Any hue: a rainbow track under a transparent Material slider, so it keeps the slider's TalkBack actions. */
@Composable
private fun HueSlider(
    hue: Float,
    onChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Any colour", style = MaterialTheme.typography.titleSmall)
        Box(contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .padding(horizontal = 10.dp)
                    .drawBehind {
                        drawRoundRect(
                            Brush.horizontalGradient(HUE_STOPS),
                            cornerRadius = CornerRadius(size.height / 2),
                        )
                    },
            )
            Slider(
                value = hue,
                onValueChange = onChange,
                valueRange = 0f..359f,
                colors =
                    SliderDefaults.colors(
                        thumbColor = Color(Themes.accentForHue(hue)),
                        activeTrackColor = Color.Transparent,
                        inactiveTrackColor = Color.Transparent,
                    ),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = "Hue"
                            stateDescription = hueName(hue)
                        },
            )
        }
    }
}
