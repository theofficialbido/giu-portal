package app.giuportal.network

import app.giuportal.network.ntlm.AuthenticateMessage
import app.giuportal.network.ntlm.ChallengeMessage
import app.giuportal.network.ntlm.ChannelBinding
import app.giuportal.network.ntlm.NegotiateMessage
import app.giuportal.network.ntlm.NtlmCredentialSource
import app.giuportal.network.ntlm.NtlmException
import app.giuportal.network.ntlm.NtlmV2
import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Base64

/**
 * Answers IIS's `401 WWW-Authenticate: NTLM`/`Negotiate` with an NTLMv2 handshake.
 *
 * NTLM authenticates the TCP connection, so the client must be HTTP/1.1 with keep-alive (see [GiuHttpClient]); OkHttp
 * reuses the pooled connection for the follow-up request. Credentials are only offered to [policy]-allowed URLs, so a
 * redirect or a link to another host can never trigger a handshake.
 */
class NtlmAuthenticator(
    private val credentials: NtlmCredentialSource,
    private val policy: HostPolicy,
    private val channelBinding: Boolean = true,
    private val random: SecureRandom = SecureRandom(),
    private val clock: () -> Long = System::currentTimeMillis,
) : Authenticator {
    /** Kept on the request so the Type 3 can include the Type 1 in its MIC. */
    private class Handshake(
        val negotiate: ByteArray,
        val type3Sent: Boolean,
    )

    @Suppress("ReturnCount") // every early return is a refusal to authenticate; flat is clearer than nested
    override fun authenticate(
        route: Route?,
        response: Response,
    ): Request? {
        val request = response.request
        if (response.code != 401 || !policy.isAllowed(request.url)) return null
        val (scheme, token) = pickChallenge(response) ?: return null
        val state = request.tag(Handshake::class.java)

        if (token == null) {
            // A bare challenge after we already sent a Type 3 means the server rejected the credentials.
            if (state?.type3Sent == true || priorAttempts(response) >= MAX_ATTEMPTS) return null
            if (credentials.current() == null) return null
            val negotiate = NegotiateMessage.create()
            return request
                .newBuilder()
                .header("Authorization", "$scheme ${encode(negotiate)}")
                .tag(Handshake::class.java, Handshake(negotiate, type3Sent = false))
                .build()
        }

        if (state == null || state.type3Sent) return null
        val creds = credentials.current() ?: return null
        val challengeBytes = decode(token)
        val challenge = ChallengeMessage.parse(challengeBytes)
        // Wiped between the lookup and here (the app locked mid-handshake): send nothing rather than a wrong answer.
        val ntHash = creds.ntHash() ?: return null
        try {
            val cert = response.handshake?.peerCertificates?.firstOrNull() as? X509Certificate
            val authenticate =
                AuthenticateMessage.create(
                    AuthenticateMessage.Input(
                        negotiate = state.negotiate,
                        challenge = challengeBytes,
                        parsedChallenge = challenge,
                        user = creds.user,
                        domain = creds.domain,
                        ntHash = ntHash,
                        clientChallenge = ByteArray(8).also(random::nextBytes),
                        fallbackTimestamp = NtlmV2.fileTime(clock()),
                        spn = "HTTP/${request.url.host}",
                        channelBindings = if (channelBinding) cert?.let(ChannelBinding::avValue) else null,
                    ),
                )
            return request
                .newBuilder()
                .header("Authorization", "$scheme ${encode(authenticate)}")
                .tag(Handshake::class.java, Handshake(state.negotiate, type3Sent = true))
                .build()
        } finally {
            ntHash.fill(0)
        }
    }

    /** Prefers `NTLM`, falls back to `Negotiate` (IIS accepts raw NTLMSSP tokens there). Returns (scheme, token?). */
    private fun pickChallenge(response: Response): Pair<String, String?>? {
        val offers = response.headers("WWW-Authenticate").map { it.trim() }
        for (scheme in listOf("NTLM", "Negotiate")) {
            val offer = offers.firstOrNull { it.equals(scheme, true) || it.startsWith("$scheme ", true) } ?: continue
            val token = offer.substring(scheme.length).trim().ifEmpty { null }
            return scheme to token
        }
        return null
    }

    private fun priorAttempts(response: Response): Int =
        generateSequence(response.priorResponse) {
            it.priorResponse
        }.count()

    private fun encode(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)

    private fun decode(token: String): ByteArray =
        try {
            Base64.getDecoder().decode(token)
        } catch (e: IllegalArgumentException) {
            throw NtlmException("CHALLENGE is not base64: ${e.message}", e)
        }

    private companion object {
        const val MAX_ATTEMPTS = 4
    }
}
