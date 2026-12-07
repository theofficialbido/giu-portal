package app.giuportal.model.theme

import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Every colour one mode of the app draws with, as 0xAARRGGBB: the Material roles GIU sets, then the glass, glow,
 * status and session-kind tokens (`GiuExtendedColors` in :core:ui). Pure data, so it is tested on the JVM.
 */
data class Palette(
    // Material roles
    val primary: Int,
    val onPrimary: Int,
    val primaryContainer: Int,
    val onPrimaryContainer: Int,
    val secondary: Int,
    val onSecondary: Int,
    val secondaryContainer: Int,
    val onSecondaryContainer: Int,
    val tertiary: Int,
    val onTertiary: Int,
    val tertiaryContainer: Int,
    val onTertiaryContainer: Int,
    val background: Int,
    val onBackground: Int,
    val surface: Int,
    val onSurface: Int,
    val surfaceVariant: Int,
    val onSurfaceVariant: Int,
    val surfaceTint: Int,
    val surfaceBright: Int,
    val surfaceDim: Int,
    val surfaceContainerLowest: Int,
    val surfaceContainerLow: Int,
    val surfaceContainer: Int,
    val surfaceContainerHigh: Int,
    val surfaceContainerHighest: Int,
    val outline: Int,
    val outlineVariant: Int,
    val error: Int,
    val onError: Int,
    val errorContainer: Int,
    val onErrorContainer: Int,
    val scrim: Int,
    // GIU's own tokens
    val board: Int,
    val onBoard: Int,
    val onBoardMuted: Int,
    val boardAccent: Int,
    val signal: Int,
    val onSignal: Int,
    val signalText: Int,
    val danger: Int,
    val success: Int,
    val warning: Int,
    val info: Int,
    val inkMuted: Int,
    val inkFaint: Int,
    val brandOrange: Int,
    val brandRed: Int,
    val mailBlue: Int,
    val glassFill: Int,
    val glassChrome: Int,
    val glassChromeSolid: Int,
    val glassBorder: Int,
    val glassHighlight: Int,
    val glassShadow: Int,
    val glowWarm: Int,
    val glowCool: Int,
    val lecture: Int,
    val onLecture: Int,
    val tutorial: Int,
    val onTutorial: Int,
    val lab: Int,
    val onLab: Int,
    val quiz: Int,
    val onQuiz: Int,
    val other: Int,
    val onOther: Int,
)

/** A colour theme: its id and name, the accent shown on its preview card, and both modes. */
data class ThemeSpec(
    val id: String,
    val name: String,
    val accent: Int,
    val light: Palette,
    val dark: Palette,
) {
    fun palette(dark: Boolean): Palette = if (dark) this.dark else light
}

/**
 * GIU's colour themes and the colour maths behind them: WCAG contrast, HSL, tone (CIE L*), and deriving a whole
 * palette from one accent. [MARIGOLD] is the app's own look, value for value; the other presets keep its glass,
 * neutral base and every semantic colour (errors, success, warnings, session kinds), and change only what the accent
 * drives: buttons and pills, accent text, the board accent, the two ambient glows and a faint tint on dark glass.
 * Every text colour of a derived theme is pushed to at least 4.5:1 against the worst backdrop it can sit on: glass
 * over the brightest (dark) or darkest (light) glow centre.
 */
@Suppress("TooManyFunctions")
object Themes {
    const val DEFAULT = "marigold"
    const val CUSTOM = "custom"
    const val WALLPAPER = "wallpaper"
    const val DEFAULT_CUSTOM_ACCENT = 0xFF60A5FA.toInt()

    const val TEXT_CONTRAST = 4.5

    /** A custom accent is kept at least this far (degrees) from the danger and success hues. */
    const val MIN_STATUS_HUE_GAP = 20f

    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val BLACK = 0xFF000000.toInt()

    // ---- contrast and colour spaces ---------------------------------------------------------------------------

    private fun r(c: Int) = (c shr 16) and 0xFF

    private fun g(c: Int) = (c shr 8) and 0xFF

    private fun b(c: Int) = c and 0xFF

