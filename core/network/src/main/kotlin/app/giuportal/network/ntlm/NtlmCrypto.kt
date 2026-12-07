package app.giuportal.network.ntlm

import org.bouncycastle.crypto.digests.MD4Digest
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * The primitives NTLMv2 needs, all from audited libraries: MD4 from BouncyCastle, MD5 and HMAC-MD5 from the JCA.
 * Nothing here is hand-rolled crypto; it is MS-NLMP §3.3.2 glue.
 */
object NtlmCrypto {
    /**
     * NT hash = MD4(UTF-16LE(password)). The password is read as UTF-16 code units straight from the [CharArray], so it
     * never becomes a String. The caller still owns (and must zero) [password]; the temporary buffer is zeroed here.
     */
    fun ntHash(password: CharArray): ByteArray {
        val utf16le = ByteArray(password.size * 2)
        try {
            for (i in password.indices) {
                val c = password[i].code
                utf16le[2 * i] = (c and 0xFF).toByte()
                utf16le[2 * i + 1] = (c ushr 8).toByte()
            }
            val digest = MD4Digest()
            digest.update(utf16le, 0, utf16le.size)
            return ByteArray(digest.digestSize).also { digest.doFinal(it, 0) }
        } finally {
            utf16le.fill(0)
        }
    }

    /** NTOWFv2 = HMAC_MD5(NT hash, UTF-16LE(Uppercase(user) + domain)). */
    fun ntowfV2(
        ntHash: ByteArray,
        user: String,
        domain: String,
    ): ByteArray = hmacMd5(ntHash, (user.uppercase() + domain).toByteArray(Charsets.UTF_16LE))

    fun hmacMd5(
        key: ByteArray,
        vararg data: ByteArray,
    ): ByteArray {
        val mac = Mac.getInstance("HmacMD5")
        mac.init(SecretKeySpec(key, "HmacMD5"))
        data.forEach(mac::update)
        return mac.doFinal()
    }

    fun md5(data: ByteArray): ByteArray = MessageDigest.getInstance("MD5").digest(data)
}
