package app.giuportal.network

import com.google.common.truth.Truth.assertThat
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.junit.jupiter.api.Test
import java.lang.reflect.Proxy

class RateLimitInterceptorTest {
    private val request = Request.Builder().url("https://portal.giu-uni.de/").build()
    private val response =
        Response
            .Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .build()

    private val chain =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Interceptor.Chain::class.java)) { _, method, _ ->
            when (method.name) {
                "request" -> request
                "proceed" -> response
                else -> error("unexpected ${method.name}")
            }
        } as Interceptor.Chain

    @Test
    fun `spaces back-to-back requests by the minimum interval`() {
        val slept = mutableListOf<Long>()
        val limiter = RateLimitInterceptor(750, clock = { 10_000L }, sleep = { slept += it })
        repeat(3) { limiter.intercept(chain) }
        assertThat(slept).containsExactly(750L, 1_500L).inOrder()
    }

    @Test
    fun `a clock that starts below zero does not make the first request wait`() {
        val slept = mutableListOf<Long>()
        val limiter = RateLimitInterceptor(750, clock = { -5_000L }, sleep = { slept += it })
        limiter.intercept(chain)
        assertThat(slept).isEmpty()
        limiter.intercept(chain)
        assertThat(slept).containsExactly(750L)
    }
}
