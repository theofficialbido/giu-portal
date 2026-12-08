package app.giuportal.network

import app.giuportal.network.ntlm.NtlmCredentialSource
import okhttp3.ConnectionPool
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.TlsVersion
import java.util.concurrent.TimeUnit

/** Everything that differs between the real app and tests (MockWebServer runs on localhost with its own CA). */
class NetworkConfig(
    val policy: HostPolicy = HostPolicy.Giu,
    val pinning: PinningPolicy? = PinningPolicy.Giu,
    val channelBinding: Boolean = true,
    val minRequestIntervalMillis: Long = 750,
    val userAgent: String = "GIU-Portal (unofficial)",
    /**
     * True while nothing may be fetched (the demo account): every request fails with [BlockedRequestException] before
     * a socket is opened, so invented data is never mixed with, or sent to, the real portal.
     */
    val offline: () -> Boolean = { false },
)

object GiuHttpClient {
    private const val CONNECT_TIMEOUT_S = 15L
    private const val READ_TIMEOUT_S = 30L
    private const val CALL_TIMEOUT_S = 90L
    private const val MAX_IDLE_CONNECTIONS = 5
    private const val KEEP_ALIVE_S = 60L

    /** TLS 1.2+ with OkHttp's modern cipher suites. Nothing older, no cleartext spec. Shared with [UpdateHttpClient]. */
    internal val TLS =
        ConnectionSpec
            .Builder(ConnectionSpec.MODERN_TLS)
            .tlsVersions(TlsVersion.TLS_1_3, TlsVersion.TLS_1_2)
            .build()

    /**
     * @param base lets tests inject a trust manager for MockWebServer's certificate. Production passes the default.
     */
    fun create(
        credentials: NtlmCredentialSource,
        cookieJar: InMemoryCookieJar,
        config: NetworkConfig = NetworkConfig(),
        base: OkHttpClient.Builder = OkHttpClient.Builder(),
    ): OkHttpClient =
        base
            .connectionSpecs(listOf(TLS))
            // NTLM authenticates a connection; HTTP/2 would multiplex and IIS refuses NTLM over it anyway.
            .protocols(listOf(Protocol.HTTP_1_1))
            .followRedirects(false)
            .followSslRedirects(false)
            // Retrying stays off (it would replay postbacks). Instead, idle sockets are dropped before IIS's own idle
            // timeout (120 s by default) closes them, so a GET after a pause doesn't fail with "unexpected end of stream".
            .connectionPool(ConnectionPool(MAX_IDLE_CONNECTIONS, KEEP_ALIVE_S, TimeUnit.SECONDS))
            .retryOnConnectionFailure(false)
            .cache(null)
            .cookieJar(cookieJar)
            .authenticator(NtlmAuthenticator(credentials, config.policy, config.channelBinding))
            .apply { config.pinning?.let { certificatePinner(it.pinner()) } }
            .addInterceptor(OfflineInterceptor(config.offline))
            .addInterceptor(HostAllowlistInterceptor(config.policy))
            .addInterceptor(SafeRedirectInterceptor(config.policy))
            .addInterceptor(RateLimitInterceptor(config.minRequestIntervalMillis))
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
            .callTimeout(CALL_TIMEOUT_S, TimeUnit.SECONDS)
            .build()
}
