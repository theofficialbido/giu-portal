package app.giuportal.network.ntlm

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.cert.X509Certificate

/**
 * Extended Protection for Authentication: binds the NTLM exchange to this TLS connection (RFC 5929
 * tls-server-end-point), so a MITM holding a different certificate can't relay our handshake to IIS.
 */
object ChannelBinding {
    fun tlsServerEndPoint(cert: X509Certificate): ByteArray {
        // RFC 5929 §4.1: use the certificate's signature hash, upgrading MD5/SHA-1 to SHA-256.
        val alg = cert.sigAlgName.uppercase()
        val hash =
            when {
                alg.startsWith("SHA384") -> "SHA-384"
                alg.startsWith("SHA512") -> "SHA-512"
                else -> "SHA-256"
            }
        return MessageDigest.getInstance(hash).digest(cert.encoded)
    }

    /** MD5 of gss_channel_bindings_struct with empty addresses and application data "tls-server-end-point:" + hash. */
    fun avValue(cert: X509Certificate): ByteArray {
        val appData = "tls-server-end-point:".toByteArray(Charsets.US_ASCII) + tlsServerEndPoint(cert)
        val struct =
            ByteBuffer
                .allocate(20 + appData.size)
                .order(ByteOrder.LITTLE_ENDIAN)
                .putInt(0)
                .putInt(0) // initiator addrtype, address length
                .putInt(0)
                .putInt(0) // acceptor addrtype, address length
                .putInt(appData.size)
                .put(appData)
                .array()
        return NtlmCrypto.md5(struct)
    }
}
