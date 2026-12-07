package app.giuportal.network

import app.giuportal.network.ntlm.AvId
import app.giuportal.network.ntlm.ChannelBinding
import app.giuportal.network.ntlm.NtlmCrypto
import app.giuportal.network.ntlm.NtlmException
import app.giuportal.network.ntlm.TestNtlm
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class NtlmHandshakeTest {
    private lateinit var server: MockWebServer

    @BeforeEach fun start() {
        server = TestTls.httpsServer()
    }

    @AfterEach fun stop() = server.close()

    @Test
    fun `full handshake with channel binding and MIC`() =
        runTest {
            val iis = FakeIis(requireChannelBinding = true)
            server.dispatcher = iis
            val fetcher = PageFetcher(testClient(policyFor(server)))

            val result = fetcher.get(server.url("/GIUb/Default.aspx"))

            assertThat(result).isInstanceOf(PageResult.Page::class.java)
            val auth = iis.lastAuthenticate!!
            assertThat(auth.user).isEqualTo("student")
            assertThat(auth.domain).isEqualTo("GIU")
            assertThat(auth.lm.all { it == 0.toByte() }).isTrue() // no LM/LMv2 response
            assertThat(iis.micValid).isTrue()
            val pairs = auth.clientAvPairs.associate { it.id to it.value }
            assertThat(pairs[AvId.CHANNEL_BINDINGS]).isEqualTo(ChannelBinding.avValue(TestTls.serverCert.certificate))
            assertThat(String(pairs[AvId.TARGET_NAME]!!, Charsets.UTF_16LE)).isEqualTo("HTTP/${server.hostName}")
        }

    @Test
    fun `the Type 1 and Type 3 travel on the same connection`() =
        runTest {
            server.dispatcher = FakeIis()
            PageFetcher(testClient(policyFor(server))).get(server.url("/"))

            val requests = List(3) { server.takeRequest() }
            assertThat(requests.map { it.connectionIndex }.distinct()).hasSize(1)
        }

    @Test
    fun `wrong password ends as Unauthorized, without looping`() =
        runTest {
            server.dispatcher = FakeIis(ntHash = NtlmCrypto.ntHash("wrong".toCharArray()))
            val result = PageFetcher(testClient(policyFor(server))).get(server.url("/"))

            assertThat(result).isEqualTo(PageResult.Unauthorized)
            assertThat(server.requestCount).isAtMost(4)
        }

    @Test
    fun `no credentials (locked or logged out) means no handshake`() =
        runTest {
            server.dispatcher = FakeIis()
            val result = PageFetcher(testClient(policyFor(server), credentials = null)).get(server.url("/"))

            assertThat(result).isEqualTo(PageResult.Unauthorized)
            assertThat(server.requestCount).isEqualTo(1) // the anonymous request only; no handshake is started
        }

    @Test
    fun `server offering only NTLMv1 is refused`() =
        runTest {
            server.dispatcher = FakeIis(challenge = TestNtlm.challenge(targetInfo = ByteArray(0)))

            assertThrows<NtlmException> { PageFetcher(testClient(policyFor(server))).get(server.url("/")) }
        }

    @Test
    fun `server without MsvAvTimestamp still gets an NTLMv2 response, without MIC`() =
        runTest {
            val iis = FakeIis(challenge = TestNtlm.challenge(targetInfo = TestNtlm.targetInfo(withTimestamp = false)))
            server.dispatcher = iis

            val result = PageFetcher(testClient(policyFor(server))).get(server.url("/"))

            assertThat(result).isInstanceOf(PageResult.Page::class.java)
            assertThat(iis.lastAuthenticate!!.mic.all { it == 0.toByte() }).isTrue()
        }
}
