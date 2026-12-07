package app.giuportal.core.data

import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AtomicWriteTest {
    @get:Rule val dir = TemporaryFolder()

    @Test
    fun `replaces the file and leaves no temporary file behind`() {
        val file = File(dir.root, "plan.enc").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        file.writeBytesAtomically(byteArrayOf(9))
        assertThat(file.readBytes()).isEqualTo(byteArrayOf(9))
        assertThat(dir.root.list()).asList().containsExactly("plan.enc")
    }
}
