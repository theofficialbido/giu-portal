package app.giuportal.network

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.io.IOException
import java.security.cert.CertificateException
import java.security.cert.CertificateExpiredException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

class CertificateProblemTest {
    private fun handshake(cause: Throwable?) = SSLHandshakeException("handshake").apply { initCause(cause) }

    @Test
    fun `a pin mismatch is found wherever it was thrown`() {
        val platform = handshake(CertificateException("Pin verification failed"))
        assertThat(platform.certificateProblem()).isEqualTo(CertificateProblem.UNTRUSTED)
        assertThat(SSLPeerUnverifiedException("pins").certificateProblem()).isEqualTo(CertificateProblem.UNTRUSTED)
        val later = IOException("refused").apply { addSuppressed(platform) }
        assertThat(later.certificateProblem()).isEqualTo(CertificateProblem.UNTRUSTED)
    }

    @Test
    fun `an expired certificate is about the date`() {
        val expired = handshake(CertificateException(CertificateExpiredException("expired")))
        assertThat(expired.certificateProblem()).isEqualTo(CertificateProblem.DATE)
    }

    @Test
    fun `other failures are not certificate problems`() {
        assertThat(IOException("reset").certificateProblem()).isNull()
        assertThat(handshake(null).certificateProblem()).isNull()
    }
}
