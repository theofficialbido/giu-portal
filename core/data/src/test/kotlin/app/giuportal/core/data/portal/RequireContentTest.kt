package app.giuportal.core.data.portal

import app.giuportal.parser.ParseException
import org.junit.Assert.assertThrows
import org.junit.Test

class RequireContentTest {
    private fun check(
        old: List<String>?,
        new: List<String>,
        recognised: Boolean,
    ) = requireContent(old, Parsed(new, recognised)) { it.isEmpty() }

    @Test
    fun `an unrecognised page doesn't blank what is cached`() {
        assertThrows(ParseException::class.java) { check(listOf("a"), emptyList(), recognised = false) }
    }

    @Test
    fun `a recognised page may be empty, and nothing cached is nothing to lose`() {
        check(listOf("a"), emptyList(), recognised = true)
        check(null, emptyList(), recognised = false)
        check(emptyList(), emptyList(), recognised = false)
        check(listOf("a"), listOf("b"), recognised = false)
    }
}
