package app.giuportal.network

import okhttp3.HttpUrl
import java.io.IOException

object GiuHosts {
    const val PORTAL = "portal.giu-uni.de"
    const val CMS = "cms.giu-uni.de"
}

data class AllowedHost(
    val host: String,
    val port: Int = 443,
)

/**
 * The only places this app may talk to. Everything else is refused before a socket is opened, and credentials are only
 * ever offered to these hosts over HTTPS.
 */
class HostPolicy(
    private val allowed: Set<AllowedHost>,
) {
    fun isAllowed(url: HttpUrl): Boolean =
        url.isHttps &&
            url.username.isEmpty() &&
            url.password.isEmpty() &&
            AllowedHost(url.host, url.port) in allowed

    fun requireAllowed(url: HttpUrl) {
        if (!isAllowed(url)) throw BlockedRequestException("Blocked request to ${url.scheme}://${url.host}:${url.port}")
    }

    companion object {
        val Giu = HostPolicy(setOf(AllowedHost(GiuHosts.PORTAL), AllowedHost(GiuHosts.CMS)))
    }
}

/** A request (or redirect) to a host outside the allowlist, over plain HTTP, or with user-info in the URL. */
class BlockedRequestException(
    message: String,
) : IOException(message)
