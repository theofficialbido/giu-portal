package app.giuportal.core.data.update

import app.giuportal.network.HostPolicy
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** A published release with an APK to install. Kept in the (encrypted) settings so a prompt survives a restart. */
@Serializable
data class ReleaseInfo(
    /** The version from the tag, without the leading `v` ("1.1.0"). */
    val version: String,
    val name: String,
    /** The release notes as written on GitHub (markdown), shown as plain text. */
    val notes: String,
    /** The release page, for "see on GitHub". */
    val pageUrl: String,
    val apkUrl: String,
    val apkSize: Long,
)

/** The release can't be used: no APK, a malformed answer, or a link outside the updater's allowlist. */
class ReleaseFormatException(
    message: String,
) : Exception(message)

/** Reads GitHub's `GET /repos/{owner}/{repo}/releases/latest` answer. Everything in it is treated as untrusted. */
object GitHubReleaseParser {
    /** Largest APK the updater accepts (the app is about a tenth of this). */
    const val MAX_APK_BYTES = 150L * 1024 * 1024
    private const val MAX_NOTES = 4_000
    private const val MAX_NAME = 120

    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = false
        }

    @Serializable
    private data class Release(
        @SerialName("tag_name") val tagName: String = "",
        val name: String? = null,
        val body: String? = null,
        @SerialName("html_url") val htmlUrl: String = "",
        val draft: Boolean = false,
        val prerelease: Boolean = false,
        val assets: List<Asset> = emptyList(),
    )

    @Serializable
    private data class Asset(
        val name: String = "",
        @SerialName("browser_download_url") val url: String = "",
        val size: Long = 0,
    )

    fun parse(text: String): ReleaseInfo {
        val release =
            decode(text) ?: throw ReleaseFormatException("GitHub's answer wasn't a release")
        if (release.draft || release.prerelease) throw ReleaseFormatException("The latest release is not final")
        val version =
            clean(
                release.tagName
                    .trim()
                    .removePrefix("v")
                    .removePrefix("V"),
                MAX_NAME,
            )
        if (!AppVersion.isValid(version)) throw ReleaseFormatException("The release tag has no version number")
        val asset =
            release.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
                ?: throw ReleaseFormatException("The latest release has no APK")
        val apkUrl = asset.url.toHttpUrlOrNull()
        if (apkUrl == null || !HostPolicy.GitHubReleases.isAllowed(apkUrl)) {
            throw ReleaseFormatException("The APK link doesn't point to GitHub")
        }
        if (asset.size <= 0 || asset.size > MAX_APK_BYTES) throw ReleaseFormatException("The APK size is implausible")
        val page = release.htmlUrl.toHttpUrlOrNull()?.takeIf { HostPolicy.GitHubReleases.isAllowed(it) }
        return ReleaseInfo(
            version = version,
            name = clean(release.name.orEmpty(), MAX_NAME).ifBlank { "Version $version" },
            notes = clean(release.body.orEmpty(), MAX_NOTES),
            pageUrl = page?.toString().orEmpty(),
            apkUrl = apkUrl.toString(),
            apkSize = asset.size,
        )
    }

    @Suppress("SwallowedException") // the caller reports "not a release"; the parser's detail adds nothing for the user
    private fun decode(text: String): Release? =
        try {
            json.decodeFromString(Release.serializer(), text)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

    /** Drops control and format characters (bidi overrides, zero-width) except line breaks and tabs, and caps it. */
    private fun clean(
        text: String,
        max: Int,
    ): String =
        text
            .replace("\r\n", "\n")
            .filter { c ->
                c == '\n' || c == '\t' ||
                    (
                        Character.getType(c) != Character.CONTROL.toInt() &&
                            Character.getType(c) != Character.FORMAT.toInt()
                    )
            }.trim()
            .take(max)
}
