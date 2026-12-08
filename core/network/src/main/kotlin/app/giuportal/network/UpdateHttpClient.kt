package app.giuportal.network

import okhttp3.Authenticator
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import okio.BufferedSink
import java.io.IOException
import java.util.concurrent.TimeUnit

/** What the updater's client may do. Tests swap the policy for MockWebServer's host. */
class UpdateNetworkConfig(
    val policy: HostPolicy = HostPolicy.GitHubReleases,
    val userAgent: String = "GIU-Portal-Updater",
)

/**
 * The app updater's own HTTP client, separate from the portal's ([GiuHttpClient]) so neither can reach the other's
 * hosts: HTTPS to the four GitHub hosts in [HostPolicy.GitHubReleases] only, redirects followed only between those
 * hosts, no credentials, no cookies, no cache. Its certificates are checked against the system CAs (user-installed CAs
 * are not trusted, see network_security_config.xml) but not pinned: what makes an update safe is that the downloaded
 * APK must be signed with the same key as the installed app, which is checked before anything is installed.
 */
object UpdateHttpClient {
    private const val CONNECT_TIMEOUT_S = 15L
    private const val READ_TIMEOUT_S = 30L
    private const val CALL_TIMEOUT_MIN = 10L
    private const val MAX_REDIRECTS = 5

    /** @param base lets tests inject a trust manager for MockWebServer's certificate. Production passes the default. */
    fun create(
        config: UpdateNetworkConfig = UpdateNetworkConfig(),
        base: OkHttpClient.Builder = OkHttpClient.Builder(),
    ): OkHttpClient =
        base
            .connectionSpecs(listOf(GiuHttpClient.TLS))
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .cache(null)
            .cookieJar(CookieJar.NO_COOKIES)
            .authenticator(Authenticator.NONE)
            .addInterceptor(HostAllowlistInterceptor(config.policy))
            .addInterceptor(SafeRedirectInterceptor(config.policy, MAX_REDIRECTS))
            .addInterceptor { chain ->
                chain.proceed(
                    chain
                        .request()
                        .newBuilder()
                        .header("User-Agent", config.userAgent)
                        .build(),
                )
            }.addNetworkInterceptor(HostAllowlistInterceptor(config.policy))
            .connectTimeout(CONNECT_TIMEOUT_S, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_S, TimeUnit.SECONDS)
            // A release APK on a slow connection: long, but still bounded.
            .callTimeout(CALL_TIMEOUT_MIN, TimeUnit.MINUTES)
            .build()
}

/** GitHub answered with an error status (403 and 429 usually mean its rate limit for unauthenticated calls). */
class UpdateHttpException(
    val code: Int,
) : IOException("HTTP $code")

/** GETs for the updater: a small JSON document, and a size-capped download with progress. */
class UpdateFetcher(
    private val client: OkHttpClient,
) {
    /** The body as text, refused once it exceeds [maxBytes]. */
    suspend fun getText(
        url: HttpUrl,
        accept: String,
        maxBytes: Long,
    ): String =
        client.executeCancellable(
            Request
                .Builder()
                .url(url)
                .header("Accept", accept)
                .get()
                .build(),
        ) { response ->
            if (!response.isSuccessful) throw UpdateHttpException(response.code)
            response.readBoundedText(maxBytes)
        }

    /**
     * Streams [url] into [sink], failing once more than [maxBytes] have arrived (or are announced). Reports
     * (bytes so far, expected total or -1) to [onProgress]. Returns the number of bytes written.
     */
    suspend fun download(
        url: HttpUrl,
        maxBytes: Long,
        sink: BufferedSink,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
    ): Long =
        client.executeCancellable(
            Request
                .Builder()
                .url(url)
                .header("Accept", "application/octet-stream")
                .get()
                .build(),
        ) { response ->
            if (!response.isSuccessful) throw UpdateHttpException(response.code)
            val declared = response.body.contentLength()
            if (declared > maxBytes) throw ResponseTooLargeException(maxBytes)
            val source = response.body.source()
            val buffer = Buffer()
            var total = 0L
            while (true) {
                val read = source.read(buffer, CHUNK_BYTES)
                if (read == -1L) break
                total += read
                if (total > maxBytes) throw ResponseTooLargeException(maxBytes)
                sink.write(buffer, read)
                onProgress(total, declared)
            }
            sink.flush()
            total
        }

    private companion object {
        const val CHUNK_BYTES = 64L * 1024
    }
}
