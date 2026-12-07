package app.giuportal.core.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import app.giuportal.model.theme.Themes
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The default theme must draw exactly what GIU Portal drew before themes existed. The values below are a frozen copy
 * of Theme.kt as it was (before colour themes), compared role by role with what the Marigold preset now produces.
 */
class MarigoldUnchangedTest {
    @Test
    fun `marigold light scheme is unchanged`() {
        assertSameScheme(Themes.MARIGOLD.light.toColorScheme(dark = false), LightScheme)
    }

    @Test
    fun `marigold dark scheme is unchanged`() {
        assertSameScheme(Themes.MARIGOLD.dark.toColorScheme(dark = true), DarkScheme)
    }

    @Test
    fun `marigold extended colours are unchanged`() {
        assertThat(Themes.MARIGOLD.light.toExtendedColors()).isEqualTo(LightExtended)
        assertThat(Themes.MARIGOLD.dark.toExtendedColors()).isEqualTo(DarkExtended)
    }

    private fun assertSameScheme(
        actual: ColorScheme,
        expected: ColorScheme,
    ) {
        assertThat(roles(expected).size).isAtLeast(30)
        assertThat(roles(actual)).isEqualTo(roles(expected))
    }

    /** Every colour role of the scheme, by name. */
    private fun roles(s: ColorScheme): Map<String, Long> =
        ColorScheme::class.java.methods
            .filter { it.name.startsWith("get") && it.parameterCount == 0 }
            .filter { it.returnType == Long::class.javaPrimitiveType }
            .associate { it.name to it.invoke(s) as Long }
}

private val Marigold = Color(0xFFF6B520)
private val MarigoldLight = Color(0xFFEAB308)
private val MarigoldInk = Color(0xFF8A5A00)

private val LightExtended =
    GiuExtendedColors(
        board = Color(0xB3FFFFFF),
        onBoard = Color(0xFF212529),
        onBoardMuted = Color(0xFF6C757D),
        boardAccent = MarigoldInk,
        signal = MarigoldLight,
        onSignal = Color(0xFF000000),
        signalText = MarigoldInk,
        danger = Color(0xFFDC3545),
        success = Color(0xFF198754),
        warning = Color(0xFFC2570C),
        info = Color(0xFF0D6EFD),
        inkMuted = Color(0xFF6C757D),
        inkFaint = Color(0xFF8A9199),
        brandOrange = MarigoldLight,
        brandRed = Color(0xFFDC2626),
        mailBlue = Color(0xFF2F6FC0),
        glassFill = Color(0xB3FFFFFF),
        glassChrome = Color(0x99FFFFFF),
        glassChromeSolid = Color(0xEBFFFFFF),
        glassBorder = Color(0xFFDEE2E6),
        glassHighlight = Color(0xCCFFFFFF),
        glassShadow = Color(0x24000000),
        glowWarm = Color(0x33F6B520),
        glowCool = Color(0x263B82F6),
        lecture = MarigoldInk,
        onLecture = Color(0xFFFFFFFF),
        tutorial = Color(0xFF0D6EFD),
        onTutorial = Color(0xFFFFFFFF),
        lab = Color(0xFF198754),
        onLab = Color(0xFFFFFFFF),
        quiz = Color(0xFF7C3AED),
        onQuiz = Color(0xFFFFFFFF),
        other = Color(0xFF6C757D),
        onOther = Color(0xFFFFFFFF),
    )

