package app.giuportal.feature.portal

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FinancialStatusTest {
    @Test
    fun `a settled payment is paid`() {
        assertThat(isPaid("Paid")).isTrue()
        assertThat(isPaid("Fully paid")).isTrue()
        assertThat(isPaid(" PAID ")).isTrue()
    }

    @Test
    fun `anything not settled is not paid`() {
        assertThat(isPaid("Unpaid")).isFalse()
        assertThat(isPaid("Not paid")).isFalse()
        assertThat(isPaid("Not yet paid")).isFalse()
        assertThat(isPaid("Partially paid")).isFalse()
        assertThat(isPaid("Pending")).isFalse()
        assertThat(isPaid("")).isFalse()
    }
}
