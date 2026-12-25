package app.giuportal.parser.portal

import app.giuportal.model.AttendanceStatus
import app.giuportal.model.PortalNotification
import app.giuportal.model.PortalSection
import app.giuportal.model.SlotType
import app.giuportal.parser.Fixtures
import app.giuportal.parser.Pages
import app.giuportal.parser.SignedOutException
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/** Against SYNTHETIC fixtures (fixtures/portal/synthetic) with invented data. */
class PortalParsersTest {
    private val base = "https://portal.giu-uni.de/GIUb/"

    private fun fixture(name: String) = Fixtures.read("portal/synthetic/$name.html")

    @Test
    fun `menu maps sections from link text`() {
        val menu = PortalMenuParser.parse(fixture("menu"), base + "Default.aspx")
        assertThat(menu[PortalSection.SCHEDULE]).isEqualTo(base + "Student/Schedule.aspx")
        assertThat(menu[PortalSection.TRANSCRIPT]).isEqualTo(base + "Student/Transcript.aspx")
        assertThat(menu[PortalSection.GRADES]).isEqualTo(base + "Student/CheckGrades.aspx")
        assertThat(menu[PortalSection.EXAMS]).isEqualTo(base + "Student/ExamSeats.aspx")
        assertThat(menu[PortalSection.FINANCIALS]).isEqualTo(base + "Student/Balance.aspx")
        assertThat(menu.values).doesNotContain("https://evil.example.com/Schedule.aspx")
    }

    @Test
    fun `schedule grid`() {
        val slots = ScheduleParser.parse(fixture("schedule"), base)
        val first = slots.first { it.day == DayOfWeek.SATURDAY && it.slot == 1 }
        assertThat(first.courseCode).isEqualTo("CSEN601")
        assertThat(first.type).isEqualTo(SlotType.LECTURE)
        assertThat(first.location).isEqualTo("H12")
        val lab = slots.first { it.day == DayOfWeek.SUNDAY && it.slot == 3 }
        assertThat(lab.type).isEqualTo(SlotType.LAB)
        assertThat(lab.location).isEqualTo("C7.203")
        assertThat(slots.none { it.day == DayOfWeek.SATURDAY && it.slot == 2 }).isTrue() // "Free"
    }

    @Test
    fun `a period without a time doesn't shift the later ones`() {
        fun timings(vararg headers: String): List<LocalTime> {
            val head = headers.joinToString("") { "<th>$it</th>" }
            val rows = listOf("Saturday", "Sunday").joinToString("") { "<tr><td>$it</td><td>Free</td></tr>" }
            return ScheduleParser.timings("<table><tr><th>Day</th>$head</tr>$rows</table>", base).map { it.start }
        }
        val first = "First 8:30-10:00"
        val third = "Third 12:00-13:30"
        assertThat(timings(first, "Second 10:15-11:45", "Notes"))
            .containsExactly(LocalTime.of(8, 30), LocalTime.of(10, 15))
            .inOrder()
        assertThat(timings(first, "Second", third)).isEmpty()
        assertThat(timings("First", third)).isEmpty()
    }

    @Test
    fun `exams`() {
        val exams = ExamsParser.parse(fixture("exams"), base)
        assertThat(exams).hasSize(2)
        assertThat(exams[0].courseCode).isEqualTo("CSEN601")
        assertThat(exams[0].date).isEqualTo(LocalDate.of(2025, 6, 14))
        assertThat(exams[0].start).isEqualTo(LocalTime.of(9, 0))
        assertThat(exams[0].end).isEqualTo(LocalTime.of(12, 0))
        assertThat(exams[0].seat).isEqualTo("42")
        assertThat(exams[0].type).isEqualTo("Final")
        assertThat(exams[0].hall).isEqualTo("Exam Hall 1")
        assertThat(exams[1].date).isEqualTo(LocalDate.of(2025, 6, 17))
        assertThat(exams[1].start).isEqualTo(LocalTime.of(13, 0))
    }

