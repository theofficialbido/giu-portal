package app.giuportal.network

import app.giuportal.network.ntlm.ChannelBinding
import app.giuportal.network.ntlm.NtlmCredentials
import app.giuportal.network.ntlm.NtlmCrypto
import app.giuportal.network.ntlm.TestNtlm
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import java.net.InetAddress
import java.util.Base64

object TestTls {
    val serverCert: HeldCertificate =
        HeldCertificate
            .Builder()
            .addSubjectAlternativeName("localhost")
            .addSubjectAlternativeName(InetAddress.getByName("localhost").canonicalHostName)
            .build()

    val server: HandshakeCertificates = HandshakeCertificates.Builder().heldCertificate(serverCert).build()
    val client: HandshakeCertificates =
        HandshakeCertificates
            .Builder()
            .addTrustedCertificate(serverCert.certificate)
            .build()

    fun httpsServer(): MockWebServer =
        MockWebServer().apply {
            useHttps(server.sslSocketFactory())
            start()
        }

    fun clientBuilder(): OkHttpClient.Builder =
        OkHttpClient.Builder().sslSocketFactory(client.sslSocketFactory(), client.trustManager)
}

const val PASSWORD = "correct horse battery staple"
val NT_HASH: ByteArray = NtlmCrypto.ntHash(PASSWORD.toCharArray())

fun testCredentials(
    user: String = "student",
    domain: String = "GIU",
) = NtlmCredentials(user, domain, NT_HASH)

fun policyFor(vararg servers: MockWebServer) = HostPolicy(servers.map { AllowedHost(it.hostName, it.port) }.toSet())

fun testClient(
    policy: HostPolicy,
    credentials: NtlmCredentials? = testCredentials(),
    pinning: PinningPolicy? = null,
    channelBinding: Boolean = true,
): OkHttpClient =
    GiuHttpClient.create(
        credentials = { credentials },
        cookieJar = InMemoryCookieJar(policy),
        config = NetworkConfig(policy, pinning, channelBinding, minRequestIntervalMillis = 0),
        base = TestTls.clientBuilder(),
    )

/**
 * Behaves like IIS with Windows Authentication: 401 → Type 1 → 401 + Type 2 → Type 3 → 200 if the NTLMv2 response
 * verifies (and, with [requireChannelBinding], if the client bound it to this TLS certificate).
 */
class FakeIis(
    private val ntHash: ByteArray = NT_HASH,
    private val challenge: ByteArray = TestNtlm.challenge(),
    private val requireChannelBinding: Boolean = false,
    private val okBody: String = "<html><title>ok</title></html>",
) : Dispatcher() {
    @Volatile var negotiate: ByteArray? = null

    @Volatile var lastAuthenticate: TestNtlm.ParsedAuthenticate? = null

    @Volatile var micValid = false

    override fun dispatch(request: RecordedRequest): MockResponse {
        val auth = request.headers["Authorization"] ?: return challengeResponse(null)
        val token = Base64.getDecoder().decode(auth.substringAfter(' '))
        return when (token[8].toInt()) {
            1 -> {
                negotiate = token
                challengeResponse(challenge)
            }

            3 -> {
                val parsed = TestNtlm.parseAuthenticate(token)
                lastAuthenticate = parsed
                micValid = TestNtlm.verifyMic(parsed, ntHash, negotiate!!, challenge)
                val bound =
                    !requireChannelBinding ||
                        parsed.clientAvPairs.any {
                            it.id == 10 &&
                                it.value.contentEquals(ChannelBinding.avValue(TestTls.serverCert.certificate))
                        }
                if (TestNtlm.verify(parsed, ntHash) && bound) {
                    MockResponse
                        .Builder()
                        .code(200)
                        .body(okBody)
                        .build()
                } else {
                    challengeResponse(null)
                }
            }

            else -> {
                MockResponse.Builder().code(400).build()
            }
        }
    }

    private fun challengeResponse(type2: ByteArray?): MockResponse =
        MockResponse
            .Builder()
            .code(401)
            .apply {
                if (type2 == null) {
                    addHeader("WWW-Authenticate", "Negotiate")
                    addHeader("WWW-Authenticate", "NTLM")
                } else {
                    addHeader("WWW-Authenticate", "NTLM " + Base64.getEncoder().encodeToString(type2))
                }
            }.body("<html><title>GIU - Please sign in again</title></html>")
            .build()
}
