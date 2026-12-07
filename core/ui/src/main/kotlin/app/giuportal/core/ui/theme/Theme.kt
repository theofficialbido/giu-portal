package app.giuportal.core.ui.theme

import android.content.res.Configuration
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.giuportal.core.ui.R
import app.giuportal.model.theme.Palette
import app.giuportal.model.theme.ThemeSpec
import app.giuportal.model.theme.Themes

// The colours live in :core:model (app.giuportal.model.theme.Themes): pure, unit tested, and readable by the widget.
// Marigold, the default, is GIU's original palette value for value; Settings, Appearance can pick another theme.

/**
 * Tokens the Material scheme has no slot for, in the app's palette: status colours, the glass surfaces, the ambient
 * glows and the session-type colours. The board and signal names are older; they now map onto the accent.
 */
@Immutable
data class GiuExtendedColors(
    /** Fill of the Upcoming-slot card; glass, so the ambient glow shows through. */
    val board: Color,
    val onBoard: Color,
    val onBoardMuted: Color,
    /** Accent highlight on [board]: the slot number, the time. */
    val boardAccent: Color,
    /** Accent fill for "now" and "soon": the running slot, an exam today. */
    val signal: Color,
    val onSignal: Color,
    /** Accent that is dark (light theme) or bright (dark theme) enough for small text on any glass. */
    val signalText: Color,
    val danger: Color,
    val success: Color,
    val warning: Color,
    val info: Color,
    /** Secondary text: supporting lines, captions, dates. */
    val inkMuted: Color,
    /** Tertiary text: hints and disabled labels. */
    val inkFaint: Color,
    /** The accent as a fill (marigold in the default theme). */
    val brandOrange: Color,
    val brandRed: Color,
    /** The Mail quick button on Home. */
    val mailBlue: Color,
    /** Tint of a glass card over the background. */
    val glassFill: Color,
    /** Tint of floating chrome (tab bar, toasts) when the content behind it is blurred. */
    val glassChrome: Color,
    /** Tint of floating chrome where blur is unavailable (Android 10 and 11): denser so text stays readable. */
    val glassChromeSolid: Color,
    val glassBorder: Color,
    /** The thin light rim along the top edge that makes glass read as glass. */
    val glassHighlight: Color,
    val glassShadow: Color,
    /** The two slow ambient glows behind everything: the accent, and a cool counterpart. */
    val glowWarm: Color,
    val glowCool: Color,
    val lecture: Color,
    val onLecture: Color,
    val tutorial: Color,
    val onTutorial: Color,
    val lab: Color,
    val onLab: Color,
    val quiz: Color,
    val onQuiz: Color,
    val other: Color,
    val onOther: Color,
)

/** The Material scheme for one mode of a theme. Roles GIU does not set keep Material's defaults, as before. */
fun Palette.toColorScheme(dark: Boolean): ColorScheme =
    if (dark) {
        darkColorScheme(
            primary = Color(primary),
            onPrimary = Color(onPrimary),
            primaryContainer = Color(primaryContainer),
            onPrimaryContainer = Color(onPrimaryContainer),
            secondary = Color(secondary),
            onSecondary = Color(onSecondary),
            secondaryContainer = Color(secondaryContainer),
            onSecondaryContainer = Color(onSecondaryContainer),
            tertiary = Color(tertiary),
            onTertiary = Color(onTertiary),
            tertiaryContainer = Color(tertiaryContainer),
            onTertiaryContainer = Color(onTertiaryContainer),
            background = Color(background),
            onBackground = Color(onBackground),
            surface = Color(surface),
            onSurface = Color(onSurface),
            surfaceVariant = Color(surfaceVariant),
            onSurfaceVariant = Color(onSurfaceVariant),
            surfaceTint = Color(surfaceTint),
            surfaceBright = Color(surfaceBright),
            surfaceDim = Color(surfaceDim),
            surfaceContainerLowest = Color(surfaceContainerLowest),
            surfaceContainerLow = Color(surfaceContainerLow),
            surfaceContainer = Color(surfaceContainer),
            surfaceContainerHigh = Color(surfaceContainerHigh),
            surfaceContainerHighest = Color(surfaceContainerHighest),
            outline = Color(outline),
            outlineVariant = Color(outlineVariant),
            error = Color(error),
            onError = Color(onError),
            errorContainer = Color(errorContainer),
            onErrorContainer = Color(onErrorContainer),
            scrim = Color(scrim),
        )
    } else {
        lightColorScheme(
            primary = Color(primary),
            onPrimary = Color(onPrimary),
            primaryContainer = Color(primaryContainer),
            onPrimaryContainer = Color(onPrimaryContainer),
            secondary = Color(secondary),
            onSecondary = Color(onSecondary),
            secondaryContainer = Color(secondaryContainer),
            onSecondaryContainer = Color(onSecondaryContainer),
            tertiary = Color(tertiary),
            onTertiary = Color(onTertiary),
            tertiaryContainer = Color(tertiaryContainer),
            onTertiaryContainer = Color(onTertiaryContainer),
            background = Color(background),
            onBackground = Color(onBackground),
            surface = Color(surface),
            onSurface = Color(onSurface),
            surfaceVariant = Color(surfaceVariant),
            onSurfaceVariant = Color(onSurfaceVariant),
            surfaceTint = Color(surfaceTint),
            surfaceBright = Color(surfaceBright),
            surfaceDim = Color(surfaceDim),
            surfaceContainerLowest = Color(surfaceContainerLowest),
            surfaceContainerLow = Color(surfaceContainerLow),
            surfaceContainer = Color(surfaceContainer),
            surfaceContainerHigh = Color(surfaceContainerHigh),
            surfaceContainerHighest = Color(surfaceContainerHighest),
            outline = Color(outline),
            outlineVariant = Color(outlineVariant),
            error = Color(error),
            onError = Color(onError),
            errorContainer = Color(errorContainer),
            onErrorContainer = Color(onErrorContainer),
            scrim = Color(scrim),
        )
    }

