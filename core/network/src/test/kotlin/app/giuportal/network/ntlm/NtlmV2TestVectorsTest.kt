package app.giuportal.network.ntlm

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** MS-NLMP §4.2.4 "NTLMv2 Authentication" test vectors. */
class NtlmV2TestVectorsTest {
    private val user = "User"
    private val domain = "Domain"
    private val serverChallenge = hex("0123456789abcdef")
    private val clientChallenge = hex("aaaaaaaaaaaaaaaa")
    private val time = ByteArray(8)

    // §4.2.4: MsvAvNbDomainName "Domain", MsvAvNbComputerName "Server", MsvAvEOL.
    private val targetInfo =
        hex(
            "02000c0044006f006d00610069006e00" +
                "01000c00530065007200760065007200" +
                "00000000",
        )

    @Test
    fun `NT hash of Password`() {
        assertThat(NtlmCrypto.ntHash("Password".toCharArray()).hex()).isEqualTo("a4f49c406510bdcab6824ee7c30fd852")
    }

    @Test
    fun `NTOWFv2 (4_2_4_1_1)`() {
        val ntHash = NtlmCrypto.ntHash("Password".toCharArray())
        assertThat(NtlmCrypto.ntowfV2(ntHash, user, domain).hex()).isEqualTo("0c868a403bfd7a93a3001ef22ef02e3f")
    }

    @Test
    fun `NTProofStr (4_2_4_2_2) and session base key (4_2_4_1_2)`() {
        val key = NtlmCrypto.ntowfV2(NtlmCrypto.ntHash("Password".toCharArray()), user, domain)
        val blob = NtlmV2.blob(time, clientChallenge, targetInfo)
        val proof = NtlmV2.ntProofStr(key, serverChallenge, blob)
        assertThat(proof.hex()).isEqualTo("68cd0ab851e51c96aabc927bebef6a1c")
        assertThat(NtlmCrypto.hmacMd5(key, proof).hex()).isEqualTo("8de40ccadbc14a82f15cb0ad0de95ca3")
    }

    @Test
    fun `AV pairs round-trip`() {
        val pairs = ChallengeMessage.parseAvPairs(targetInfo)
        assertThat(pairs.map { it.id }).containsExactly(AvId.NB_DOMAIN_NAME, AvId.NB_COMPUTER_NAME).inOrder()
        assertThat(encodeAvPairs(pairs).hex()).isEqualTo(targetInfo.hex())
    }

    @Test
    fun `non-ASCII passwords hash their UTF-16 code units`() {
        // Same as hashing the UTF-16LE bytes of the String, including a surrogate pair.
        val password = "Pässwörd🔒"
        val expected =
            org.bouncycastle.crypto.digests.MD4Digest().run {
                val bytes = password.toByteArray(Charsets.UTF_16LE)
                update(bytes, 0, bytes.size)
                ByteArray(16).also { doFinal(it, 0) }
            }
        assertThat(NtlmCrypto.ntHash(password.toCharArray()).hex()).isEqualTo(expected.hex())
    }

    @Test
    fun `FILETIME epoch`() {
        // 1970-01-01 is 116444736000000000 ticks after 1601-01-01.
        assertThat(NtlmV2.fileTime(0).hex()).isEqualTo("00803ed5deb19d01")
    }
}

fun hex(s: String): ByteArray = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }
