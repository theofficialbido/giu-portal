package app.giuportal.core.data.sync

import app.giuportal.core.data.portal.CredentialsRejectedException
import app.giuportal.core.data.portal.HttpStatusException
import app.giuportal.network.ResponseTooLargeException
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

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
    fun `answers that will repeat are not retried`() {
        listOf(400, 403, 404, 410).forEach {
            assertThat(SyncEngine.transient(HttpStatusException(it))).isFalse()
        }
        assertThat(SyncEngine.transient(ResponseTooLargeException(1))).isFalse()
        assertThat(SyncEngine.transient(CredentialsRejectedException())).isFalse()
    }
}
