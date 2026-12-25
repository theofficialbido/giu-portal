package app.giuportal.feature.portal

import app.giuportal.core.ui.Tone
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class WarningToneTest {
    @Test
    fun `each level the parser names has its own tone`() {
        assertThat(warningTone("First warning")).isEqualTo(Tone.Info)
        assertThat(warningTone("Second warning")).isEqualTo(Tone.Warning)
        assertThat(warningTone("Course drop (over 25% absence)")).isEqualTo(Tone.Danger)
    }

    @Test
    fun `no warning has no tone and unknown levels go by their digit`() {
        assertThat(warningTone("")).isNull()
        assertThat(warningTone("Level 4")).isEqualTo(Tone.Danger)
    }
}
