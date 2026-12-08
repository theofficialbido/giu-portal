package app.giuportal.core.data.update

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AppVersionTest {
    @Test
    fun `parts compare as numbers, not text`() {
        assertThat(AppVersion.compare("1.22", "1.23")).isLessThan(0)
        assertThat(AppVersion.compare("1.9", "1.10")).isLessThan(0)
        assertThat(AppVersion.compare("1.10", "1.9")).isGreaterThan(0)
        assertThat(AppVersion.compare("2.0", "1.99.99")).isGreaterThan(0)
    }

    @Test
    fun `missing parts count as zero`() {
        assertThat(AppVersion.compare("1.0.0", "1.0")).isEqualTo(0)
        assertThat(AppVersion.compare("1", "1.0.0")).isEqualTo(0)
        assertThat(AppVersion.compare("1.0.1", "1.0")).isGreaterThan(0)
    }

    @Test
    fun `a leading v and build suffixes are ignored`() {
        assertThat(AppVersion.compare("v1.1.0", "1.1.0")).isEqualTo(0)
        assertThat(AppVersion.compare("1.1.0-debug", "1.1.0")).isEqualTo(0)
        assertThat(AppVersion.compare("1.1.0+5", "1.1")).isEqualTo(0)
        assertThat(AppVersion.isNewer("v1.2", "1.1.0-debug")).isTrue()
    }

    @Test
    fun `only a strictly higher version is newer`() {
        assertThat(AppVersion.isNewer("1.1.0", "1.0.0")).isTrue()
        assertThat(AppVersion.isNewer("1.1.0", "1.1")).isFalse()
        assertThat(AppVersion.isNewer("1.0.9", "1.1.0")).isFalse()
    }

    @Test
    fun `junk never parses as a version`() {
        assertThat(AppVersion.isValid("latest")).isFalse()
        assertThat(AppVersion.isValid("")).isFalse()
        assertThat(AppVersion.isValid("1.0")).isTrue()
        assertThat(AppVersion.parts("2rc1.x.3")).containsExactly(2, 0, 3).inOrder()
    }
}