/** GIU's own tokens for one mode of a theme. */
fun Palette.toExtendedColors(): GiuExtendedColors =
    GiuExtendedColors(
        board = Color(board),
        onBoard = Color(onBoard),
        onBoardMuted = Color(onBoardMuted),
        boardAccent = Color(boardAccent),
        signal = Color(signal),
        onSignal = Color(onSignal),
        signalText = Color(signalText),
        danger = Color(danger),
        success = Color(success),
        warning = Color(warning),
        info = Color(info),
        inkMuted = Color(inkMuted),
        inkFaint = Color(inkFaint),
        brandOrange = Color(brandOrange),
        brandRed = Color(brandRed),
        mailBlue = Color(mailBlue),
        glassFill = Color(glassFill),
        glassChrome = Color(glassChrome),
        glassChromeSolid = Color(glassChromeSolid),
        glassBorder = Color(glassBorder),
        glassHighlight = Color(glassHighlight),
        glassShadow = Color(glassShadow),
        glowWarm = Color(glowWarm),
        glowCool = Color(glowCool),
        lecture = Color(lecture),
        onLecture = Color(onLecture),
        tutorial = Color(tutorial),
        onTutorial = Color(onTutorial),
        lab = Color(lab),
        onLab = Color(onLab),
        quiz = Color(quiz),
        onQuiz = Color(onQuiz),
        other = Color(other),
        onOther = Color(onOther),
    )

private val MarigoldLightExtended = Themes.MARIGOLD.light.toExtendedColors()
private val MarigoldDarkExtended = Themes.MARIGOLD.dark.toExtendedColors()
private val MarigoldLightScheme = Themes.MARIGOLD.light.toColorScheme(dark = false)
private val MarigoldDarkScheme = Themes.MARIGOLD.dark.toColorScheme(dark = true)

private val LocalExtended = staticCompositionLocalOf { MarigoldLightExtended }
private val LocalDark = staticCompositionLocalOf { false }
private val LocalThemeSpec = staticCompositionLocalOf { Themes.MARIGOLD }

private val Poppins =
    FontFamily(
        Font(R.font.poppins_regular, FontWeight.Normal),
        Font(R.font.poppins_medium, FontWeight.Medium),
        Font(R.font.poppins_semibold, FontWeight.SemiBold),
        Font(R.font.poppins_bold, FontWeight.Bold),
    )

private const val TNUM = "tnum"

private fun poppins(
    weight: FontWeight,
    size: Int,
    line: Int,
    tracking: Double = 0.0,
) = TextStyle(
    fontFamily = Poppins,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.sp,
)

