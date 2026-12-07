package app.giuportal.model.theme

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

class ThemesTest {
    private fun hex(c: Int) = Themes.hex(c)

    private fun assertContrast(
        what: String,
        fg: Int,
        bg: Int,
        min: Double,
    ) {
        val r = Themes.contrast(fg, bg)
        assertWithMessage("$what: ${hex(fg)} on ${hex(bg)} is ${"%.2f".format(r)}:1, needs $min")
            .that(r)
            .isAtLeast(min - 1e-9)
    }

    @Test
    fun `marigold is exactly GIU's existing look`() {
        val m = Themes.MARIGOLD
        assertThat(Themes.PRESETS.first()).isSameInstanceAs(m)
        assertThat(Themes.DEFAULT).isEqualTo(m.id)
        assertThat(hex(m.dark.primary)).isEqualTo("#F6B520")
        assertThat(hex(m.light.primary)).isEqualTo("#EAB308")
        assertThat(hex(m.light.signalText)).isEqualTo("#8A5A00")
        assertThat(hex(m.dark.background)).isEqualTo("#09090B")
        assertThat(hex(m.light.background)).isEqualTo("#FFFFFF")
        assertThat(m.dark.glassFill).isEqualTo(0x99121212.toInt())
        assertThat(m.light.glassFill).isEqualTo(0xB3FFFFFF.toInt())
        assertThat(m.light.glowWarm).isEqualTo(0x33F6B520)
        assertThat(m.dark.glowCool).isEqualTo(0x223B82F6)
        // An unknown or missing id falls back to Marigold.
        assertThat(Themes.resolve("marigold", 0)).isSameInstanceAs(m)
        assertThat(Themes.resolve("gone", 0)).isSameInstanceAs(m)
    }

    @Test
    fun `marigold meets the contrast documented in design md`() {
        // Marigold is kept as it was, gaps included (docs/design.md, Known gaps): light inkMuted is 4.37 at worst on
        // glass (chrome over the cool glow), and 4.15 / 3.94 straight on the background under the warm / cool glow
        // centre. Derived themes have no such gaps (see below). Everything else in Marigold reaches 4.5:1.
        val m = Themes.MARIGOLD
        val lightBacks = Themes.backdrops(m.light)
        lightBacks.forEach { bg ->
            assertContrast("light ink", m.light.onBackground, bg, 4.5)
            assertContrast("light signalText", m.light.signalText, bg, 4.5)
            assertContrast("light inkMuted", m.light.inkMuted, bg, 3.9)
        }
        // the glass rows of the design.md table
        lightBacks.drop(3).forEach { bg -> assertContrast("light inkMuted on glass", m.light.inkMuted, bg, 4.35) }
        Themes.backdrops(m.dark).forEach { bg ->
            assertContrast("dark ink", m.dark.onBackground, bg, 4.5)
            assertContrast("dark signalText", m.dark.signalText, bg, 4.5)
            assertContrast("dark inkMuted", m.dark.inkMuted, bg, 4.5)
        }
    }

    @Test
    fun `every derived preset is readable in light and dark`() {
        assertThat(Themes.PRESETS.size).isEqualTo(8)
        assertThat(Themes.PRESETS.map { it.id }.toSet()).hasSize(Themes.PRESETS.size)
        Themes.PRESETS.drop(1).forEach { t ->
            checkLight("${t.id} light", t.light)
            checkDark("${t.id} dark", t.dark)
        }
    }

    private fun checkLight(
        name: String,
        p: Palette,
    ) = checkPaletteWith(name, p, Themes.MARIGOLD.light)

    private fun checkDark(
        name: String,
        p: Palette,
    ) = checkPaletteWith(name, p, Themes.MARIGOLD.dark)

    private fun checkPaletteWith(
        name: String,
        p: Palette,
        reference: Palette,
    ) {
        val backs = Themes.backdrops(p)
        backs.forEach { bg ->
            assertContrast("$name onBackground", p.onBackground, bg, 4.5)
            assertContrast("$name inkMuted", p.inkMuted, bg, 4.5)
            assertContrast("$name onSurfaceVariant", p.onSurfaceVariant, bg, 4.5)
            assertContrast("$name signalText", p.signalText, bg, 4.5)
            assertContrast("$name boardAccent", p.boardAccent, bg, 4.5)
            assertContrast("$name onBoard", p.onBoard, bg, 4.5)
            assertContrast("$name onBoardMuted", p.onBoardMuted, bg, 4.5)
        }
        listOf(p.danger, p.success, p.info, p.warning).forEach {
            assertContrast("$name status colour on surface", it, p.surface, 4.5)
        }
        assertContrast("$name onPrimary", p.onPrimary, p.primary, 4.5)
        assertContrast("$name onSignal", p.onSignal, p.signal, 4.5)
        assertContrast("$name onPrimaryContainer", p.onPrimaryContainer, p.primaryContainer, 4.5)
        // Semantic colours mean the same in every theme.
        assertThat(semantic(p)).isEqualTo(semantic(reference))
    }

