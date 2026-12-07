package app.giuportal.network

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.HttpUrl.Companion.toHttpUrl
import okio.Buffer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Instant
import javax.net.ssl.SSLPeerUnverifiedException

class NetworkSecurityTest {
    private lateinit var portal: MockWebServer
    private lateinit var evil: MockWebServer

    @BeforeEach fun start() {
        portal = TestTls.httpsServer()
        evil = TestTls.httpsServer()
    }

    @AfterEach fun stop() {
        portal.close()
        evil.close()
    }

    @Test
    fun `redirect to another host is refused and that host never receives a request`() =
        runTest {
            evil.dispatcher = FakeIis()
            portal.enqueue(
                MockResponse
                    .Builder()
                    .code(302)
                    .addHeader("Location", evil.url("/steal"))
                    .build(),
            )

            assertThrows<BlockedRequestException> {
                PageFetcher(testClient(policyFor(portal))).get(portal.url("/"))
            }
            assertThat(evil.requestCount).isEqualTo(0)
        }

    @Test
    fun `redirect to an allowlisted host never carries the previous Authorization header`() =
        runTest {
            // Portal authenticates, then redirects to the CMS (also allowlisted), which doesn't challenge.
            portal.dispatcher =
                object : mockwebserver3.Dispatcher() {
                    val iis = FakeIis()

                    override fun dispatch(request: mockwebserver3.RecordedRequest): MockResponse {
                        val r = iis.dispatch(request)
                        return if (r.code == 200) {
                            MockResponse
                                .Builder()
                                .code(302)
                                .addHeader("Location", evil.url("/next"))
                                .build()
                        } else {
                            r
                        }
                    }
                }
            evil.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .body("cms")
                    .build(),
            )

            PageFetcher(testClient(policyFor(portal, evil))).get(portal.url("/"))

            assertThat(evil.takeRequest().headers["Authorization"]).isNull()
        }

    @Test
    fun `HTTPS to HTTP downgrade is refused`() =
        runTest {
            val http = "http://${portal.hostName}:${portal.port}/plain"
            portal.enqueue(
                MockResponse
                    .Builder()
                    .code(301)
                    .addHeader("Location", http)
                    .build(),
            )

            assertThrows<BlockedRequestException> {
                PageFetcher(testClient(policyFor(portal))).get(portal.url("/"))
            }
            assertThat(portal.requestCount).isEqualTo(1)
        }

    @Test
    fun `host not on the allowlist is blocked before connecting`() =
        runTest {
            assertThrows<BlockedRequestException> {
                PageFetcher(testClient(policyFor(portal))).get(evil.url("/"))
            }
            assertThat(evil.requestCount).isEqualTo(0)
        }

    @Test
    fun `URL-embedded credentials are refused`() =
        runTest {
            val url =
                portal
                    .url("/")
                    .newBuilder()
                    .username("user")
                    .password("pass")
                    .build()
            assertThrows<BlockedRequestException> { PageFetcher(testClient(policyFor(portal))).get(url) }
        }

    @Test
    fun `plain http is refused even for an allowlisted host`() =
        runTest {
            val url = "http://${portal.hostName}:${portal.port}/".toHttpUrl()
            assertThrows<BlockedRequestException> { PageFetcher(testClient(policyFor(portal))).get(url) }
        }

    @Test
    fun `pin mismatch fails the connection`() =
        runTest {
            portal.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .body("hi")
                    .build(),
            )
            val pinning =
                PinningPolicy(
                    mapOf(portal.hostName to listOf(PinningPolicy.SECTIGO_DV_R36)),
                    expires = Instant.parse("2999-01-01T00:00:00Z"),
                )

            val e =
                assertThrows<java.io.IOException> {
                    PageFetcher(testClient(policyFor(portal), pinning = pinning)).get(portal.url("/"))
                }
            // OkHttp may try another route (e.g. ::1) after the pin failure; the pin failure is then in the chain.
            val chain = generateSequence<Throwable>(e) { it.cause }.flatMap { sequenceOf(it) + it.suppressed }
            assertThat(chain.any { it is SSLPeerUnverifiedException }).isTrue()
            assertThat(portal.requestCount).isEqualTo(0)
        }

    @Test
    fun `expired pin set falls back to normal validation`() =
        runTest {
            portal.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .body("hi")
                    .build(),
            )
            val pinning =
                PinningPolicy(
                    mapOf(portal.hostName to listOf(PinningPolicy.SECTIGO_DV_R36)),
                    expires = Instant.parse("2000-01-01T00:00:00Z"),
                )

            val result = PageFetcher(testClient(policyFor(portal), pinning = pinning)).get(portal.url("/"))
            assertThat(result).isInstanceOf(PageResult.Page::class.java)
        }

    @Test
    fun `oversized page is rejected`() =
        runTest {
            val big = Buffer().write(ByteArray(64 * 1024) { 'a'.code.toByte() })
            portal.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .body(big)
                    .build(),
            )

            assertThrows<ResponseTooLargeException> {
                PageFetcher(testClient(policyFor(portal)), maxPageBytes = 1024).get(portal.url("/"))
            }
        }

    @Test
    fun `oversized download is rejected while streaming`() =
        runTest {
            val big = Buffer().write(ByteArray(64 * 1024))
            portal.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .body(big)
                    .build(),
            )

            assertThrows<ResponseTooLargeException> {
                PageFetcher(testClient(policyFor(portal))).download(portal.url("/f.pdf"), 1024, Buffer())
            }
        }

    @Test
    fun `cookies from a non-allowlisted host are not stored`() {
        val jar = InMemoryCookieJar(policyFor(portal))
        val url = evil.url("/")
        jar.saveFromResponse(url, listOf(okhttp3.Cookie.parse(url, "ASP.NET_SessionId=x; Path=/")!!))
        assertThat(jar.loadForRequest(url)).isEmpty()
    }
}
