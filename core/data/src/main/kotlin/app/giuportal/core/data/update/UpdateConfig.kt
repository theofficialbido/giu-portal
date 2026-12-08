package app.giuportal.core.data.update

import app.giuportal.network.GitHubHosts
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import javax.inject.Qualifier

/**
 * Where updates come from and what this build is. Provided by :app from BuildConfig (`updateRepo` Gradle property,
 * so a fork can point it at its own releases).
 */
class UpdateConfig(
    /** `owner/repo` on GitHub. */
    val repo: String,
    /** BuildConfig.VERSION_NAME; a suffix such as `-debug` is ignored when comparing. */
    val versionName: String,
    val appName: String,
) {
    init {
        require(REPO.matches(repo)) { "updateRepo must look like owner/repo, was \"$repo\"" }
    }

    val latestReleaseUrl: HttpUrl
        get() = "https://${GitHubHosts.API}/repos/$repo/releases/latest".toHttpUrl()

    val userAgent: String get() = "$appName/$versionName (updater)"

    private companion object {
        val REPO = Regex("""[A-Za-z0-9-]{1,39}/[A-Za-z0-9._-]{1,100}""")
    }
}

/** Posts the "new version" notification. Implemented in :app (channels, PendingIntents). */
fun interface UpdateNotifier {
    fun updateAvailable(release: ReleaseInfo)
}

/** The updater's own OkHttp client ([app.giuportal.network.UpdateHttpClient]), never the portal's. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class UpdateClient
