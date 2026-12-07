package app.giuportal.parser.portal

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class FinancialsBalanceTest {
    private val url = "https://portal.giu-uni.de/GIUb/F.aspx"

    private fun balance(text: String) = FinancialsParser.parse("<html><body><p>$text</p></body></html>", url).balance

    @Test
    fun `reads an amount after the keyword`() {
        assertThat(balance("Outstanding balance: 1,250.50 EGP")).isEqualTo("1,250.50 EGP")
    }

    @Test
    fun `a sentence ending in the keyword is not a balance`() {
        assertThat(balance("Outstanding balance. Please pay at the office.")).isEmpty()
    }

    @Test
    fun `the keyword must be a whole word`() {
        assertThat(balance("Overdue 3 items")).isEmpty()
    }
}
