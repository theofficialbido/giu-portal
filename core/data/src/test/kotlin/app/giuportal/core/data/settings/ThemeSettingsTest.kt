package app.giuportal.core.data.settings

import app.giuportal.model.theme.Themes
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class ThemeSettingsTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    @Test
    fun `settings saved before colour themes read as Marigold, the original look`() {
        val old = json.decodeFromString(AppSettings.serializer(), """{"appLock":true,"themeMode":"DARK"}""")
        assertThat(old.themePreset).isEqualTo(Themes.DEFAULT)
        assertThat(old.wallpaperColors).isFalse()
        assertThat(old.themeMode).isEqualTo(ThemeMode.DARK)
        assertThat(Themes.resolve(old.themePreset, old.themeAccent)).isSameInstanceAs(Themes.MARIGOLD)
    }

    @Test
    fun `theme choice round-trips`() {
        val s = AppSettings(themePreset = Themes.CUSTOM, themeAccent = 0xFF818CF8.toInt(), wallpaperColors = true)
        val back = json.decodeFromString(AppSettings.serializer(), json.encodeToString(AppSettings.serializer(), s))
        assertThat(back).isEqualTo(s)
    }
}
