package app.giuportal.network.ntlm

import java.io.IOException

/** The server's NTLM message was malformed, or it asked for something weaker than NTLMv2. */
class NtlmException(
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)
