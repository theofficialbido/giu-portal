package app.giuportal.network

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import okio.BufferedSink
import java.io.IOException
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit

sealed interface PageResult {
    data class Page(
        val url: HttpUrl,
        val html: String,
    ) : PageResult

    /** 401 after the handshake: wrong username/password, or the account is locked. */
    data object Unauthorized : PageResult

    data class HttpError(
        val code: Int,
    ) : PageResult
}

class ResponseTooLargeException(
    limit: Long,
) : IOException("Response exceeds $limit bytes")

/** Fetches pages as text, with a hard size cap so a hostile or broken server can't exhaust memory. */
class PageFetcher(
    private val client: OkHttpClient,
    private val maxPageBytes: Long = MAX_PAGE_BYTES,
) {
    /**
     * [client] with a longer limit for the whole call: its own is sized for pages, and would cut off a lecture recording
     * on an ordinary connection. A stalled download still ends at the read timeout. Shares the client's sockets.
     */
    private val downloads = client.newBuilder().callTimeout(DOWNLOAD_TIMEOUT_MIN, TimeUnit.MINUTES).build()

    suspend fun get(url: HttpUrl): PageResult =
        execute(
            Request
                .Builder()
                .url(url)
                .get()
                .build(),
        )

    /** An ASP.NET postback: [fields] must include __VIEWSTATE and friends, in page order. */
    suspend fun post(
        url: HttpUrl,
        fields: List<Pair<String, String>>,
    ): PageResult {
        val body = FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
        return execute(
            Request
                .Builder()
                .url(url)
                .post(body)
                .build(),
        )
    }

    /** Streams a file into [sink], failing once more than [maxBytes] have arrived. Returns the Content-Type. */
    suspend fun download(
        url: HttpUrl,
        maxBytes: Long,
        sink: BufferedSink,
    ): String? =
        downloads.executeCancellable(
            Request
                .Builder()
                .url(url)
                .get()
                .build(),
        ) { response ->
            if (response.code == 401) throw IOException("Unauthorized")
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val declared = response.body.contentLength()
            if (declared > maxBytes) throw ResponseTooLargeException(maxBytes)
            val source = response.body.source()
            var total = 0L
            val buffer = Buffer()
            while (true) {
                val read = source.read(buffer, CHUNK_BYTES)
                if (read == -1L) break
                total += read
                if (total > maxBytes) throw ResponseTooLargeException(maxBytes)
                sink.write(buffer, read)
            }
            sink.flush()
            response.header("Content-Type")
        }

    private suspend fun execute(request: Request): PageResult =
        client.executeCancellable(request) { response ->
            when {
                response.code == 401 -> PageResult.Unauthorized
                !response.isSuccessful -> PageResult.HttpError(response.code)
                else -> PageResult.Page(response.request.url, readBounded(response))
            }
        }

    private fun readBounded(response: Response): String = response.readBoundedText(maxPageBytes)
}

/**
 * Runs [request] on the IO dispatcher and hands the response (headers and body) to [block]. Cancelling the
 * coroutine can't interrupt a blocking socket read, so it cancels the OkHttp call, which closes the socket: a
 * cancelled sync stops at once instead of running on to the call timeout. Not `enqueue`: OkHttp rethrows a
 * non-IOException from the chain on its own thread, which would crash the app instead of reaching the caller.
 */
internal suspend fun <T> OkHttpClient.executeCancellable(
    request: Request,
    block: (Response) -> T,
): T =
    withContext(Dispatchers.IO) {
        val call = newCall(request)
        val canceller =
            launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    call.cancel()
                }
            }
        try {
            call.execute().use(block)
        } catch (e: IOException) {
            // The socket closed under the read because we cancelled: report the cancellation, not a network error
            // (an exception other than CancellationException would fail the caller's parent scope).
            ensureActive()
            throw e
        } finally {
            // This cancels the call too, which is harmless once its response is closed.
            canceller.cancel()
        }
    }

/** The body as text, refusing it once it is longer than [maxBytes]. */
internal fun Response.readBoundedText(maxBytes: Long): String {
    val source = body.source()
    if (source.request(maxBytes + 1)) throw ResponseTooLargeException(maxBytes)
    val charset = body.contentType()?.charset() ?: Charset.forName("UTF-8")
    return source.buffer.readString(charset)
}

private const val MAX_PAGE_BYTES = 4L * 1024 * 1024
private const val CHUNK_BYTES = 64L * 1024
private const val DOWNLOAD_TIMEOUT_MIN = 60L
