package app.giuportal.parser.portal

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalTime

class PortalDatesTest {
    @Test
    fun `portal pages read an ambiguous date day first`() {
        assertThat(PortalDates.date("10/11/2026")).isEqualTo(LocalDate.of(2026, 11, 10))
    }

    @Test
    fun `the CMS reads an ambiguous date month first`() {
        assertThat(PortalDates.date("10/11/2026 1:00:00 PM", monthFirst = true)).isEqualTo(LocalDate.of(2026, 10, 11))
    }

    @Test
    fun `month first still reads a date that only fits one order`() {
        assertThat(PortalDates.date("10/18/2026 5:24:32 PM", monthFirst = true)).isEqualTo(LocalDate.of(2026, 10, 18))
        assertThat(PortalDates.date("18/10/2026", monthFirst = true)).isEqualTo(LocalDate.of(2026, 10, 18))
    }

    @Test
    fun `day first reads a date that only fits month first`() {
        assertThat(PortalDates.date("11/25/2026")).isEqualTo(LocalDate.of(2026, 11, 25))
    }

    @Test
    fun `dotnet default DateTime text is month first even on portal pages`() {
        assertThat(PortalDates.date("11/25/2026 12:00:00 AM")).isEqualTo(LocalDate.of(2026, 11, 25))
        assertThat(PortalDates.date("10/11/2026 12:00:00 AM")).isEqualTo(LocalDate.of(2026, 10, 11))
    }

    @Test
    fun `assorted date formats`() {
        val expected = LocalDate.of(2026, 11, 25)
        listOf(
            "25-Nov-2026",
            "25-Nov-26",
            "25/11/26",
            "25/11/2026",
            "25.11.2026",
            "Nov 25 2026",
            "November 25, 2026",
            "25 November 2026",
            "Wednesday - 25 November 2026",
            "Wednesday, 25 Nov 2026",
            "25th of November 2026",
            "2026-11-25",
            "2026-11-25T00:00:00",
            "Exam on 25-NOV-2026 at 9",
        ).forEach { assertWithMessage(it).that(PortalDates.date(it)).isEqualTo(expected) }
    }

    @Test
    fun `a later candidate is tried when the first one isn't a date`() {
        assertThat(PortalDates.date("MATH 201 Winter 2026 on 25/11/2026")).isEqualTo(LocalDate.of(2026, 11, 25))
        assertThat(PortalDates.date("99/99/2026 then 25-Nov-2026")).isEqualTo(LocalDate.of(2026, 11, 25))
    }

    @Test
    fun `not dates`() {
        listOf("", "TBA", "Week 15", "Saturday", "CSEN 601", "31/31/2026", "Winter 2026", "9:00 AM").forEach {
            assertWithMessage(it).that(PortalDates.date(it)).isNull()
        }
    }

    @Test
    fun `times with and without seconds and meridiem`() {
        assertThat(PortalDates.times("9:00:00 AM")).containsExactly(LocalTime.of(9, 0))
        assertThat(PortalDates.times("1:30:00 PM - 3:00:00 PM"))
            .containsExactly(LocalTime.of(13, 30), LocalTime.of(15, 0))
            .inOrder()
        assertThat(PortalDates.times("9:00AM")).containsExactly(LocalTime.of(9, 0))
        assertThat(PortalDates.times("9:00 a.m.")).containsExactly(LocalTime.of(9, 0))
        assertThat(PortalDates.times("12:00 PM")).containsExactly(LocalTime.of(12, 0))
        assertThat(PortalDates.times("12:15 AM")).containsExactly(LocalTime.of(0, 15))
        assertThat(PortalDates.times("13:30:00")).containsExactly(LocalTime.of(13, 30))
        assertThat(PortalDates.times("08:15 - 09:45"))
            .containsExactly(LocalTime.of(8, 15), LocalTime.of(9, 45))
            .inOrder()
        assertThat(PortalDates.times("9 AM - 11 AM")).containsExactly(LocalTime.of(9, 0), LocalTime.of(11, 0)).inOrder()
        assertThat(PortalDates.times("25:00, 13:00 PM, 9:75")).isEmpty()
    }

    @Test
    fun `the midnight after a DateTime date is dropped`() {
        assertThat(PortalDates.stripMidnight("11/25/2026 12:00:00 AM")).isEqualTo("11/25/2026")
        assertThat(PortalDates.stripMidnight("2026-11-25T00:00:00")).isEqualTo("2026-11-25")
        assertThat(PortalDates.stripMidnight("11/25/2026 9:00:00 AM")).isEqualTo("11/25/2026 9:00:00 AM")
        assertThat(PortalDates.times(PortalDates.stripMidnight("11/25/2026 12:00:00 AM"))).isEmpty()
    }
}