    @Test
    fun `exam seats page with rows in assorted formats`() {
        // The real ViewExamSeat_m page (Table2, td>b headers) with rows added; see the fixture.
        val exams = ExamsParser.parse(fixture("exam_seat_filled"), base)
        assertThat(exams.map { it.courseCode }).containsExactly("CSEN601", "MATH501", "DMET502", "PHYS101").inOrder()

        // .NET's default DateTime text, month first, with the midnight dropped; times with seconds and AM/PM.
        with(exams[0]) {
            assertThat(courseName).isEqualTo("Computer Architecture")
            assertThat(type).isEqualTo("Final")
            assertThat(date).isEqualTo(LocalDate.of(2026, 11, 28))
            assertThat(start).isEqualTo(LocalTime.of(9, 0))
            assertThat(end).isEqualTo(LocalTime.of(11, 0))
            assertThat(hall).isEqualTo("Exam Hall 1")
            assertThat(seat).isEqualTo("142")
            assertThat(dateText).isEqualTo("Saturday, 11/28/2026")
            assertThat(timeText).isEqualTo("9:00:00 AM – 11:00:00 AM")
        }
        // Cells wrapped in spans; "30-Nov-2026".
        with(exams[1]) {
            assertThat(courseName).isEqualTo("Discrete Math")
            assertThat(type).isEqualTo("Midterm")
            assertThat(date).isEqualTo(LocalDate.of(2026, 11, 30))
            assertThat(start).isEqualTo(LocalTime.of(13, 0))
            assertThat(end).isEqualTo(LocalTime.of(15, 0))
            assertThat(hall).isEqualTo("H3")
            assertThat(seat).isEqualTo("7")
        }
        // One cell more than the header (a leading row number): realigned. Day-first "2/12/2026".
        with(exams[2]) {
            assertThat(courseName).isEqualTo("Computer Graphics")
            assertThat(type).isEqualTo("Final")
            assertThat(date).isEqualTo(LocalDate.of(2026, 12, 2))
            assertThat(start).isEqualTo(LocalTime.of(13, 30))
            assertThat(end).isEqualTo(LocalTime.of(15, 30))
            assertThat(hall).isEqualTo("B2.01")
            assertThat(seat).isEqualTo("15")
        }
        // Nothing parseable: the raw text is kept for the screen to show.
        with(exams[3]) {
            assertThat(courseName).isEqualTo("Physics I")
            assertThat(date).isNull()
            assertThat(start).isNull()
            assertThat(dateText).isEqualTo("Week 15 (TBA)")
            assertThat(timeText).isEqualTo("Morning")
            assertThat(hall).isEmpty()
            assertThat(seat).isEmpty()
        }
    }

    @Test
    fun `exam headers in th under a title row, one time column, exam as the type`() {
        val html =
            "<html><body><table>" +
                "<tr><td colspan=\"7\">Exam seats - Winter 2026</td></tr>" +
                "<tr><th>Course</th><th>Exam Day</th><th>Date</th><th>Time</th><th>Hall</th><th>Seat</th>" +
                "<th>Exam</th></tr>" +
                "<tr><td>CSEN 601 Arch</td><td>Saturday</td><td>Nov 28 2026</td><td>9:00 AM - 11:00 AM</td>" +
                "<td>H1</td><td>5</td><td>Final</td></tr>" +
                "</table></body></html>"
        val exam = ExamsParser.parse(html, base).single()
        assertThat(exam.date).isEqualTo(LocalDate.of(2026, 11, 28))
        assertThat(exam.start).isEqualTo(LocalTime.of(9, 0))
        assertThat(exam.end).isEqualTo(LocalTime.of(11, 0))
        assertThat(exam.type).isEqualTo("Final")
        assertThat(exam.hall).isEqualTo("H1")
        assertThat(exam.seat).isEqualTo("5")
    }

