package app.giuportal.network

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okio.Buffer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit

class DownloadTimeoutTest {
    private lateinit var cms: MockWebServer

    @BeforeEach fun start() {
        cms = TestTls.httpsServer()
    }

    @AfterEach fun stop() {
        cms.close()
    }

    private fun slowAnswer() =
        cms.enqueue(
            MockResponse
                .Builder()
                .code(200)
                .body("lecture")
                .bodyDelay(3 * PAGE_LIMIT_MS, TimeUnit.MILLISECONDS)
                .build(),
        )

    /** The app's client with the limit for a whole page shortened. */
    private fun fetcher() =
        PageFetcher(
            testClient(policyFor(cms)).newBuilder().callTimeout(PAGE_LIMIT_MS, TimeUnit.MILLISECONDS).build(),
        )

    @Test
    fun `a download may take longer than a page`() =
        runBlocking {
            slowAnswer()
            val sink = Buffer()
            fetcher().download(cms.url("/recording.mp4"), maxBytes = 100, sink = sink)
            assertThat(sink.readUtf8()).isEqualTo("lecture")
        }

    @Test
    fun `a page still has the short limit`() {
        slowAnswer()
        assertThrows<InterruptedIOException> { runBlocking { fetcher().get(cms.url("/")) } }
    }

    private companion object {
        const val PAGE_LIMIT_MS = 1_000L
    }
}
