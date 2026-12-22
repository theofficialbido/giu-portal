package app.giuportal.core.data.sync

import app.giuportal.core.data.portal.CredentialsRejectedException
import app.giuportal.core.data.portal.HttpStatusException
import app.giuportal.network.ResponseTooLargeException
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.security.cert.CertificateException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

class TransientTest {
    @Test
    fun `server errors, timeouts and rate limits are retried`() {
        listOf(500, 502, 503, 408, 429).forEach {
            assertThat(SyncEngine.transient(HttpStatusException(it))).isTrue()
        }
        assertThat(SyncEngine.transient(SocketTimeoutException())).isTrue()
        assertThat(SyncEngine.transient(IOException("reset"))).isTrue()
    }

    @Test
    fun `a failing step doesn't lose or repeat what the one before it found`() =
        runTest {
            var exams = 0
            var midterms = 0
            val found = mutableListOf<ChangeEvent>()
            val steps =
                listOf<suspend () -> List<ChangeEvent>>(
                    {
                        exams++
                        listOf(ChangeEvent.NewExam("CSEN601"))
                    },
                    {
                        midterms++
                        throw IOException("reset")
                    },
                )
            val failure = runCatching { SyncEngine.runSteps(steps, found) }.exceptionOrNull()
            assertThat(failure).isInstanceOf(IOException::class.java)
            assertThat(found).containsExactly(ChangeEvent.NewExam("CSEN601"))
            assertThat(exams).isEqualTo(1)
            assertThat(midterms).isEqualTo(3)
        }

    @Test
    fun `answers that will repeat are not retried`() {
        listOf(400, 403, 404, 410).forEach {
            assertThat(SyncEngine.transient(HttpStatusException(it))).isFalse()
        }
        assertThat(SyncEngine.transient(ResponseTooLargeException(1))).isFalse()
        assertThat(SyncEngine.transient(CredentialsRejectedException())).isFalse()
        assertThat(SyncEngine.transient(SSLPeerUnverifiedException("pins"))).isFalse()
        val pins = CertificateException("Pin verification failed")
        assertThat(SyncEngine.transient(SSLHandshakeException("handshake").apply { initCause(pins) })).isFalse()
    }
}
