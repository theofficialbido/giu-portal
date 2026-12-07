package app.giuportal.core.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HostOfTest {
    @Test
    fun `a normal link gives its host`() {
        assertThat(hostOf("https://cms.giu-uni.de/a?b=c")).isEqualTo("cms.giu-uni.de")
    }

    @Test
    fun `a host with an underscore is not shown as blank`() {
        assertThat(hostOf("https://my_host.example.com/x")).isEqualTo("my_host.example.com")
    }

    @Test
    fun `user info is never taken for the host`() {
        assertThat(hostOf("https://portal.giu-uni.de@evil.com/x")).isEqualTo("evil.com")
    }
}