    @Test
    fun `exam rows in a table of their own, or nested in one wide cell`() {
        val header =
            "<tr><td><b>Course Name - Season</b></td><td><b>Exam Day</b></td><td><b>Date</b></td>" +
                "<td><b>Start Time</b></td><td><b>End Time</b></td><td><b>Hall</b></td><td><b>Seat</b></td>" +
                "<td><b>Exam Type</b></td></tr>"
        val cells =
            "<td>CSEN 601 - Arch - Winter 2026</td><td>Saturday</td><td>28/11/2026</td><td>9:00 AM</td>" +
                "<td>11:00 AM</td><td>H1</td><td>5</td><td>Final</td>"
        val separate = "<html><body><table>$header</table><table><tr>$cells</tr></table></body></html>"
        val nested =
            "<html><body><table>$header<tr><td colspan=\"8\"><table><tr>$cells</tr></table></td></tr></table></body></html>"
        listOf(separate, nested).forEach { html ->
            val exam = ExamsParser.parse(html, base).single()
            assertThat(exam.courseCode).isEqualTo("CSEN601")
            assertThat(exam.courseName).isEqualTo("Arch")
            assertThat(exam.date).isEqualTo(LocalDate.of(2026, 11, 28))
            assertThat(exam.start).isEqualTo(LocalTime.of(9, 0))
            assertThat(exam.hall).isEqualTo("H1")
            assertThat(exam.seat).isEqualTo("5")
            assertThat(exam.type).isEqualTo("Final")
        }
    }

    @Test
    fun `exam row of plain text is searched for a date, times and labelled hall and seat`() {
        val html =
            "<html><body><table><tr><td>Course</td><td>Date</td><td>Hall</td><td>Seat</td></tr>" +
                "<tr><td colspan=\"4\">CSEN 601 Computer Architecture Saturday 28/11/2026 9:00 AM to 11:00 AM " +
                "Hall: H12 Seat: 33</td></tr></table></body></html>"
        val exam = ExamsParser.parse(html, base).single()
        assertThat(exam.courseName).isEqualTo("Computer Architecture")
        assertThat(exam.date).isEqualTo(LocalDate.of(2026, 11, 28))
        assertThat(exam.start).isEqualTo(LocalTime.of(9, 0))
        assertThat(exam.end).isEqualTo(LocalTime.of(11, 0))
        assertThat(exam.dateText).isNotEmpty() // or its list passes for one cached by the older parser
        assertThat(exam.hall).isEqualTo("H12")
        assertThat(exam.seat).isEqualTo("33")
    }

    private val examSeatHeader =
        "<tr><td><b>Course Name - Season</b></td><td><b>Exam Day</b></td><td><b>Date</b></td>" +
            "<td><b>Start Time</b></td><td><b>End Time</b></td><td><b>Hall</b></td><td><b>Seat</b></td>" +
            "<td><b>Exam Type</b></td></tr>"

    private fun examSeatRow(
        day: String,
        date: String,
    ) = "<tr><td>CSEN 601 - Computer Architecture - Winter 2026</td><td>$day</td><td>$date</td>" +
        "<td>9:00:00 AM</td><td>11:00:00 AM</td><td>H1</td><td>5</td><td>Final</td></tr>"

    @Test
    fun `an ambiguous dotnet exam date is month first, and the weekday settles a plain one`() {
        listOf(
            examSeatRow("Thursday", "11/12/2026 12:00:00 AM") to LocalDate.of(2026, 11, 12),
            examSeatRow("Friday", "1/2/2026 12:00:00 AM") to LocalDate.of(2026, 1, 2),
            // Day first would be Friday 11 December; the row says Thursday.
            examSeatRow("Thursday", "11/12/2026") to LocalDate.of(2026, 11, 12),
            // Day first, and the weekday agrees.
            examSeatRow("Saturday", "5/12/2026") to LocalDate.of(2026, 12, 5),
        ).forEach { (row, expected) ->
            val exam = ExamsParser.parse("<html><body><table>$examSeatHeader$row</table></body></html>", base).single()
            assertWithMessage(row).that(exam.date).isEqualTo(expected)
            assertWithMessage(row).that(exam.start).isEqualTo(LocalTime.of(9, 0))
        }
    }

