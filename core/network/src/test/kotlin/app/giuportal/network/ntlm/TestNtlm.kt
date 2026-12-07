package app.giuportal.network.ntlm

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Builds server-side NTLM messages for tests, the way IIS would. */
object TestNtlm {
    val SERVER_CHALLENGE = hex("0102030405060708")

    const val SERVER_FLAGS =
        NtlmFlags.NEGOTIATE_UNICODE or NtlmFlags.NEGOTIATE_NTLM or
            NtlmFlags.NEGOTIATE_ALWAYS_SIGN or NtlmFlags.NEGOTIATE_EXTENDED_SESSIONSECURITY or
            NtlmFlags.NEGOTIATE_TARGET_INFO or NtlmFlags.NEGOTIATE_VERSION or NtlmFlags.NEGOTIATE_128 or
            NtlmFlags.NEGOTIATE_56

    fun targetInfo(withTimestamp: Boolean = true): ByteArray =
        encodeAvPairs(
            buildList {
                add(AvPair(AvId.NB_DOMAIN_NAME, "GIU".toByteArray(Charsets.UTF_16LE)))
                add(AvPair(AvId.NB_COMPUTER_NAME, "PORTAL01".toByteArray(Charsets.UTF_16LE)))
                add(AvPair(AvId.DNS_DOMAIN_NAME, "giu-uni.de".toByteArray(Charsets.UTF_16LE)))
                if (withTimestamp) add(AvPair(AvId.TIMESTAMP, NtlmV2.fileTime(1_760_000_000_000L)))
            },
        )

    fun challenge(
        targetInfo: ByteArray = targetInfo(),
        flags: Int = SERVER_FLAGS,
        serverChallenge: ByteArray = SERVER_CHALLENGE,
    ): ByteArray {
        val headerSize = 56
        return ByteBuffer
            .allocate(headerSize + targetInfo.size)
            .order(ByteOrder.LITTLE_ENDIAN)
            .apply {
                put("NTLMSSP".toByteArray(Charsets.US_ASCII) + 0)
                putInt(2)
                putShort(0).putShort(0).putInt(headerSize) // target name
                putInt(flags)
                put(serverChallenge)
                put(ByteArray(8))
                putShort(targetInfo.size.toShort()).putShort(targetInfo.size.toShort()).putInt(headerSize)
                put(byteArrayOf(10, 0, 0x61, 0x4A, 0, 0, 0, 0x0F))
                put(targetInfo)
            }.array()
    }

    /** The fields a server reads back from a Type 3. */
    class ParsedAuthenticate(
        val lm: ByteArray,
        val nt: ByteArray,
        val domain: String,
        val user: String,
        val raw: ByteArray,
    ) {
        val ntProofStr get() = nt.copyOfRange(0, 16)
        val blob get() = nt.copyOfRange(16, nt.size)

        /** The client's AV pairs inside the blob: after 28 bytes of header, before 4 trailing zero bytes. */
        val clientAvPairs get() = ChallengeMessage.parseAvPairs(blob.copyOfRange(28, blob.size - 4))
        val mic get() = raw.copyOfRange(72, 88)
    }

    fun parseAuthenticate(bytes: ByteArray): ParsedAuthenticate {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        check(buf.getInt(8) == 3)

        fun field(at: Int): ByteArray {
            val len = buf.getShort(at).toInt() and 0xFFFF
            val off = buf.getInt(at + 4)
            return bytes.copyOfRange(off, off + len)
        }
        return ParsedAuthenticate(
            lm = field(12),
            nt = field(20),
            domain = String(field(28), Charsets.UTF_16LE),
            user = String(field(36), Charsets.UTF_16LE),
            raw = bytes,
        )
    }

    /** Server-side check of an NTLMv2 response, as a DC would do it. */
    fun verify(
        auth: ParsedAuthenticate,
        ntHash: ByteArray,
        serverChallenge: ByteArray = SERVER_CHALLENGE,
    ): Boolean {
        val key = NtlmCrypto.ntowfV2(ntHash, auth.user, auth.domain)
        return NtlmV2.ntProofStr(key, serverChallenge, auth.blob).contentEquals(auth.ntProofStr)
    }

    fun verifyMic(
        auth: ParsedAuthenticate,
        ntHash: ByteArray,
        negotiate: ByteArray,
        challenge: ByteArray,
    ): Boolean {
        val key = NtlmCrypto.ntowfV2(ntHash, auth.user, auth.domain)
        val sessionKey = NtlmCrypto.hmacMd5(key, auth.ntProofStr)
        val zeroed = auth.raw.copyOf().also { ByteArray(16).copyInto(it, 72) }
        return NtlmCrypto.hmacMd5(sessionKey, negotiate, challenge, zeroed).contentEquals(auth.mic)
    }
}
