package app.giuportal.core.data.update

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SignerCheckTest {
    private val ours = setOf("aa11")
    private val theirs = setOf("bb22")

    @Test
    fun `the same signer is accepted`() {
        assertThat(SignerCheck.accepts(ours, setOf("aa11"), null)).isTrue()
    }

    @Test
    fun `a different signer is refused`() {
        assertThat(SignerCheck.accepts(ours, theirs, null)).isFalse()
        assertThat(SignerCheck.accepts(ours, theirs, setOf("cc33", "bb22"))).isFalse()
    }

    @Test
    fun `a rotated key is accepted only if its lineage includes ours`() {
        assertThat(SignerCheck.accepts(ours, theirs, setOf("aa11", "bb22"))).isTrue()
    }

    @Test
    fun `no signers on either side is refused`() {
        assertThat(SignerCheck.accepts(emptySet(), emptySet(), null)).isFalse()
        assertThat(SignerCheck.accepts(ours, emptySet(), null)).isFalse()
        assertThat(SignerCheck.accepts(emptySet(), ours, null)).isFalse()
    }

    @Test
    fun `an extra signer is refused`() {
        assertThat(SignerCheck.accepts(ours, setOf("aa11", "bb22"), null)).isFalse()
    }
}