    /** The alpha of [c], 0 to 1. */
    fun alpha(c: Int): Float = ((c ushr 24) and 0xFF) / 255f

    fun rgb(
        r: Int,
        g: Int,
        b: Int,
    ): Int = (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    /** [c] with its alpha set to [a] (0–255). */
    fun withAlpha(
        c: Int,
        a: Int,
    ): Int = (a.coerceIn(0, 255) shl 24) or (c and 0xFFFFFF)

    private fun linear(v: Int): Double {
        val s = v / 255.0
        return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
    }

    /** WCAG relative luminance, 0 (black) to 1 (white). Alpha is ignored. */
    fun luminance(c: Int): Double = 0.2126 * linear(r(c)) + 0.7152 * linear(g(c)) + 0.0722 * linear(b(c))

    /** WCAG contrast ratio, 1 to 21. Alpha is ignored: composite first with [over]. */
    fun contrast(
        a: Int,
        b: Int,
    ): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    /** [fg] at [alpha] drawn over [bg]. */
    fun over(
        fg: Int,
        alpha: Float,
        bg: Int,
    ): Int =
        rgb(
            (r(fg) * alpha + r(bg) * (1 - alpha)).roundToInt(),
            (g(fg) * alpha + g(bg) * (1 - alpha)).roundToInt(),
            (b(fg) * alpha + b(bg) * (1 - alpha)).roundToInt(),
        )

    /** [fg] drawn over [bg] at its own alpha. */
    fun composite(
        fg: Int,
        bg: Int,
    ): Int = over(fg, alpha(fg), bg)

    /** Hue (0–360), saturation and lightness (0–1). */
    fun toHsl(c: Int): FloatArray {
        val rf = r(c) / 255f
        val gf = g(c) / 255f
        val bf = b(c) / 255f
        val mx = max(rf, max(gf, bf))
        val mn = min(rf, min(gf, bf))
        val l = (mx + mn) / 2
        if (mx == mn) return floatArrayOf(0f, 0f, l)
        val d = mx - mn
        val s = if (l > 0.5f) d / (2 - mx - mn) else d / (mx + mn)
        val h =
            when (mx) {
                rf -> ((gf - bf) / d + (if (gf < bf) 6 else 0))
                gf -> ((bf - rf) / d + 2)
                else -> ((rf - gf) / d + 4)
            } * 60f
        return floatArrayOf(h, s, l)
    }

    fun fromHsl(
        h: Float,
        s: Float,
        l: Float,
    ): Int {
        val hh = ((h % 360f) + 360f) % 360f / 360f
        val ss = s.coerceIn(0f, 1f)
        val ll = l.coerceIn(0f, 1f)
        if (ss == 0f) {
            val v = (ll * 255).roundToInt()
            return rgb(v, v, v)
        }
        val q = if (ll < 0.5f) ll * (1 + ss) else ll + ss - ll * ss
        val p = 2 * ll - q

        fun channel(t0: Float): Float {
            var t = t0
            if (t < 0) t += 1f
            if (t > 1) t -= 1f
            return when {
                t < 1f / 6 -> p + (q - p) * 6 * t
                t < 1f / 2 -> q
                t < 2f / 3 -> p + (q - p) * (2f / 3 - t) * 6
                else -> p
            }
        }
        return rgb(
            (channel(hh + 1f / 3) * 255).roundToInt(),
            (channel(hh) * 255).roundToInt(),
            (channel(hh - 1f / 3) * 255).roundToInt(),
        )
    }

    fun hue(c: Int): Float = toHsl(c)[0]

    private fun labF(t: Double) = if (t > 216.0 / 24389) cbrt(t) else (24389.0 / 27 * t + 16) / 116

    /** CIE L* (perceived lightness, 0–100): the "tone" of Material's tonal palettes. */
    fun tone(c: Int): Double = 116 * labF(luminance(c)) - 16

    /** CIE L*a*b*, for telling colours apart. */
    fun lab(c: Int): DoubleArray {
        val rl = linear(r(c))
        val gl = linear(g(c))
        val bl = linear(b(c))
        val x = (0.4124 * rl + 0.3576 * gl + 0.1805 * bl) / 0.95047
        val y = 0.2126 * rl + 0.7152 * gl + 0.0722 * bl
        val z = (0.0193 * rl + 0.1192 * gl + 0.9505 * bl) / 1.08883
        return doubleArrayOf(116 * labF(y) - 16, 500 * (labF(x) - labF(y)), 200 * (labF(y) - labF(z)))
    }

    /** How different two colours look (CIE76 ΔE): about 2 is just noticeable, above 20 clearly different colours. */
    fun deltaE(
        a: Int,
        b: Int,
    ): Double {
        val la = lab(a)
        val lb = lab(b)
        return sqrt((la[0] - lb[0]).pow(2) + (la[1] - lb[1]).pow(2) + (la[2] - lb[2]).pow(2))
    }

    /** The colour of hue [h] and saturation [s] whose tone (L*) is [t]. */
    fun toneOf(
        h: Float,
        s: Float,
        t: Double,
    ): Int {
        var lo = 0f
        var hi = 1f
        repeat(32) {
            val m = (lo + hi) / 2
            if (tone(fromHsl(h, s, m)) < t) lo = m else hi = m
        }
        return fromHsl(h, s, (lo + hi) / 2)
    }

    /**
     * [fg] made just dark enough (on light backgrounds) or light enough (on dark ones) to reach [min] contrast against
     * every colour in [bgs]; unchanged when it already does. Keeps the hue and saturation.
     */
    fun ensureContrast(
        fg: Int,
        bgs: List<Int>,
        min: Double,
    ): Int {
        if (bgs.all { contrast(fg, it) >= min }) return fg
        val hsl = toHsl(fg)
        val darken = bgs.map { luminance(it) }.average() > 0.18
        var lo = if (darken) 0f else hsl[2]
        var hi = if (darken) hsl[2] else 1f
        var best = if (darken) BLACK else WHITE
        repeat(32) {
            val m = (lo + hi) / 2
            val c = fromHsl(hsl[0], hsl[1], m)
            val ok = bgs.all { contrast(c, it) >= min }
            if (ok) {
                best = c
                if (darken) lo = m else hi = m
            } else {
                if (darken) hi = m else lo = m
            }
        }
        return best
    }

    fun ensureContrast(
        fg: Int,
        bg: Int,
        min: Double,
    ): Int = ensureContrast(fg, listOf(bg), min)

    private fun hueDistance(
        a: Float,
        b: Float,
    ): Float {
        val d = abs(a - b) % 360f
        return if (d > 180f) 360f - d else d
    }

    /**
     * Every opaque colour text can sit on in [p]: the base, the base under each glow's brightest centre, and each glass
     * tint (card, board, chrome with and without blur) over those three. The worst of these decides contrast.
     */
    fun backdrops(p: Palette): List<Int> {
        val grounds = listOf(p.background, composite(p.glowWarm, p.background), composite(p.glowCool, p.background))
        val glass = listOf(p.glassFill, p.board, p.glassChrome, p.glassChromeSolid)
        return grounds + grounds.flatMap { ground -> glass.map { composite(it, ground) } } + p.surface
    }

    // ---- GIU's own look ---------------------------------------------------------------------------------------

    private fun c(v: Long) = v.toInt()

    private val MARIGOLD_DARK = c(0xFFF6B520)
    private val MARIGOLD_LIGHT = c(0xFFEAB308)
    private val MARIGOLD_INK = c(0xFF8A5A00)

    /** The default look: a marigold accent on near-black or white. */
    val MARIGOLD =
        ThemeSpec(
            id = DEFAULT,
            name = "Marigold",
            accent = MARIGOLD_DARK,
            light =
                Palette(
                    primary = MARIGOLD_LIGHT,
                    onPrimary = BLACK,
                    primaryContainer = c(0xFFFFF3CD),
                    onPrimaryContainer = c(0xFF5C3D00),
                    secondary = c(0xFF6C757D),
                    onSecondary = WHITE,
                    secondaryContainer = c(0xFFE9ECEF),
                    onSecondaryContainer = c(0xFF212529),
                    tertiary = c(0xFF2F6FC0),
                    onTertiary = WHITE,
                    tertiaryContainer = c(0xFFDCE8F8),
                    onTertiaryContainer = c(0xFF0B2E5C),
                    background = WHITE,
                    onBackground = c(0xFF212529),
                    surface = WHITE,
                    onSurface = c(0xFF212529),
                    surfaceVariant = c(0xFFE9ECEF),
                    onSurfaceVariant = c(0xFF6C757D),
                    surfaceTint = WHITE,
                    surfaceBright = WHITE,
                    surfaceDim = c(0xFFE9ECEF),
                    surfaceContainerLowest = WHITE,
                    surfaceContainerLow = c(0xFFF8F9FA),
                    surfaceContainer = c(0xFFF8F9FA),
                    surfaceContainerHigh = c(0xFFE9ECEF),
                    surfaceContainerHighest = c(0xFFE9ECEF),
                    outline = c(0xFFADB5BD),
                    outlineVariant = c(0xFFDEE2E6),
                    error = c(0xFFDC3545),
                    onError = WHITE,
                    errorContainer = c(0xFFF8D7DA),
                    onErrorContainer = c(0xFF58151C),
                    scrim = c(0x4D000000),
                    board = c(0xB3FFFFFF),
                    onBoard = c(0xFF212529),
                    onBoardMuted = c(0xFF6C757D),
                    boardAccent = MARIGOLD_INK,
                    signal = MARIGOLD_LIGHT,
                    onSignal = BLACK,
                    signalText = MARIGOLD_INK,
                    danger = c(0xFFDC3545),
                    success = c(0xFF198754),
                    warning = c(0xFFC2570C),
                    info = c(0xFF0D6EFD),
                    inkMuted = c(0xFF6C757D),
                    inkFaint = c(0xFF8A9199),
                    brandOrange = MARIGOLD_LIGHT,
                    brandRed = c(0xFFDC2626),
                    mailBlue = c(0xFF2F6FC0),
                    glassFill = c(0xB3FFFFFF),
                    glassChrome = c(0x99FFFFFF),
                    glassChromeSolid = c(0xEBFFFFFF),
                    glassBorder = c(0xFFDEE2E6),
                    glassHighlight = c(0xCCFFFFFF),
                    glassShadow = c(0x24000000),
                    glowWarm = c(0x33F6B520),
                    glowCool = c(0x263B82F6),
                    lecture = MARIGOLD_INK,
                    onLecture = WHITE,
                    tutorial = c(0xFF0D6EFD),
                    onTutorial = WHITE,
                    lab = c(0xFF198754),
                    onLab = WHITE,
                    quiz = c(0xFF7C3AED),
                    onQuiz = WHITE,
                    other = c(0xFF6C757D),
                    onOther = WHITE,
                ),
            dark =
                Palette(
                    primary = MARIGOLD_DARK,
                    onPrimary = BLACK,
                    primaryContainer = c(0xFF3D2E0A),
                    onPrimaryContainer = c(0xFFFFE4A3),
                    secondary = c(0xFFA1A1AA),
                    onSecondary = BLACK,
                    secondaryContainer = c(0xFF27272A),
                    onSecondaryContainer = WHITE,
                    tertiary = c(0xFF3B82F6),
                    onTertiary = WHITE,
                    tertiaryContainer = c(0xFF1E3A66),
                    onTertiaryContainer = c(0xFFDCE8F8),
                    background = c(0xFF09090B),
                    onBackground = WHITE,
                    surface = c(0xFF09090B),
                    onSurface = WHITE,
                    surfaceVariant = c(0xFF18181B),
                    onSurfaceVariant = c(0xFFA1A1AA),
                    surfaceTint = c(0xFF09090B),
                    surfaceBright = c(0xFF27272A),
                    surfaceDim = c(0xFF09090B),
                    surfaceContainerLowest = c(0xFF09090B),
                    surfaceContainerLow = c(0xFF121212),
                    surfaceContainer = c(0xFF121212),
                    surfaceContainerHigh = c(0xFF18181B),
                    surfaceContainerHighest = c(0xFF27272A),
                    outline = c(0xFF52525B),
                    outlineVariant = c(0xFF27272A),
                    error = c(0xFFEF4444),
                    onError = WHITE,
                    errorContainer = c(0xFF4C1515),
                    onErrorContainer = c(0xFFFECACA),
                    scrim = c(0xB3000000),
                    board = c(0x99121212),
                    onBoard = WHITE,
                    onBoardMuted = c(0xFFA1A1AA),
                    boardAccent = MARIGOLD_DARK,
                    signal = MARIGOLD_DARK,
                    onSignal = BLACK,
                    signalText = MARIGOLD_DARK,
                    danger = c(0xFFEF4444),
                    success = c(0xFF10B981),
                    warning = c(0xFFF59E0B),
                    info = c(0xFF3B82F6),
                    inkMuted = c(0xFFA1A1AA),
                    inkFaint = c(0xFF71717A),
                    brandOrange = MARIGOLD_DARK,
                    brandRed = c(0xFFDC2626),
                    mailBlue = c(0xFF2F6FC0),
                    glassFill = c(0x99121212),
                    glassChrome = c(0xA618181B),
                    glassChromeSolid = c(0xEB18181B),
                    glassBorder = c(0x1AFFFFFF),
                    glassHighlight = c(0x24FFFFFF),
                    glassShadow = c(0x66000000),
                    glowWarm = c(0x2EF6B520),
                    glowCool = c(0x223B82F6),
                    lecture = MARIGOLD_DARK,
                    onLecture = BLACK,
                    tutorial = c(0xFF3B82F6),
                    onTutorial = WHITE,
                    lab = c(0xFF10B981),
                    onLab = BLACK,
                    quiz = c(0xFFA78BFA),
                    onQuiz = BLACK,
                    other = c(0xFFA1A1AA),
                    onOther = BLACK,
                ),
        )

    // ---- deriving a theme from one accent ---------------------------------------------------------------------

    /** Glow alphas as in Marigold: warm 20 % (light) / 18 % (dark), cool 15 % / 13 %. */
    private const val GLOW_WARM_LIGHT = 0x33
    private const val GLOW_COOL_LIGHT = 0x26
    private const val GLOW_WARM_DARK = 0x2E
    private const val GLOW_COOL_DARK = 0x22

    /**
     * The cool glow sits roughly opposite the accent on the colour wheel, as blue does to marigold. Where that lands on
     * a green (which reads as "success" and sits badly behind pink and purple) it becomes a cyan instead.
     */
    private const val GLOW_COOL_HUE_SHIFT = 175f
    private val GREEN_HUES = 75f..165f
    private const val GLOW_CYAN = 190f

    /** How much of the accent tints dark surfaces and glass, and the light glass border. */
    private const val DARK_TINT = 0.035f
    private const val BORDER_TINT = 0.12f

    /** Below this saturation an accent counts as grey: no tint, grey glows. */
    private const val GREY = 0.15f

    private fun coolGlow(
        h: Float,
        s: Float,
        tone: Double,
    ): Int {
        if (s < GREY) return toneOf(h, s, tone)
        val opposite = (h + GLOW_COOL_HUE_SHIFT) % 360f
        return toneOf(if (opposite in GREEN_HUES) GLOW_CYAN else opposite, max(s, 0.6f), tone)
    }

    /** The fill colour for buttons and pills, with black or white text on it (whichever reads better) at 4.5:1. */
    private fun fill(accent: Int): Pair<Int, Int> {
        val on = if (contrast(accent, BLACK) >= contrast(accent, WHITE)) BLACK else WHITE
        return ensureContrast(accent, on, TEXT_CONTRAST) to on
    }

    private fun deriveLight(accent: Int): Palette {
        val (h, s) = toHsl(accent).let { it[0] to it[1] }
        val m = MARIGOLD.light
        val glows =
            m.copy(
                glowWarm = withAlpha(accent, GLOW_WARM_LIGHT),
                glowCool = withAlpha(coolGlow(h, s, 55.0), GLOW_COOL_LIGHT),
                glassBorder = over(accent, if (s < GREY) 0f else BORDER_TINT, m.glassBorder),
            )
        val backs = backdrops(glows)
        val (primary, onPrimary) = fill(accent)
        val accentText = ensureContrast(primary, backs, TEXT_CONTRAST)
        val inkMuted = ensureContrast(m.inkMuted, backs, TEXT_CONTRAST)
        val container = toneOf(h, s * 0.8f, 94.0)
        return glows.copy(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = container,
            onPrimaryContainer = ensureContrast(toneOf(h, s, 25.0), container, TEXT_CONTRAST),
            onSurfaceVariant = inkMuted,
            secondary = inkMuted,
            inkMuted = inkMuted,
            onBoardMuted = inkMuted,
            signal = primary,
            onSignal = onPrimary,
            signalText = accentText,
            boardAccent = accentText,
            brandOrange = primary,
        )
    }

    private fun deriveDark(accent: Int): Palette {
        val (h, s) = toHsl(accent).let { it[0] to it[1] }
        val m = MARIGOLD.dark
        val tint = if (s < GREY) 0f else DARK_TINT

        fun tinted(c: Int) = withAlpha(over(accent, tint, c), (c ushr 24) and 0xFF)
        val base =
            m.copy(
                background = tinted(m.background),
                surface = tinted(m.surface),
                surfaceTint = tinted(m.surfaceTint),
                surfaceDim = tinted(m.surfaceDim),
                surfaceBright = tinted(m.surfaceBright),
                surfaceVariant = tinted(m.surfaceVariant),
                surfaceContainerLowest = tinted(m.surfaceContainerLowest),
                surfaceContainerLow = tinted(m.surfaceContainerLow),
                surfaceContainer = tinted(m.surfaceContainer),
                surfaceContainerHigh = tinted(m.surfaceContainerHigh),
                surfaceContainerHighest = tinted(m.surfaceContainerHighest),
                secondaryContainer = tinted(m.secondaryContainer),
                outlineVariant = tinted(m.outlineVariant),
                glassFill = tinted(m.glassFill),
                board = tinted(m.board),
                glassChrome = tinted(m.glassChrome),
                glassChromeSolid = tinted(m.glassChromeSolid),
                glowWarm = withAlpha(accent, GLOW_WARM_DARK),
                glowCool = withAlpha(coolGlow(h, s, 60.0), GLOW_COOL_DARK),
            )
        val backs = backdrops(base)
        // GIU's dark fills always carry black text; the accent is lightened until both that and the accent as text read.
        val primary = ensureContrast(ensureContrast(accent, BLACK, TEXT_CONTRAST), backs, TEXT_CONTRAST)
        val inkMuted = ensureContrast(m.inkMuted, backs, TEXT_CONTRAST)
        val container = toneOf(h, s * 0.6f, 20.0)
        return base.copy(
            primary = primary,
            onPrimary = BLACK,
            primaryContainer = container,
            onPrimaryContainer = ensureContrast(toneOf(h, s * 0.6f, 90.0), container, TEXT_CONTRAST),
            onSurfaceVariant = inkMuted,
            secondary = inkMuted,
            inkMuted = inkMuted,
            onBoardMuted = inkMuted,
            signal = primary,
            onSignal = BLACK,
            signalText = primary,
            boardAccent = primary,
            brandOrange = primary,
        )
    }

    /** A whole theme from one [accent]: GIU's glass, base and semantic colours, with the accent-driven roles derived. */
    fun derive(
        id: String,
        name: String,
        accent: Int,
    ): ThemeSpec {
        val a = accent or (0xFF shl 24)
        return ThemeSpec(id, name, a, deriveLight(a), deriveDark(a))
    }

    // ---- the presets ------------------------------------------------------------------------------------------

    /** Marigold first (the default), then seven more that keep GIU's glass and glow. */
    val PRESETS: List<ThemeSpec> =
        listOf(
            MARIGOLD,
            derive("ocean", "Ocean", c(0xFF4DA3FF)),
            derive("indigo", "Indigo", c(0xFF8B93FF)),
            derive("orchid", "Orchid", c(0xFFD77BFF)),
            derive("rose", "Rose", c(0xFFFF7EB6)),
            derive("lime", "Lime", c(0xFFA3E635)),
            derive("lagoon", "Lagoon", c(0xFF2DD4E0)),
            derive("graphite", "Graphite", c(0xFFB4B4BC)),
        )

    fun preset(id: String): ThemeSpec? = PRESETS.firstOrNull { it.id == id }

    /** Accents offered for Custom: bright enough for GIU's black-on-accent pills, none of them danger red or success green. */
    val SWATCHES: List<Int> =
        listOf(
            0xFFF6B520,
            0xFFFACC15,
            0xFFFDBA74,
            0xFFA3E635,
            0xFF2DD4BF,
            0xFF22D3EE,
            0xFF38BDF8,
            0xFF60A5FA,
            0xFF818CF8,
            0xFFA78BFA,
            0xFFC084FC,
            0xFFE879F9,
            0xFFF472B6,
            0xFFD6B98C,
            0xFF94A3B8,
            0xFFA1A1AA,
        ).map { it.toInt() }

    /** The bright accent of [hue] that the Custom hue slider gives. */
    fun accentForHue(hue: Float): Int = fromHsl(hue, 0.85f, 0.62f)

    /**
     * A custom accent moved off the danger red and success green hues (by at most [MIN_STATUS_HUE_GAP] degrees), so the
     * accent never reads as an error or a confirmation. Greys are left alone.
     */
    fun distinctFromStatus(accent: Int): Int {
        val hsl = toHsl(accent)
        if (hsl[1] < GREY) return accent
        var h = hsl[0]
        for (status in STATUS_HUES) {
            if (hueDistance(h, status) < MIN_STATUS_HUE_GAP) {
                val dir = if (((h - status + 540f) % 360f) - 180f >= 0) 1 else -1
                h = status + dir * MIN_STATUS_HUE_GAP
            }
        }
        return if (h == hsl[0]) accent else fromHsl(h, hsl[1], hsl[2])
    }

    /** The hues of danger (light) and success (light), which every theme keeps. */
    private val STATUS_HUES = listOf(hue(MARIGOLD.light.danger), hue(MARIGOLD.light.success))

    private const val MIN_LIGHTNESS = 0.2f
    private const val MAX_LIGHTNESS = 0.75f

    /** The Custom theme for [accent]: lightness kept to a usable range, moved off the status hues, then derived. */
    fun custom(
        accent: Int,
        id: String = CUSTOM,
        name: String = "Custom",
    ): ThemeSpec {
        val hsl = toHsl(accent or (0xFF shl 24))
        val usable = fromHsl(hsl[0], hsl[1], hsl[2].coerceIn(MIN_LIGHTNESS, MAX_LIGHTNESS))
        return derive(id, name, distinctFromStatus(usable))
    }

    /** The theme for the wallpaper's accent (Android 12 and later), derived like Custom. */
    fun wallpaper(seed: Int): ThemeSpec = custom(seed, WALLPAPER, "Wallpaper")

    /** The theme to draw for a saved [presetId] ([CUSTOM] uses [customAccent]); an unknown id falls back to Marigold. */
    fun resolve(
        presetId: String,
        customAccent: Int,
    ): ThemeSpec = if (presetId == CUSTOM) custom(customAccent) else preset(presetId) ?: MARIGOLD

    /** The board card of the home-screen widget is opaque dark grey in both launcher modes. */
    val WIDGET_BOARDS: List<Int> = listOf(c(0xFF18181B), c(0xFF121212))

    /** The accent text and numeral colour on the widget's dark card: the dark accent, at least 4.5:1 on it. */
    fun widgetAccent(spec: ThemeSpec): Int = ensureContrast(spec.dark.signalText, WIDGET_BOARDS, TEXT_CONTRAST)

    /** "#F6B520". */
    fun hex(c: Int): String = "#%06X".format(c and 0xFFFFFF)
}
