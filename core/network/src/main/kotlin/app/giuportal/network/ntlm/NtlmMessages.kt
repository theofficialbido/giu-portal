package app.giuportal.network.ntlm

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** NEGOTIATE flags (MS-NLMP §2.2.2.5). Only the ones this client reads or sends. */
object NtlmFlags {
    const val NEGOTIATE_UNICODE = 0x00000001
    const val REQUEST_TARGET = 0x00000004
    const val NEGOTIATE_LM_KEY = 0x00000080
    const val NEGOTIATE_NTLM = 0x00000200
    const val NEGOTIATE_ALWAYS_SIGN = 0x00008000
    const val NEGOTIATE_EXTENDED_SESSIONSECURITY = 0x00080000
    const val NEGOTIATE_TARGET_INFO = 0x00800000
    const val NEGOTIATE_VERSION = 0x02000000
    const val NEGOTIATE_128 = 0x20000000
    const val NEGOTIATE_56 = 0x80000000.toInt()

    /** What we ask for. Deliberately absent: OEM strings, LM_KEY, KEY_EXCH, SIGN/SEAL (HTTP auth doesn't use them). */
    const val CLIENT =
        NEGOTIATE_UNICODE or REQUEST_TARGET or NEGOTIATE_NTLM or NEGOTIATE_ALWAYS_SIGN or
            NEGOTIATE_EXTENDED_SESSIONSECURITY or NEGOTIATE_TARGET_INFO or NEGOTIATE_VERSION or NEGOTIATE_128 or
            NEGOTIATE_56
}

/** AV_PAIR ids (MS-NLMP §2.2.2.1). */
object AvId {
    const val EOL = 0
    const val NB_COMPUTER_NAME = 1
    const val NB_DOMAIN_NAME = 2
    const val DNS_COMPUTER_NAME = 3
    const val DNS_DOMAIN_NAME = 4
    const val FLAGS = 6
    const val TIMESTAMP = 7
    const val TARGET_NAME = 9
    const val CHANNEL_BINDINGS = 10
}

class AvPair(
    val id: Int,
    val value: ByteArray,
)

private val SIGNATURE = "NTLMSSP".toByteArray(Charsets.US_ASCII) + 0

/** VERSION structure: Windows 10.0.19041, NTLMSSP revision 15. Informational, but required when a MIC is sent. */
private val VERSION = byteArrayOf(10, 0, 0x61, 0x4A, 0, 0, 0, 0x0F)

private const val MAX_MESSAGE = 64 * 1024

/** Type 1. Domain and workstation are left empty so the device name never leaves the phone. */
object NegotiateMessage {
    fun create(): ByteArray =
        ByteBuffer
            .allocate(40)
            .order(ByteOrder.LITTLE_ENDIAN)
            .apply {
                put(SIGNATURE)
                putInt(1)
                putInt(NtlmFlags.CLIENT)
                putSecurityBuffer(0, 40) // domain
                putSecurityBuffer(0, 40) // workstation
                put(VERSION)
            }.array()
}

