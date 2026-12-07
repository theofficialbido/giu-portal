package app.giuportal.network

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.concurrent.TimeUnit

class PageFetcherCancellationTest {
    private lateinit var portal: MockWebServer

    @BeforeEach fun start() {
        portal = TestTls.httpsServer()
    }

    @AfterEach fun stop() {
        portal.close()
    }

    @Test
    fun `cancelling the coroutine cancels the request instead of waiting for a slow server`() =
        runBlocking {
            portal.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .body("<html></html>")
                    .headersDelay(SLOW_SECONDS, TimeUnit.SECONDS)
                    .build(),
            )
            val fetcher = PageFetcher(testClient(policyFor(portal)))
            val job = launch(Dispatchers.Default) { fetcher.get(portal.url("/")) }
            portal.takeRequest() // the request is on the wire, the server is sitting on the answer

            val started = System.nanoTime()
            job.cancelAndJoin()
            val elapsedMillis = (System.nanoTime() - started) / 1_000_000

            assertThat(elapsedMillis).isLessThan(TimeUnit.SECONDS.toMillis(SLOW_SECONDS) / 2)
        }

    private companion object {
        const val SLOW_SECONDS = 10L
    }
}
