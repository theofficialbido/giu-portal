package app.giuportal.network.ntlm

/**
 * What NTLMv2 actually needs: the account and its NT hash. The plaintext password is never stored.
 *
 * The NT hash is still password-equivalent for NTLM (pass-the-hash), so it is protected exactly like a password; the
 * benefit is only that a leak doesn't reveal a password reused on other sites.
 */
class NtlmCredentials(
    val user: String,
    val domain: String,
    ntHash: ByteArray,
) {
    private val hash = ntHash.copyOf()
    private var wiped = false

    /** A copy of the hash, or null once [wipe]d: a handshake must not be answered with an all-zero hash. */
    @Synchronized
    fun ntHash(): ByteArray? = if (wiped) null else hash.copyOf()

    @Synchronized
    fun wipe() {
        wiped = true
        hash.fill(0)
    }

    override fun toString() = "NtlmCredentials(<redacted>)"

    companion object {
        /** Splits `DOMAIN\user` into (user, domain). `user@domain` (UPN) and bare `user` go with an empty domain. */
        fun parseIdentity(raw: String): Pair<String, String> {
            val trimmed = raw.trim()
            val slash = trimmed.indexOf('\\')
            return if (slash > 0) trimmed.substring(slash + 1) to trimmed.substring(0, slash) else trimmed to ""
        }
    }
}

/** Supplies credentials when a challenge arrives; returns null while the app is locked or logged out. */
fun interface NtlmCredentialSource {
    fun current(): NtlmCredentials?
}