    @Test
    fun `exam times in a combined date and time column`() {
        listOf(
            "Date/Time" to "28/11/2026 9:00 AM - 11:00 AM",
            "Exam Date &amp; Time" to "Sat 28/11/2026 09:00-11:00",
        ).forEach { (header, value) ->
            val html =
                "<html><body><table><tr><th>Course</th><th>$header</th><th>Hall</th><th>Seat</th></tr>" +
                    "<tr><td>CSEN 601 - Computer Architecture</td><td>$value</td><td>H1</td><td>5</td></tr>" +
                    "</table></body></html>"
            val exam = ExamsParser.parse(html, base).single()
            assertWithMessage(value).that(exam.date).isEqualTo(LocalDate.of(2026, 11, 28))
            assertWithMessage(value).that(exam.start).isEqualTo(LocalTime.of(9, 0))
            assertWithMessage(value).that(exam.end).isEqualTo(LocalTime.of(11, 0))
        }
    }

    @Test
    fun `an empty exam seats table isn't filled from an unrelated table after it`() {
        listOf(
            "<table><tr><td>Copyright GIU 2026 - All rights reserved</td></tr></table>",
            "<table><tr><td>Students of CSEN 601 must bring their ID</td><td>Contact IT</td></tr></table>",
        ).forEach { after ->
            val html = "<html><body><table>$examSeatHeader</table>$after</body></html>"
            assertWithMessage(after).that(ExamsParser.parse(html, base)).isEmpty()
        }
    }

    @Test
    fun `grades with course picker`() {
        val page = GradesParser.parse(fixture("grades"), base)
        assertThat(
            page.picker!!.options.map {
                it.second
            },
        ).containsExactly("CSEN601 Computer Architecture", "MATH501 Discrete Math")
        assertThat(page.picker?.selected).isEqualTo("11")
        assertThat(page.items.map { it.name }).contains("Quiz · Quiz 1")
        assertThat(page.items.first { it.name.endsWith("Quiz 1") }.score).isEqualTo("8.5")
        assertThat(page.items.first { it.name.endsWith("Quiz 1") }.outOf).isEqualTo("10")
    }

    @Test
    fun `ungraded items are listed, and a decimal comma is read`() {
        val html =
            "<html><body><table><tr><th>Quiz/Assignment</th><th>Element Name</th><th>Grade</th></tr>" +
                "<tr><td>Quiz</td><td>Quiz 1</td><td>8,5 / 10</td></tr>" +
                "<tr><td>Quiz</td><td>Quiz 2</td><td></td></tr>" +
                "<tr><td>Quiz</td><td></td><td></td></tr>" +
                "<tr><td colspan=\"3\">1 2 3</td></tr></table></body></html>"
        assertThat(GradesParser.parse(html, base).items.map { Triple(it.name, it.score, it.outOf) })
            .containsExactly(Triple("Quiz · Quiz 1", "8.5", "10"), Triple("Quiz · Quiz 2", "", ""))
            .inOrder()
    }