    private fun semantic(p: Palette) =
        listOf(
            p.danger,
            p.success,
            p.warning,
            p.info,
            p.brandRed,
            p.mailBlue,
            p.error,
            p.lecture,
            p.onLecture,
            p.tutorial,
            p.onTutorial,
            p.lab,
            p.onLab,
            p.quiz,
            p.onQuiz,
            p.other,
            p.onOther,
        )

    @Test
    fun `glass tints and glows follow the accent`() {
        Themes.PRESETS.drop(1).forEach { t ->
            assertThat(t.dark.glowWarm and 0xFFFFFF).isEqualTo(t.accent and 0xFFFFFF)
            assertThat(t.light.glowWarm and 0xFFFFFF).isEqualTo(t.accent and 0xFFFFFF)
            // the glass stays translucent, as in Marigold
            assertThat(Themes.alpha(t.dark.glassFill)).isWithin(0.01f).of(Themes.alpha(Themes.MARIGOLD.dark.glassFill))
            assertThat(Themes.alpha(t.light.glassChrome))
                .isWithin(0.01f)
                .of(Themes.alpha(Themes.MARIGOLD.light.glassChrome))
        }
    }

    @Test
    fun `accents stay distinguishable from danger and success`() {
        Themes.PRESETS.forEach { t ->
            for ((p, mode) in listOf(t.light to "light", t.dark to "dark")) {
                for ((status, name) in listOf(p.danger to "danger", p.success to "success")) {
                    val d = Themes.deltaE(p.primary, status)
                    assertWithMessage("${t.id} $mode primary vs $name ΔE $d").that(d).isAtLeast(12.0)
                }
            }
        }
    }

    @Test
    fun `custom themes are readable for every swatch and hue`() {
        assertThat(Themes.SWATCHES).hasSize(16)
        val accents =
            Themes.SWATCHES +
                (0 until 360 step 15).flatMap { h ->
                    listOf(
                        Themes.accentForHue(h.toFloat()),
                        Themes.fromHsl(h.toFloat(), 0.7f, 0.45f),
                        Themes.fromHsl(h.toFloat(), 1f, 0.85f),
                        Themes.fromHsl(h.toFloat(), 0.9f, 0.15f),
                    )
                } + listOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFF808080.toInt())
        accents.forEach { a ->
            val t = Themes.custom(a)
            checkLight("custom ${hex(a)} light", t.light)
            checkDark("custom ${hex(a)} dark", t.dark)
        }
        val wallpaper = Themes.wallpaper(0xFF2E7D32.toInt())
        assertThat(wallpaper.id).isEqualTo(Themes.WALLPAPER)
        checkDark("wallpaper dark", wallpaper.dark)
    }

    @Test
    fun `custom accent is moved off the danger and success hues`() {
        val successHue = Themes.hue(Themes.MARIGOLD.light.success)
        val green = Themes.fromHsl(successHue, 0.6f, 0.5f)
        val moved = Themes.distinctFromStatus(green)
        val gap = kotlin.math.abs(Themes.hue(moved) - successHue)
        assertThat(gap).isAtLeast(Themes.MIN_STATUS_HUE_GAP - 1)
        val blue = 0xFF60A5FA.toInt()
        assertThat(Themes.distinctFromStatus(blue)).isEqualTo(blue)
        val grey = 0xFF808080.toInt()
        assertThat(Themes.distinctFromStatus(grey)).isEqualTo(grey)
        assertThat(Themes.resolve(Themes.CUSTOM, blue).light.glowWarm and 0xFFFFFF).isEqualTo(blue and 0xFFFFFF)
    }

    @Test
    fun `widget accent reads on the widget card and is marigold by default`() {
        assertThat(Themes.widgetAccent(Themes.MARIGOLD)).isEqualTo(0xFFF6B520.toInt())
        (Themes.PRESETS + Themes.SWATCHES.map { Themes.custom(it) }).forEach { t ->
            Themes.WIDGET_BOARDS.forEach { assertContrast("${t.id} widget", Themes.widgetAccent(t), it, 4.5) }
        }
    }

    @Test
    fun `contrast matches WCAG reference values`() {
        assertThat(Themes.contrast(0xFF000000.toInt(), 0xFFFFFFFF.toInt())).isWithin(0.01).of(21.0)
        assertThat(Themes.contrast(0xFF777777.toInt(), 0xFF777777.toInt())).isWithin(0.0001).of(1.0)
        // design.md: ink on light background 15.43, dark 19.90
        assertThat(Themes.contrast(0xFF212529.toInt(), 0xFFFFFFFF.toInt())).isWithin(0.01).of(15.43)
        assertThat(Themes.contrast(0xFFFFFFFF.toInt(), 0xFF09090B.toInt())).isWithin(0.01).of(19.90)
    }

    @Test
    fun `hsl round trips`() {
        listOf(0xFFF6B520, 0xFF4DA3FF, 0xFF808080, 0xFF000000, 0xFFFFFFFF).map { it.toInt() }.forEach { c ->
            val hsl = Themes.toHsl(c)
            val back = Themes.fromHsl(hsl[0], hsl[1], hsl[2])
            assertThat(Themes.deltaE(c, back)).isLessThan(1.0)
        }
    }
}