private val GiuTypography =
    Typography(
        displayLarge = poppins(FontWeight.Bold, 40, 48),
        displaySmall = poppins(FontWeight.Bold, 30, 38),
        headlineMedium = poppins(FontWeight.SemiBold, 24, 32),
        headlineSmall = poppins(FontWeight.SemiBold, 20, 28),
        titleLarge = poppins(FontWeight.SemiBold, 18, 26),
        titleMedium = poppins(FontWeight.SemiBold, 16, 24),
        titleSmall = poppins(FontWeight.SemiBold, 14, 20),
        bodyLarge = poppins(FontWeight.Normal, 16, 24),
        bodyMedium = poppins(FontWeight.Normal, 14, 21),
        bodySmall = poppins(FontWeight.Normal, 12, 18),
        labelLarge = poppins(FontWeight.SemiBold, 14, 20),
        labelMedium = poppins(FontWeight.Medium, 12, 16, tracking = 0.3),
        labelSmall = poppins(FontWeight.Medium, 11, 14, tracking = 0.5),
    )

private val GiuShapes =
    Shapes(
        extraSmall = RoundedCornerShape(6.dp),
        small = RoundedCornerShape(10.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(20.dp),
        extraLarge = RoundedCornerShape(32.dp),
    )

/** Switches a style to tabular figures so digits line up in columns. */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = TNUM)

/** Small uppercase section label ("FREE UNTIL NEXT CLASS"), used above groups. */
val Overline: TextStyle = poppins(FontWeight.SemiBold, 11, 14, tracking = 0.8)

object GiuTheme {
    val colors: GiuExtendedColors
        @Composable @ReadOnlyComposable
        get() = LocalExtended.current

    /** True in the dark theme; glass and glow tuning differ between the two. */
    val isDark: Boolean
        @Composable @ReadOnlyComposable
        get() = LocalDark.current

    /** The colour theme being drawn: Marigold unless the user picked another in Settings, Appearance. */
    val spec: ThemeSpec
        @Composable @ReadOnlyComposable
        get() = LocalThemeSpec.current
}

/** Wallpaper colours can be used (Android 12 and later). */
@get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
val WallpaperColorsAvailable: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * The colour theme for what the user saved in Settings, Appearance: a preset id ([Themes.CUSTOM] uses [customAccent]),
 * or, with [wallpaperColors] on Android 12 and later, a theme derived from the wallpaper's accent. Each is derived
 * with GIU's glass and contrast rules, so the wallpaper only changes the accent, never readability.
 */
@Composable
fun rememberThemeSpec(
    presetId: String,
    customAccent: Int,
    wallpaperColors: Boolean,
): ThemeSpec {
    if (wallpaperColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        // system_accent1_200 is the wallpaper's accent at tone 80: bright, like marigold. A new wallpaper palette
        // arrives as a configuration change, which recomposes this and reads it again.
        val seed = LocalResources.current.getColor(android.R.color.system_accent1_200, null)
        return remember(seed) { Themes.wallpaper(seed) }
    }
    return remember(presetId, customAccent) { Themes.resolve(presetId, customAccent) }
}

/**
 * GIU's look: near-black or white, glass over two ambient glows, Poppins, and the accent of [spec] (Marigold, the
 * original look, by default). Follows the system unless [darkTheme] is forced; a forced mode also wins for code inside
 * that asks `isSystemInDarkTheme()`, because the configuration seen inside is switched to match.
 */
@Composable
fun GiuTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    spec: ThemeSpec = Themes.MARIGOLD,
    content: @Composable () -> Unit,
) {
    val marigold = spec === Themes.MARIGOLD
    val extended =
        remember(spec, darkTheme) {
            when {
                marigold && darkTheme -> MarigoldDarkExtended
                marigold -> MarigoldLightExtended
                else -> spec.palette(darkTheme).toExtendedColors()
            }
        }
    val scheme =
        remember(spec, darkTheme) {
            when {
                marigold && darkTheme -> MarigoldDarkScheme
                marigold -> MarigoldLightScheme
                else -> spec.palette(darkTheme).toColorScheme(darkTheme)
            }
        }
    val config = LocalConfiguration.current
    val themedConfig =
        remember(config, darkTheme) {
            Configuration(config).apply {
                val night = if (darkTheme) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
            }
        }
    CompositionLocalProvider(
        LocalConfiguration provides themedConfig,
        LocalExtended provides extended,
        LocalDark provides darkTheme,
        LocalThemeSpec provides spec,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = GiuTypography,
            shapes = GiuShapes,
            content = content,
        )
    }
}
