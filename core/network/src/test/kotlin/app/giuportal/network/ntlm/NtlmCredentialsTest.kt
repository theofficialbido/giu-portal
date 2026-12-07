package app.giuportal.network.ntlm

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class NtlmCredentialsTest {
    @Test
    fun `hands out a copy of the hash until it is wiped`() {
        val creds = NtlmCredentials("user", "GIU", byteArrayOf(1, 2, 3))
        val copy = creds.ntHash()
        assertThat(copy).isEqualTo(byteArrayOf(1, 2, 3))
        copy!!.fill(0)
        assertThat(creds.ntHash()).isEqualTo(byteArrayOf(1, 2, 3))
    }

    @Test
    fun `a wiped hash is gone rather than all zeros`() {
        val creds = NtlmCredentials("user", "GIU", byteArrayOf(1, 2, 3))
        creds.wipe()
        assertThat(creds.ntHash()).isNull()
    }
}
