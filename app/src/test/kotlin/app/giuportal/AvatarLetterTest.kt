package app.giuportal

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AvatarLetterTest {
    @Test
    fun `the avatar shows a whole first character`() {
        assertThat(avatarLetter("sara")).isEqualTo("S")
        assertThat(avatarLetter("\uD83D\uDE80 Omar")).isEqualTo("\uD83D\uDE80")
        assertThat(avatarLetter("  ")).isEqualTo("G")
    }
}
