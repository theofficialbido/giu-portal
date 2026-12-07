package app.giuportal.core.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalTime

class UntilLabelTest {
    private val start = LocalTime.of(10, 0)

    @Test
    fun `a clock a few milliseconds past the minute does not shorten the gap`() {
        assertThat(untilLabel(LocalTime.of(9, 45, 0, 3_000_000), start)).isEqualTo("in 15 min")
    }

    @Test
    fun `one minute before the start is one minute, not now`() {
        assertThat(untilLabel(LocalTime.of(9, 59, 0, 3_000_000), start)).isEqualTo("in 1 min")
    }

    @Test
    fun `now only when the start is the current minute or past`() {
        assertThat(untilLabel(LocalTime.of(10, 0, 30), start)).isEqualTo("now")
        assertThat(untilLabel(LocalTime.of(10, 5), start)).isEqualTo("now")
    }

    @Test
    fun `hours and minutes`() {
        assertThat(untilLabel(LocalTime.of(8, 40), start)).isEqualTo("in 1 h 20 min")
        assertThat(untilLabel(LocalTime.of(8, 0), start)).isEqualTo("in 2 h")
    }
}
