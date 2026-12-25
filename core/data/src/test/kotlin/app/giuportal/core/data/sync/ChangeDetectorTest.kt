package app.giuportal.core.data.sync

import app.giuportal.core.data.downloads.FileKind
import app.giuportal.core.data.settings.NotificationPrefs
import app.giuportal.model.CmsHome
import app.giuportal.model.CourseAttendance
import app.giuportal.model.CourseGrades
import app.giuportal.model.Exam
import app.giuportal.model.FinancialItem
import app.giuportal.model.Financials
import app.giuportal.model.GradeItem
import app.giuportal.model.MidtermResult
import app.giuportal.model.PortalNotification
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate

class ChangeDetectorTest {
    private fun grades(vararg items: GradeItem) = listOf(CourseGrades("CSEN601", "Architecture", items.toList()))

    @Test
    fun `first sync never notifies`() {
        assertThat(ChangeDetector.grades(null, grades(GradeItem("Quiz 1", "8", "10")))).isEmpty()
        assertThat(ChangeDetector.cms(null, CmsHome("", emptyList(), mapOf("X" to 3)))).isEmpty()
    }

    @Test
    fun `a new or changed midterm result notifies for that course only`() {
        val old = listOf(MidtermResult("CSEN103", "Logic", "80"), MidtermResult("MATH109", "Maths", "Absent"))
        val new =
            listOf(
                MidtermResult("CSEN103", "Logic", "80"),
                MidtermResult("MATH109", "Maths", "71"),
                MidtermResult("PHYS101", "Physics", "64.5"),
            )
        assertThat(ChangeDetector.midterms(null, new)).isEmpty()
        assertThat(ChangeDetector.midterms(old, new))
            .containsExactly(ChangeEvent.NewGrade("MATH109 Maths"), ChangeEvent.NewGrade("PHYS101 Physics"))
    }

    @Test
    fun `new or changed grade item notifies with the course only`() {
        val old = grades(GradeItem("Quiz 1", "8", "10"))
        val new = grades(GradeItem("Quiz 1", "8", "10"), GradeItem("Quiz 2", "9", "10"))
        val events = ChangeDetector.grades(old, new)
        assertThat(events).containsExactly(ChangeEvent.NewGrade("CSEN601 Architecture"))
        assertThat(events.toString()).doesNotContain("9")
        assertThat(ChangeDetector.grades(new, new)).isEmpty()
    }

    @Test
    fun `an item without a score yet is not a new grade`() {
        val old = grades(GradeItem("Quiz 1", "8", "10"))
        val pending = grades(GradeItem("Quiz 1", "8", "10"), GradeItem("Quiz 2", "", "10"))
        assertThat(ChangeDetector.grades(old, pending)).isEmpty()
        val graded = grades(GradeItem("Quiz 1", "8", "10"), GradeItem("Quiz 2", "9", "10"))
        assertThat(ChangeDetector.grades(pending, graded))
            .containsExactly(ChangeEvent.NewGrade("CSEN601 Architecture"))
    }

    @Test
    fun `new exams, notifications, warnings and CMS content`() {
        val exam = Exam("CSEN601", "Arch", "Final", null, null, null, "", "")
        assertThat(ChangeDetector.exams(emptyList(), listOf(exam))).hasSize(1)
        assertThat(ChangeDetector.exams(listOf(exam), listOf(exam))).isEmpty()

        val n = PortalNotification("a", "Quiz moved", "", null, "")
        assertThat(
            ChangeDetector.notifications(emptyList(), listOf(n)),
        ).containsExactly(ChangeEvent.NewNotification("Quiz moved"))

        val before = CourseAttendance("C", "N", "", 1, emptyList())
        val after = before.copy(warningLevel = "1st Warning")
        assertThat(ChangeDetector.attendance(listOf(before), listOf(after))).hasSize(1)
        assertThat(ChangeDetector.attendance(listOf(after), listOf(after))).isEmpty()

        val home = CmsHome("", emptyList(), mapOf("CSEN601" to 1))
        assertThat(ChangeDetector.cms(home, home.copy(unseenCounts = mapOf("CSEN601" to 3))))
            .containsExactly(ChangeEvent.NewCourseContent("CSEN601", 2))
    }

