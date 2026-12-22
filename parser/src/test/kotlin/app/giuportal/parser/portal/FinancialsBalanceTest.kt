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
    fun `a due date is not a balance`() {
        assertThat(balance("Due 1/3/2025")).isEmpty()
        assertThat(balance("Due: 2025-03-01. Balance: 500 EGP")).isEqualTo("500 EGP")
    }

    @Test
    fun `a table's Balance header is not read with the first row's number`() {
        val header = "<tr><th>#</th><th>Description</th><th>Amount</th><th>Balance</th></tr>"
        val row = "<tr><td>1</td><td>Tuition</td><td>100</td><td>0</td></tr>"
        assertThat(balance("</p><table>$header$row</table><p>")).isEmpty()
        val total = "<tr><td>Total balance</td><td>750 EGP</td></tr>"
        assertThat(balance("</p><table>$total</table><p>")).isEqualTo("750 EGP")
    }

    @Test
    fun `the keyword must be a whole word`() {
        assertThat(balance("Overdue 3 items")).isEmpty()
    }
}
