package app.giuportal.update

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlainNotesTest {
    @Test
    fun `markdown headings, bullets and bold become plain text`() {
        val notes = "## What's new\n\n\n- **Automatic** updates\n* A demo account\nPlain line"
        assertThat(plainNotes(notes)).isEqualTo("What's new\n\n• Automatic updates\n• A demo account\nPlain line")
    }
}