/** Type 2, parsed defensively: every length and offset is bounds-checked, because the server is not trusted. */
class ChallengeMessage private constructor(
    val flags: Int,
    val serverChallenge: ByteArray,
    val targetInfo: ByteArray,
    val avPairs: List<AvPair>,
) {
    val timestamp: ByteArray? get() = avPairs.firstOrNull { it.id == AvId.TIMESTAMP }?.value

    /**
     * Refuses anything that can't be NTLMv2. A server that sends no TargetInfo (or one without the NetBIOS names
     * MS-NLMP requires) cannot verify an NTLMv2 response, so it's either very old or trying to downgrade us to v1/LM.
     */
    private fun requireNtlmV2() {
        if (flags and NtlmFlags.NEGOTIATE_UNICODE == 0) throw NtlmException("Server refused Unicode (OEM only)")
        if (flags and NtlmFlags.NEGOTIATE_NTLM == 0) throw NtlmException("Server did not negotiate NTLM")
        if (targetInfo.isEmpty()) throw NtlmException("Server sent no TargetInfo: NTLMv2 not supported")
        val ids = avPairs.map { it.id }.toSet()
        if (AvId.NB_COMPUTER_NAME !in ids || AvId.NB_DOMAIN_NAME !in ids) {
            throw NtlmException("TargetInfo lacks NetBIOS names: NTLMv2 not supported")
        }
        if (timestamp?.size.let { it != null && it != 8 }) throw NtlmException("Bad MsvAvTimestamp")
    }

    companion object {
        fun parse(bytes: ByteArray): ChallengeMessage {
            if (bytes.size < 48 || bytes.size > MAX_MESSAGE) throw NtlmException("Bad CHALLENGE length ${bytes.size}")
            if (!bytes.copyOfRange(0, 8).contentEquals(SIGNATURE)) throw NtlmException("Not an NTLMSSP message")
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            if (buf.getInt(8) != 2) throw NtlmException("Expected a CHALLENGE message")
            val flags = buf.getInt(20)
            val serverChallenge = bytes.copyOfRange(24, 32)
            val targetInfo = readSecurityBuffer(bytes, buf, 40)
            val pairs = parseAvPairs(targetInfo)
            return ChallengeMessage(flags, serverChallenge, targetInfo, pairs).also { it.requireNtlmV2() }
        }

        private fun readSecurityBuffer(
            bytes: ByteArray,
            buf: ByteBuffer,
            at: Int,
        ): ByteArray {
            val len = buf.getShort(at).toInt() and 0xFFFF
            val offset = buf.getInt(at + 4)
            if (len == 0) return ByteArray(0)
            if (offset < 0 || offset > bytes.size || len > bytes.size - offset) {
                throw NtlmException("Security buffer out of bounds")
            }
            return bytes.copyOfRange(offset, offset + len)
        }

        fun parseAvPairs(info: ByteArray): List<AvPair> {
            if (info.isEmpty()) return emptyList()
            val pairs = mutableListOf<AvPair>()
            val buf = ByteBuffer.wrap(info).order(ByteOrder.LITTLE_ENDIAN)
            var pos = 0
            while (pos + 4 <= info.size) {
                val id = buf.getShort(pos).toInt() and 0xFFFF
                val len = buf.getShort(pos + 2).toInt() and 0xFFFF
                pos += 4
                if (id == AvId.EOL) return pairs
                if (len > info.size - pos) throw NtlmException("AV_PAIR out of bounds")
                pairs += AvPair(id, info.copyOfRange(pos, pos + len))
                pos += len
            }
            throw NtlmException("TargetInfo is not terminated by MsvAvEOL")
        }
    }
}

/** Type 3 with an NTLMv2 response, a MIC, the SPN target name and (when available) TLS channel bindings. */
object AuthenticateMessage {
    private const val HEADER = 88
    private const val MIC_OFFSET = 72

    class Input(
        val negotiate: ByteArray,
        val challenge: ByteArray,
        val parsedChallenge: ChallengeMessage,
        val user: String,
        val domain: String,
        val ntHash: ByteArray,
        val clientChallenge: ByteArray,
        /** FILETIME, little-endian, used only when the server didn't send MsvAvTimestamp. */
        val fallbackTimestamp: ByteArray,
        /** e.g. "HTTP/portal.giu-uni.de". */
        val spn: String,
        /** MD5 of gss_channel_bindings_struct, or null if the connection isn't TLS. */
        val channelBindings: ByteArray?,
    )

    fun create(input: Input): ByteArray {
        val challenge = input.parsedChallenge
        val responseKeyNt = NtlmCrypto.ntowfV2(input.ntHash, input.user, input.domain)
        try {
            val serverTimestamp = challenge.timestamp
            val sendMic = serverTimestamp != null
            val timestamp = serverTimestamp ?: input.fallbackTimestamp
            val clientInfo = clientTargetInfo(challenge.avPairs, input.spn, input.channelBindings, sendMic)
            val blob = NtlmV2.blob(timestamp, input.clientChallenge, clientInfo)
            val ntProof = NtlmV2.ntProofStr(responseKeyNt, challenge.serverChallenge, blob)
            val ntResponse = ntProof + blob
            val sessionBaseKey = NtlmCrypto.hmacMd5(responseKeyNt, ntProof)

            // With NTLMv2 the LM response carries nothing useful; zeros, never LM/LMv2 (MS-NLMP §3.1.5.1.2).
            val lmResponse = ByteArray(24)
            val domain = input.domain.toByteArray(Charsets.UTF_16LE)
            val user = input.user.toByteArray(Charsets.UTF_16LE)
            val workstation = ByteArray(0)
            val flags =
                (NtlmFlags.CLIENT and challenge.flags) or NtlmFlags.NEGOTIATE_UNICODE or
                    NtlmFlags.NEGOTIATE_NTLM

            val payload = listOf(lmResponse, ntResponse, domain, user, workstation, ByteArray(0))
            val buf = ByteBuffer.allocate(HEADER + payload.sumOf { it.size }).order(ByteOrder.LITTLE_ENDIAN)
            buf.put(SIGNATURE)
            buf.putInt(3)
            var offset = HEADER
            for (field in payload) {
                buf.putSecurityBuffer(field.size, offset)
                offset += field.size
            }
            buf.putInt(flags)
            buf.put(VERSION)
            buf.put(ByteArray(16)) // MIC placeholder
            payload.forEach { buf.put(it) }
            val message = buf.array()

            if (sendMic) {
                // Key exchange is not negotiated, so ExportedSessionKey = SessionBaseKey.
                val mic = NtlmCrypto.hmacMd5(sessionBaseKey, input.negotiate, input.challenge, message)
                mic.copyInto(message, MIC_OFFSET)
            }
            sessionBaseKey.fill(0)
            return message
        } finally {
            responseKeyNt.fill(0)
        }
    }