    @Test
    fun `exams cached by the older parser don't all come back as new`() {
        val date = LocalDate.of(2026, 12, 11)
        // The older parser kept the season and had no printed date or time; the newer one strips it, reads the
        // ambiguous date the other way round and keeps the printed text.
        val old = Exam("CSEN601", "Computer Architecture - Winter 2026", "Final", date, null, null, "H1", "5")
        val new =
            Exam(
                "CSEN601",
                "Computer Architecture",
                "Final",
                LocalDate.of(2026, 11, 12),
                null,
                null,
                "H1",
                "5",
                dateText = "Thursday, 11/12/2026",
            )
        assertThat(ChangeDetector.exams(listOf(old), listOf(new))).isEmpty()

        // Afterwards the season still doesn't count, but a really new exam does.
        assertThat(ChangeDetector.exams(listOf(new), listOf(new.copy(courseName = old.courseName)))).isEmpty()
        val another = new.copy(courseCode = "MATH501", courseName = "Discrete Math")
        assertThat(ChangeDetector.exams(listOf(new), listOf(new, another)))
            .containsExactly(ChangeEvent.NewExam("MATH501 Discrete Math"))
    }

    @Test
    fun `manual refresh is throttled per page`() {
        var now = 0L
        val t = RefreshThrottle(30_000) { now }
        assertThat(t.allow(SyncTarget.GRADES)).isTrue()
        assertThat(t.allow(SyncTarget.GRADES)).isFalse()
        assertThat(t.allow(SyncTarget.EXAMS)).isTrue()
        now = 30_001
        assertThat(t.allow(SyncTarget.GRADES)).isTrue()
    }

    @Test
    fun `file type comes from magic bytes, not the name`() {
        fun b(vararg x: Int) = ByteArray(16).also { arr -> x.forEachIndexed { i, v -> arr[i] = v.toByte() } }
        assertThat(FileKind.detect(b(0x25, 0x50, 0x44, 0x46), "exe")).isEqualTo(FileKind.PDF)
        assertThat(FileKind.detect(b(0x50, 0x4B, 3, 4), "pptx")).isEqualTo(FileKind.PPTX)
        assertThat(FileKind.detect(b(0x4D, 0x5A), "pdf")).isNull() // a Windows executable named .pdf
        assertThat(FileKind.detect("hello world\n".toByteArray(), "txt")).isEqualTo(FileKind.TEXT)
    }

    @Test
    fun `new payment items notify by description only`() {
        val first = FinancialItem("Installment 1", "10,000 EGP", LocalDate.of(2025, 10, 1), "Paid")
        val second = FinancialItem("Installment 2", "10,000 EGP", LocalDate.of(2025, 12, 1), "Open")
        val events = ChangeDetector.financials(Financials(listOf(first), ""), Financials(listOf(first, second), ""))
        assertThat(events).containsExactly(ChangeEvent.NewPayment("Installment 2"))
        assertThat(events.toString()).doesNotContain("EGP")
        assertThat(ChangeDetector.financials(null, Financials(listOf(first), ""))).isEmpty()
    }

    @Test
    fun `categories the user turned off are filtered out`() {
        val prefs = NotificationPrefs(grades = false)
        assertThat(ChangeDetector.wanted(ChangeEvent.NewGrade("X"), prefs)).isFalse()
        assertThat(ChangeDetector.wanted(ChangeEvent.NewExam("X"), prefs)).isTrue()
        assertThat(ChangeDetector.wanted(ChangeEvent.NewPayment("X"), prefs.copy(financials = false))).isFalse()
    }
}
