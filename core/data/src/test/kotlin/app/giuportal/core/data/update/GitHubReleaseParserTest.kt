package app.giuportal.core.data.update

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

class GitHubReleaseParserTest {
    private fun release(
        tag: String = "v1.1.0",
        assets: String = apk(),
        extra: String = "",
    ) = """
        {
          "url": "https://api.github.com/repos/owner/repo/releases/1",
          "html_url": "https://github.com/owner/repo/releases/tag/$tag",
          "tag_name": "$tag",
          "name": "GIU Portal 1.1.0",
          "draft": false,
          "prerelease": false,
          "body": "## What's new\r\n- Automatic updates‮\r\n- A demo account",
          "author": { "login": "someone", "id": 1 },
          "assets": [$assets]
          $extra
        }
        """.trimIndent()

    private fun apk(
        name: String = "giu-portal-1.1.0.apk",
        url: String = "https://github.com/owner/repo/releases/download/v1.1.0/giu-portal-1.1.0.apk",
        size: Long = 12_345_678,
    ) =
        """{ "name": "$name", "browser_download_url": "$url", "size": $size, "content_type": "application/vnd.android.package-archive" }"""

    @Test
    fun `reads version, notes, page and the APK asset`() {
        val r = GitHubReleaseParser.parse(release())
        assertThat(r.version).isEqualTo("1.1.0")
        assertThat(r.name).isEqualTo("GIU Portal 1.1.0")
        assertThat(r.pageUrl).isEqualTo("https://github.com/owner/repo/releases/tag/v1.1.0")
        assertThat(r.apkUrl).isEqualTo("https://github.com/owner/repo/releases/download/v1.1.0/giu-portal-1.1.0.apk")
        assertThat(r.apkSize).isEqualTo(12_345_678)
        // Line breaks kept, CRs and bidi overrides dropped.
        assertThat(r.notes).isEqualTo("## What's new\n- Automatic updates\n- A demo account")
    }

    @Test
    fun `the first asset ending in apk is used`() {
        val assets =
            apk(name = "checksums.txt", url = "https://github.com/o/r/releases/download/v1/checksums.txt") + "," +
                apk(name = "app.APK", url = "https://github.com/o/r/releases/download/v1/app.APK", size = 10) + "," +
                apk(name = "other.apk", url = "https://github.com/o/r/releases/download/v1/other.apk", size = 20)
        val r = GitHubReleaseParser.parse(release(assets = assets))
        assertThat(r.apkUrl).endsWith("/app.APK")
        assertThat(r.apkSize).isEqualTo(10)
    }

    @Test
    fun `a release without an APK is refused`() {
        val assets = apk(name = "BaseCamp-windows-x64.zip", url = "https://github.com/o/r/releases/download/v1/b.zip")
        assertThrows(ReleaseFormatException::class.java) { GitHubReleaseParser.parse(release(assets = assets)) }
        assertThrows(ReleaseFormatException::class.java) { GitHubReleaseParser.parse(release(assets = "")) }
    }

    @Test
    fun `an APK link outside GitHub, or over HTTP, is refused`() {
        listOf(
            "https://evil.example/app.apk",
            "http://github.com/o/r/releases/download/v1/app.apk",
            "https://user:pass@github.com/o/r/app.apk",
        ).forEach { url ->
            assertThrows(ReleaseFormatException::class.java) {
                GitHubReleaseParser.parse(release(assets = apk(url = url)))
            }
        }
    }

    @Test
    fun `implausible sizes, tags without a number, drafts and junk are refused`() {
        assertThrows(ReleaseFormatException::class.java) { GitHubReleaseParser.parse(release(assets = apk(size = 0))) }
        assertThrows(ReleaseFormatException::class.java) {
            GitHubReleaseParser.parse(release(assets = apk(size = GitHubReleaseParser.MAX_APK_BYTES + 1)))
        }
        assertThrows(ReleaseFormatException::class.java) { GitHubReleaseParser.parse(release(tag = "latest")) }
        assertThrows(ReleaseFormatException::class.java) {
            GitHubReleaseParser.parse(release().replace("\"draft\": false", "\"draft\": true"))
        }
        assertThrows(ReleaseFormatException::class.java) { GitHubReleaseParser.parse("<html>rate limited</html>") }
        assertThrows(ReleaseFormatException::class.java) { GitHubReleaseParser.parse("""{"message":"Not Found"}""") }
    }

    @Test
    fun `a missing name falls back to the version`() {
        val r = GitHubReleaseParser.parse(release().replace("\"name\": \"GIU Portal 1.1.0\",", "\"name\": null,"))
        assertThat(r.name).isEqualTo("Version 1.1.0")
    }
}