private val DarkExtended =
    GiuExtendedColors(
        board = Color(0x99121212),
        onBoard = Color(0xFFFFFFFF),
        onBoardMuted = Color(0xFFA1A1AA),
        boardAccent = Marigold,
        signal = Marigold,
        onSignal = Color(0xFF000000),
        signalText = Marigold,
        danger = Color(0xFFEF4444),
        success = Color(0xFF10B981),
        warning = Color(0xFFF59E0B),
        info = Color(0xFF3B82F6),
        inkMuted = Color(0xFFA1A1AA),
        inkFaint = Color(0xFF71717A),
        brandOrange = Marigold,
        brandRed = Color(0xFFDC2626),
        mailBlue = Color(0xFF2F6FC0),
        glassFill = Color(0x99121212),
        glassChrome = Color(0xA618181B),
        glassChromeSolid = Color(0xEB18181B),
        glassBorder = Color(0x1AFFFFFF),
        glassHighlight = Color(0x24FFFFFF),
        glassShadow = Color(0x66000000),
        glowWarm = Color(0x2EF6B520),
        glowCool = Color(0x223B82F6),
        lecture = Marigold,
        onLecture = Color(0xFF000000),
        tutorial = Color(0xFF3B82F6),
        onTutorial = Color(0xFFFFFFFF),
        lab = Color(0xFF10B981),
        onLab = Color(0xFF000000),
        quiz = Color(0xFFA78BFA),
        onQuiz = Color(0xFF000000),
        other = Color(0xFFA1A1AA),
        onOther = Color(0xFF000000),
    )

private val LightScheme: ColorScheme =
    lightColorScheme(
        primary = MarigoldLight,
        onPrimary = Color.Black,
        primaryContainer = Color(0xFFFFF3CD),
        onPrimaryContainer = Color(0xFF5C3D00),
        secondary = Color(0xFF6C757D),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFE9ECEF),
        onSecondaryContainer = Color(0xFF212529),
        tertiary = Color(0xFF2F6FC0),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFDCE8F8),
        onTertiaryContainer = Color(0xFF0B2E5C),
        background = Color(0xFFFFFFFF),
        onBackground = Color(0xFF212529),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF212529),
        surfaceVariant = Color(0xFFE9ECEF),
        onSurfaceVariant = Color(0xFF6C757D),
        surfaceTint = Color(0xFFFFFFFF),
        surfaceBright = Color(0xFFFFFFFF),
        surfaceDim = Color(0xFFE9ECEF),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF8F9FA),
        surfaceContainer = Color(0xFFF8F9FA),
        surfaceContainerHigh = Color(0xFFE9ECEF),
        surfaceContainerHighest = Color(0xFFE9ECEF),
        outline = Color(0xFFADB5BD),
        outlineVariant = Color(0xFFDEE2E6),
        error = Color(0xFFDC3545),
        onError = Color.White,
        errorContainer = Color(0xFFF8D7DA),
        onErrorContainer = Color(0xFF58151C),
        scrim = Color(0x4D000000),
    )

private val DarkScheme: ColorScheme =
    darkColorScheme(
        primary = Marigold,
        onPrimary = Color.Black,
        primaryContainer = Color(0xFF3D2E0A),
        onPrimaryContainer = Color(0xFFFFE4A3),
        secondary = Color(0xFFA1A1AA),
        onSecondary = Color.Black,
        secondaryContainer = Color(0xFF27272A),
        onSecondaryContainer = Color(0xFFFFFFFF),
        tertiary = Color(0xFF3B82F6),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFF1E3A66),
        onTertiaryContainer = Color(0xFFDCE8F8),
        background = Color(0xFF09090B),
        onBackground = Color(0xFFFFFFFF),
        surface = Color(0xFF09090B),
        onSurface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFF18181B),
        onSurfaceVariant = Color(0xFFA1A1AA),
        surfaceTint = Color(0xFF09090B),
        surfaceBright = Color(0xFF27272A),
        surfaceDim = Color(0xFF09090B),
        surfaceContainerLowest = Color(0xFF09090B),
        surfaceContainerLow = Color(0xFF121212),
        surfaceContainer = Color(0xFF121212),
        surfaceContainerHigh = Color(0xFF18181B),
        surfaceContainerHighest = Color(0xFF27272A),
        outline = Color(0xFF52525B),
        outlineVariant = Color(0xFF27272A),
        error = Color(0xFFEF4444),
        onError = Color.White,
        errorContainer = Color(0xFF4C1515),
        onErrorContainer = Color(0xFFFECACA),
        scrim = Color(0xB3000000),
    )
