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

class UpdateClientSecurityTest {
    private lateinit var api: MockWebServer
    private lateinit var assets: MockWebServer
    private lateinit var evil: MockWebServer

    @BeforeEach fun start() {
        api = TestTls.httpsServer()
        assets = TestTls.httpsServer()
        evil = TestTls.httpsServer()
    }

    @AfterEach fun stop() {
        api.close()
        assets.close()
        evil.close()
    }

    private fun fetcher(vararg allowed: MockWebServer) =
        UpdateFetcher(
            UpdateHttpClient.create(
                UpdateNetworkConfig(policyFor(*allowed), userAgent = "Test-Updater/1.0"),
                TestTls.clientBuilder(),
            ),
        )

    private fun redirectTo(url: String) =
        MockResponse
            .Builder()
            .code(302)
            .addHeader("Location", url)
            .build()

    @Test
    fun `the GitHub policy and the portal policy share no host`() {
        GiuHosts.run { listOf(PORTAL, CMS) }.forEach { host ->
            assertThat(HostPolicy.GitHubReleases.isAllowed("https://$host/".toHttpUrl())).isFalse()
        }
        GitHubHosts.ALL.forEach { host ->
            assertThat(HostPolicy.Giu.isAllowed("https://$host/".toHttpUrl())).isFalse()
            assertThat(HostPolicy.GitHubReleases.isAllowed("https://$host/".toHttpUrl())).isTrue()
            assertThat(HostPolicy.GitHubReleases.isAllowed("http://$host/".toHttpUrl())).isFalse()
        }
        assertThat(HostPolicy.GitHubReleases.isAllowed("https://evil.github.com.example/".toHttpUrl())).isFalse()
    }

    @Test
    fun `a download redirected to another allowlisted host is followed, with the app's user agent`() =
        runTest {
            api.enqueue(redirectTo(assets.url("/app.apk").toString()))
            assets.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .body("APK-BYTES")
                    .build(),
            )
            val sink = Buffer()

            val written = fetcher(api, assets).download(api.url("/download"), maxBytes = 1_000, sink = sink)

            assertThat(written).isEqualTo(9)
            assertThat(sink.readUtf8()).isEqualTo("APK-BYTES")
            val request = assets.takeRequest()
            assertThat(request.headers["User-Agent"]).isEqualTo("Test-Updater/1.0")
            assertThat(request.headers["Authorization"]).isNull()
            assertThat(request.headers["Cookie"]).isNull()
        }

    @Test
    fun `a redirect off the updater's allowlist is refused and never requested`() =
        runTest {
            api.enqueue(redirectTo(evil.url("/payload.apk").toString()))

            assertThrows<BlockedRequestException> {
                fetcher(api, assets).download(api.url("/download"), maxBytes = 1_000, sink = Buffer())
            }
            assertThat(evil.requestCount).isEqualTo(0)
        }

    @Test
    fun `a redirect to plain HTTP is refused`() =
        runTest {
            api.enqueue(redirectTo("http://${assets.hostName}:${assets.port}/app.apk"))

            assertThrows<BlockedRequestException> {
                fetcher(api, assets).download(api.url("/download"), maxBytes = 1_000, sink = Buffer())
            }
            assertThat(assets.requestCount).isEqualTo(0)
        }

    @Test
    fun `a host outside the allowlist is blocked before connecting`() =
        runTest {
            assertThrows<BlockedRequestException> {
                fetcher(api).getText(evil.url("/releases/latest"), "application/json", 1_000)
            }
            assertThat(evil.requestCount).isEqualTo(0)
        }

    @Test
    fun `downloads over the size limit are refused, announced or not`() =
        runTest {
            api.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .body("x".repeat(2_000))
                    .build(),
            )
            assertThrows<ResponseTooLargeException> {
                fetcher(api).download(api.url("/big.apk"), maxBytes = 1_000, sink = Buffer())
            }
            api.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .body("x".repeat(2_000))
                    .build(),
            )
            assertThrows<ResponseTooLargeException> {
                fetcher(api).getText(api.url("/latest"), "application/json", maxBytes = 1_000)
            }
        }

    @Test
    fun `error statuses surface as UpdateHttpException`() =
        runTest {
            api.enqueue(MockResponse.Builder().code(403).build())
            val e =
                assertThrows<UpdateHttpException> {
                    fetcher(api).getText(api.url("/latest"), "application/json", maxBytes = 1_000)
                }
            assertThat(e.code).isEqualTo(403)
        }

    @Test
    fun `the portal client refuses everything while offline (demo account)`() =
        runTest {
            val client =
                GiuHttpClient.create(
                    credentials = { null },
                    cookieJar = InMemoryCookieJar(policyFor(api)),
                    config =
                        NetworkConfig(
                            policyFor(api),
                            pinning = null,
                            minRequestIntervalMillis = 0,
                            offline = { true },
                        ),
                    base = TestTls.clientBuilder(),
                )
            assertThrows<BlockedRequestException> { PageFetcher(client).get(api.url("/")) }
            assertThat(api.requestCount).isEqualTo(0)
        }
}
