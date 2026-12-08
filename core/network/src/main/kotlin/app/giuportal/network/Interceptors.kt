package app.giuportal.network

import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.io.IOException

/**
 * Refuses any request outside [HostPolicy]. Installed both as an application interceptor (before anything happens) and
 * as a network interceptor (so even a follow-up OkHttp builds internally is checked before it hits the wire).
 */
class HostAllowlistInterceptor(
    private val policy: HostPolicy,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        policy.requireAllowed(chain.request().url)
        return chain.proceed(chain.request())
    }
}

/** Refuses every request while [offline] says so (the demo account), before anything reaches the network. */
class OfflineInterceptor(
    private val offline: () -> Boolean,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        if (offline()) throw BlockedRequestException("Offline: the demo account never contacts GIU")
        return chain.proceed(chain.request())
    }
}

/**
 * OkHttp's own redirect following is off. This follows same-policy redirects only: a redirect to another host, to
 * plain HTTP, or to a URL with embedded credentials fails with [BlockedRequestException] and is never requested. The
 * `Authorization` header is always dropped on a hop; the NTLM authenticator re-adds it only if the new URL challenges.
 */
class SafeRedirectInterceptor(
    private val policy: HostPolicy,
    private val maxRedirects: Int = 5,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        var request = chain.request()
        var response = chain.proceed(request)
        var hops = 0
        while (response.isRedirect) {
            val location = response.header("Location") ?: return response
            val target = request.url.resolve(location)
            response.close()
            if (target == null || !policy.isAllowed(target)) {
                throw BlockedRequestException("Refused redirect to ${target?.scheme}://${target?.host}")
            }
            if (++hops > maxRedirects) throw IOException("Too many redirects")
            request = followUp(request, response.code, target)
            response = chain.proceed(request)
        }
        return response
    }

    private fun followUp(
        request: Request,
        code: Int,
        target: okhttp3.HttpUrl,
    ): Request {
        val builder = request.newBuilder().url(target).removeHeader("Authorization")
        // 307/308 keep the method and body; 301/302/303 turn a POST into a GET, as browsers do.
        return if (code == HTTP_TEMPORARY_REDIRECT || code == HTTP_PERMANENT_REDIRECT) {
            builder.build()
        } else {
            builder
                .get()
                .removeHeader("Content-Type")
                .removeHeader("Content-Length")
                .build()
        }
    }
}

/**
 * A global minimum spacing between requests, so neither sync nor a burst of taps hammers the university's servers.
 * Blocking on purpose: it runs on the calling thread (Dispatchers.IO, see [PageFetcher]). The default clock is monotonic: with the wall clock, a
 * clock set back by an hour would make every request sleep for that hour.
 */
class RateLimitInterceptor(
    private val minIntervalMillis: Long = 750,
    private val clock: () -> Long = { System.nanoTime() / NANOS_PER_MILLI },
    private val sleep: (Long) -> Unit = Thread::sleep,
) : Interceptor {
    private val lock = Any()

    // A monotonic clock may start anywhere, even below zero.
    private var nextSlot = Long.MIN_VALUE

    override fun intercept(chain: Interceptor.Chain): Response {
        val wait =
            synchronized(lock) {
                val now = clock()
                val slot = maxOf(now, nextSlot)
                nextSlot = slot + minIntervalMillis
                slot - now
            }
        if (wait > 0) sleep(wait)
        return chain.proceed(chain.request())
    }
}

private const val NANOS_PER_MILLI = 1_000_000L
private const val HTTP_TEMPORARY_REDIRECT = 307
private const val HTTP_PERMANENT_REDIRECT = 308
