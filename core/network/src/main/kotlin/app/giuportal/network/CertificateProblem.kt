package app.giuportal.network

import java.security.cert.CertificateException
import java.security.cert.CertificateExpiredException
import java.security.cert.CertificateNotYetValidException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

/** Why a server's certificate was refused. Either way the connection was closed before anything was sent. */
enum class CertificateProblem {
    /** Not the pinned one, not from a trusted authority, or for another host: possible interception. */
    UNTRUSTED,

    /** Out of its validity period, which is also what a wrong clock on this phone looks like. */
    DATE,
}

private fun isAboutDate(e: Throwable) = e is CertificateExpiredException || e is CertificateNotYetValidException

/**
 * The certificate problem behind this failure, or null if it is something else. Android checks the pins of the network
 * security config during the handshake, so a mismatch arrives as an [SSLHandshakeException] caused by a
 * [CertificateException], before OkHttp's own check ([SSLPeerUnverifiedException]) runs. OkHttp may also have tried
 * another address since, which leaves the first failure among the suppressed ones.
 */
fun Throwable.certificateProblem(): CertificateProblem? {
    val seen = linkedSetOf<Throwable>()

    fun visit(e: Throwable?) {
        if (e == null || !seen.add(e)) return
        visit(e.cause)
        e.suppressed.forEach(::visit)
    }
    visit(this)
    return when {
        seen.any { it is SSLPeerUnverifiedException } -> CertificateProblem.UNTRUSTED
        seen.none { it is SSLHandshakeException } || seen.none { it is CertificateException } -> null
        seen.any(::isAboutDate) -> CertificateProblem.DATE
        else -> CertificateProblem.UNTRUSTED
    }
}