    @Test
    fun `midterm results are read apart from the course's grades`() {
        val html =
            "<html><body>" +
                "<table><tr><td><b>Quiz/Assignment</b></td><td><b>Element Name</b></td><td><b>Grade</b></td></tr>" +
                "<tr><td>Quiz</td><td>Quiz 1</td><td>8.5 / 10</td></tr></table>" +
                "<h4>Mid-Term Results</h4>" +
                "<table id=\"ContentPlaceHolder1_midDg\"><tr><td><b>Course</b></td><td><b>Percentage</b></td></tr>" +
                "<tr><td>GIU-Cairo.Informatics and Computer Science 1st - CSEN103 Digital Logic Design</td>" +
                "<td>82.5</td></tr>" +
                "<tr><td>MATH109 Mathematics I</td><td>67,25 %</td></tr>" +
                "<tr><td>PHYS101 Physics</td><td>Absent</td></tr></table>" +
                "</body></html>"
        val page = GradesParser.parse(html, base)
        assertThat(page.items.map { it.name }).containsExactly("Quiz · Quiz 1")
        assertThat(page.midterms!!.map { Triple(it.courseCode, it.courseName, it.percentage) })
            .containsExactly(
                Triple("CSEN103", "Digital Logic Design", "82.5"),
                Triple("MATH109", "Mathematics I", "67.25"),
                Triple("PHYS101", "Physics", "Absent"),
            ).inOrder()
        // A page without the table says nothing about midterms (null), so the cached results are kept.
        assertThat(GradesParser.parse(fixture("grades"), base).midterms).isNull()
    }

    @Test
    fun `attendance`() {
        val page = AttendanceParser.parse(fixture("attendance"), base)
        assertThat(page.warningLevel).isEqualTo("First warning")
        assertThat(page.sessions.map { it.status })
            .containsExactly(AttendanceStatus.ATTENDED, AttendanceStatus.ABSENT, AttendanceStatus.EXCUSED)
            .inOrder()
    }

    @Test
    fun `a negated attendance status is an absence`() {
        listOf("Not attended", "Unexcused", "Absent (unexcused)", "Excuse not accepted", "Not present").forEach {
            assertWithMessage(it).that(AttendanceParser.status(it)).isEqualTo(AttendanceStatus.ABSENT)
        }
        assertThat(AttendanceParser.status("Absent (Excused)")).isEqualTo(AttendanceStatus.EXCUSED)
        assertThat(AttendanceParser.status("Excuse accepted")).isEqualTo(AttendanceStatus.EXCUSED)
        assertThat(AttendanceParser.status("Attended")).isEqualTo(AttendanceStatus.ATTENDED)
    }

    @Test
    fun `transcript`() {
        val t = TranscriptParser.parse(fixture("transcript"), base)
        assertThat(t.semesters.map { it.title }).containsExactly("Winter 2024", "Spring 2025").inOrder()
        assertThat(t.semesters[0].semesterGpa).isEqualTo("1.7")
        // Only the cumulative GPA follows the last semester, and it isn't that semester's.
        assertThat(t.semesters[1].semesterGpa).isEmpty()
        assertThat(t.semesters[0].courses[0].creditHours).isEqualTo("6")
        assertThat(t.cumulativeGpa).isEqualTo("1.85")
    }

    @Test
    fun `financials`() {
        val f = FinancialsParser.parse(fixture("financials"), base)
        assertThat(f.items).hasSize(2)
        assertThat(f.items[0].dueDate).isEqualTo(LocalDate.of(2025, 2, 1))
        assertThat(f.balance).contains("12,500.00")
    }

    @Test
    fun `notifications get stable ids`() {
        val a = NotificationsParser.parse(fixture("notifications"), base)
        val b = NotificationsParser.parse(fixture("notifications"), base)
        assertThat(a).hasSize(2)
        assertThat(a.map { it.id }).isEqualTo(b.map { it.id })
        assertThat(a[0].body).contains("Room C5.205")
    }

    @Test
    fun `notices that differ only in their text are all kept`() {
        fun parse(vararg bodies: String): List<PortalNotification> {
            val rows = bodies.joinToString("") { "<tr><td>Quiz</td><td>Dr. A</td><td>5/9/2025</td><td>$it</td></tr>" }
            val head = "<tr><th>Title</th><th>Staff</th><th>Date</th><th>Body</th></tr>"
            return NotificationsParser.parse("<html><body><table>$head$rows</table></body></html>", base)
        }
        val alone = parse("Moved to H1").single()
        val both = parse("Moved to H2", "Moved to H1", "Moved to H1")
        assertThat(both.map { it.body }).containsExactly("Moved to H2", "Moved to H1").inOrder()
        assertThat(both[1].id).isEqualTo(alone.id)
        assertThat(both[0].id).isNotEqualTo(alone.id)
    }

