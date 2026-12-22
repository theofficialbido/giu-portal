package app.giuportal.parser

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class UntrustedTest {
    private val base = "https://cms.giu-uni.de/apps/student/CourseViewStn.aspx?id=1&sid=2"

    @Test
    fun `text strips controls, bidi and zero-width characters`() {
        assertThat(Untrusted.text("a\u0000b‮c​d⁦e﻿f")).isEqualTo("abcdef")
    }

    @Test
    fun `text collapses whitespace and caps length`() {
        assertThat(Untrusted.text("  a \t\n b  ")).isEqualTo("a b")
        assertThat(Untrusted.text("x".repeat(1000), max = 10)).hasLength(10)
    }

    @Test
    fun `text keeps non-Latin scripts and emoji`() {
        assertThat(Untrusted.text("مرحبا Grüße 😀")).isEqualTo("مرحبا Grüße 😀")
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "javascript:alert(1)", "JaVaScRiPt:alert(1)", "data:text/html,x", "file:///etc/passwd",
            "content://x/y", "intent://x#Intent;end", "http://evil.example.com/", "#top", "", "   ",
        ],
    )
    fun `dangerous or useless links are dropped`(raw: String) {
        assertThat(Untrusted.url(raw, base, Hosts.ALLOWED)).isNull()
    }

    @Test
    fun `relative links resolve against the page`() {
        assertThat(Untrusted.url("../x/y.pdf", base, Hosts.ALLOWED)).isEqualTo("https://cms.giu-uni.de/apps/x/y.pdf")
    }

    @Test
    fun `characters browsers accept in a file name are encoded, not refused`() {
        fun url(raw: String) = Untrusted.url(raw, base, Hosts.ALLOWED)
        assertThat(url("/U/Lec[1].pdf")).isEqualTo("https://cms.giu-uni.de/U/Lec%5B1%5D.pdf")
        assertThat(url("https://cms.giu-uni.de/U/a|{b}^.pdf")).isEqualTo("https://cms.giu-uni.de/U/a%7C%7Bb%7D%5E.pdf")
        assertThat(url("/U/50%.pdf")).isEqualTo("https://cms.giu-uni.de/U/50%25.pdf")
        assertThat(url("/U/a%20b.pdf")).isEqualTo("https://cms.giu-uni.de/U/a%20b.pdf")
        // Only the path and query: nothing odd in the host is let through.
        assertThat(url("https://cms.giu-uni.de\\@evil.example.com/x")).isNull()
        assertThat(url("https://[::1]/x")).isNull()
        assertThat(url("https://cms.giu-uni.de|x/y")).isNull()
        assertThat(url("//cms.giu-uni.de^x/y")).isNull()
    }

    @Test
    fun `fragment and user-info are removed`() {
        assertThat(Untrusted.url("https://a:b@cms.giu-uni.de/f.pdf#p=1", base, Hosts.ALLOWED))
            .isEqualTo("https://cms.giu-uni.de/f.pdf")
    }

    @Test
    fun `ids are allowlisted`() {
        assertThat(Untrusted.id(" 403 ")).isEqualTo("403")
        assertThat(Untrusted.id("1;drop")).isEmpty()
        assertThat(Untrusted.id("../")).isEmpty()
    }
}
