package app.giuportal.network.ntlm

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.random.Random

class ChallengeMessageTest {
    @Test
    fun `parses a well-formed NTLMv2 challenge`() {
        val msg = ChallengeMessage.parse(TestNtlm.challenge())
        assertThat(msg.serverChallenge.hex()).isEqualTo(TestNtlm.SERVER_CHALLENGE.hex())
        assertThat(msg.timestamp).isNotNull()
    }

    @Test
    fun `refuses a server that offers no TargetInfo (NTLMv1 only)`() {
        val e = assertThrows<NtlmException> { ChallengeMessage.parse(TestNtlm.challenge(targetInfo = ByteArray(0))) }
        assertThat(e).hasMessageThat().contains("NTLMv2")
    }

    @Test
    fun `refuses TargetInfo without NetBIOS names`() {
        val info = encodeAvPairs(listOf(AvPair(AvId.DNS_DOMAIN_NAME, "giu".toByteArray(Charsets.UTF_16LE))))
        assertThrows<NtlmException> { ChallengeMessage.parse(TestNtlm.challenge(targetInfo = info)) }
    }

    @Test
    fun `refuses OEM-only servers`() {
        val flags = TestNtlm.SERVER_FLAGS and NtlmFlags.NEGOTIATE_UNICODE.inv()
        assertThrows<NtlmException> { ChallengeMessage.parse(TestNtlm.challenge(flags = flags)) }
    }

    @Test
    fun `out-of-bounds TargetInfo offset is rejected, not read`() {
        val bytes = TestNtlm.challenge()
        bytes[44] = 0x7F // TargetInfo offset far past the end
        assertThrows<NtlmException> { ChallengeMessage.parse(bytes) }
    }

    @Test
    fun `unterminated AV pairs are rejected`() {
        val info = TestNtlm.targetInfo().copyOfRange(0, TestNtlm.targetInfo().size - 4)
        assertThrows<NtlmException> { ChallengeMessage.parse(TestNtlm.challenge(targetInfo = info)) }
    }

    @Test
    fun `random garbage only ever fails with NtlmException`() {
        val random = Random(42)
        val valid = TestNtlm.challenge()
        repeat(5_000) {
            val bytes =
                if (it % 2 == 0) {
                    random.nextBytes(random.nextInt(0, 300))
                } else {
                    valid.copyOf().also { b -> repeat(4) { b[random.nextInt(b.size)] = random.nextInt().toByte() } }
                }
            try {
                ChallengeMessage.parse(bytes)
            } catch (_: NtlmException) {
                // expected
            }
        }
    }
}