    @Test
    fun `a course and a staff member with the same option value are both listed`() {
        val html =
            "<html><body><form action=\"E.aspx\"><input type=\"hidden\" name=\"__VIEWSTATE\" value=\"x\">" +
                "<select name=\"course\"><option value=\"11\">CSEN601</option></select>" +
                "<select name=\"staff\"><option value=\"11\">Dr. A</option></select></form></body></html>"
        val targets = EvaluationParser.parse(html, base + "E.aspx")
        assertThat(targets.map { it.courseName + it.staffName }).containsExactly("CSEN601", "Dr. A").inOrder()
        assertThat(targets.map { it.id }.toSet()).hasSize(2)
    }

    @Test
    fun `unknown layouts give empty results, not crashes`() {
        val html =
            "<html><body><span id=\"ContentPlaceHolderright_ContentPlaceHoldercontent_LabelFullName\">x</span>" +
                "<p>Nothing here</p></body></html>"
        assertThat(ScheduleParser.parse(html, base)).isEmpty()
        assertThat(ExamsParser.parse(html, base)).isEmpty()
        assertThat(GradesParser.parse(html, base).items).isEmpty()
        assertThat(TranscriptParser.parse(html, base).semesters).isEmpty()
    }

    @Test
    fun `a page that lists nothing is told from one that isn't the section's`() {
        fun doc(html: String) = Pages.parse(html, base)
        val maintenance = doc("<html><body><h1>Under maintenance</h1><table><tr><td>Sorry</td></tr></table>")
        assertThat(ScheduleParser.recognises(maintenance)).isFalse()
        assertThat(ExamsParser.recognises(maintenance)).isFalse()
        assertThat(GradesParser.recognises(maintenance)).isFalse()
        assertThat(AttendanceParser.recognises(maintenance)).isFalse()
        assertThat(Pages.hasUser(maintenance)).isFalse()

        assertThat(ScheduleParser.recognises(doc(fixture("schedule")))).isTrue()
        assertThat(ExamsParser.recognises(doc("<html><body><table>$examSeatHeader</table></body></html>"))).isTrue()
        assertThat(GradesParser.recognises(doc(fixture("grades")))).isTrue()
        assertThat(AttendanceParser.recognises(doc(fixture("attendance")))).isTrue()
        assertThat(Pages.hasUser(doc(fixture("financials")))).isTrue()
    }

    @Test
    fun `sign-in page is an error everywhere`() {
        val html = "<html><head><title>GIU - Please sign in again</title></head></html>"
        assertThrows<SignedOutException> { ScheduleParser.parse(html, base) }
        assertThrows<SignedOutException> { PortalMenuParser.parse(html, base) }
    }

    @Test
    fun `dates in several formats`() {
        listOf("14/6/2025", "2025-06-14", "Saturday - 14 June 2025", "June 14, 2025", "14 Jun 2025").forEach {
            assertThat(PortalDates.date(it)).isEqualTo(LocalDate.of(2025, 6, 14))
        }
        assertThat(PortalDates.date("not a date")).isNull()
        // An hour after a date without a year isn't its year.
        assertThat(PortalDates.date("25 Nov 14:00")).isNull()
        assertThat(PortalDates.date("25 Nov 10 AM")).isNull()
        assertThat(PortalDates.date("25-Nov-26 14:00")).isEqualTo(LocalDate.of(2026, 11, 25))
        assertThat(PortalDates.times("9:00 AM - 1:30 PM")).containsExactly(LocalTime.of(9, 0), LocalTime.of(13, 30))
    }

    @Test
    fun `course labels`() {
        assertThat(splitCourse("CSEN 601 - Computer Architecture")).isEqualTo("CSEN601" to "Computer Architecture")
        assertThat(splitCourse("Elective")).isEqualTo("" to "Elective")
    }
}