    private fun clientTargetInfo(
        server: List<AvPair>,
        spn: String,
        channelBindings: ByteArray?,
        mic: Boolean,
    ): ByteArray {
        val replaced = setOf(AvId.FLAGS, AvId.TARGET_NAME, AvId.CHANNEL_BINDINGS)
        val pairs = server.filter { it.id !in replaced }.toMutableList()
        val serverFlags =
            server
                .firstOrNull { it.id == AvId.FLAGS }
                ?.value
                ?.takeIf { it.size == 4 }
                ?.let { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).int } ?: 0
        val flags = if (mic) serverFlags or 0x2 else serverFlags
        if (flags != 0) pairs += AvPair(AvId.FLAGS, le32(flags))
        pairs += AvPair(AvId.TARGET_NAME, spn.toByteArray(Charsets.UTF_16LE))
        pairs += AvPair(AvId.CHANNEL_BINDINGS, channelBindings ?: ByteArray(16))
        return encodeAvPairs(pairs)
    }
}

/** The NTLMv2 computations from MS-NLMP §3.3.2, split out so they can be checked against the §4.2.4 test vectors. */
object NtlmV2 {
    /** temp = 0x0101 Z(6) Time ClientChallenge Z(4) TargetInfo Z(4). [targetInfo] already ends with MsvAvEOL. */
    fun blob(
        timestamp: ByteArray,
        clientChallenge: ByteArray,
        targetInfo: ByteArray,
    ): ByteArray {
        require(timestamp.size == 8 && clientChallenge.size == 8)
        return byteArrayOf(1, 1, 0, 0, 0, 0, 0, 0) + timestamp + clientChallenge + ByteArray(4) + targetInfo +
            ByteArray(4)
    }

    fun ntProofStr(
        responseKeyNt: ByteArray,
        serverChallenge: ByteArray,
        blob: ByteArray,
    ): ByteArray = NtlmCrypto.hmacMd5(responseKeyNt, serverChallenge, blob)

    /** Windows FILETIME: 100 ns ticks since 1601-01-01, little-endian. */
    fun fileTime(epochMillis: Long): ByteArray = le64((epochMillis + 11_644_473_600_000L) * 10_000L)
}

fun encodeAvPairs(pairs: List<AvPair>): ByteArray {
    val buf = ByteBuffer.allocate(pairs.sumOf { 4 + it.value.size } + 4).order(ByteOrder.LITTLE_ENDIAN)
    pairs.forEach {
        buf.putShort(it.id.toShort())
        buf.putShort(it.value.size.toShort())
        buf.put(it.value)
    }
    buf.putInt(0) // MsvAvEOL
    return buf.array()
}

private fun ByteBuffer.putSecurityBuffer(
    length: Int,
    offset: Int,
) {
    putShort(length.toShort())
    putShort(length.toShort())
    putInt(offset)
}

private fun le32(v: Int) =
    ByteBuffer
        .allocate(4)
        .order(ByteOrder.LITTLE_ENDIAN)
        .putInt(v)
        .array()

private fun le64(v: Long) =
    ByteBuffer
        .allocate(8)
        .order(ByteOrder.LITTLE_ENDIAN)
        .putLong(v)
        .array()
