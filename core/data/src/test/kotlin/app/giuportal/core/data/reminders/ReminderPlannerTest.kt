package app.giuportal.core.data.reminders

import app.giuportal.core.data.schedule.ScheduleData
import app.giuportal.core.data.settings.NotificationPrefs
import app.giuportal.model.Exam
import app.giuportal.model.ScheduleEdit
import app.giuportal.model.ScheduleSlot
import app.giuportal.model.SlotTime
import app.giuportal.model.SlotTimings
import app.giuportal.model.SlotType
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

class ReminderPlannerTest {
    private val timings =
        SlotTimings(
            listOf(
                SlotTime(LocalTime.of(8, 30), LocalTime.of(10, 0)),
                SlotTime(LocalTime.of(10, 15), LocalTime.of(11, 45)),
            ),
        )

    // Saturday 18 Oct 2025, 07:00.
    private val now = LocalDateTime.of(2025, 10, 18, 7, 0)
    private val lecture = ScheduleSlot(DayOfWeek.SATURDAY, 1, "MATH301", "Math III", SlotType.LECTURE, "H1", "", "")
    private val lab = ScheduleSlot(DayOfWeek.SATURDAY, 2, "CSEN602", "Networks", SlotType.LAB, "C3.101", "", "")
    private val on = NotificationPrefs(classReminders = true)

    private fun plan(
        schedule: ScheduleData,
        prefs: NotificationPrefs = on,
        exams: List<Exam> = emptyList(),
    ) = ReminderPlanner.plan(schedule, exams, timings, prefs, now, ZoneOffset.UTC)

    private fun at(t: LocalDateTime) = t.toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test
    fun `class reminder fires the chosen minutes before start, with room and time`() {
        val first = plan(ScheduleData(listOf(lecture))).first()
        assertThat(first.at).isEqualTo(at(now.withHour(8).withMinute(15)))
        assertThat(first.title).isEqualTo("Math III in 15 min")
        assertThat(first.text).isEqualTo("H1 · 8:30 AM–10:00 AM")
        assertThat(first.kind).isEqualTo(ReminderKind.CLASS)
    }

    @Test
    fun `covers two weeks and skips the past`() {
        val schedule = ScheduleData(listOf(lecture))
        val later = ReminderPlanner.plan(schedule, emptyList(), timings, on, now.withHour(9), ZoneOffset.UTC)
        // Today's 8:15 reminder is gone; next Saturday remains (the window is today plus 13 days).
        assertThat(later).hasSize(1)
    }

    @Test
    fun `types the user turned off are skipped`() {
        val reminders = plan(ScheduleData(listOf(lecture, lab)), on.copy(labs = false))
        assertThat(reminders.map { it.title }.distinct()).containsExactly("Math III in 15 min")
    }

    @Test
    fun `a quiz you added follows the other classes toggle`() {
        val quiz = ScheduleEdit(DayOfWeek.SATURDAY, 2, label = "Physics quiz", type = SlotType.QUIZ)
        assertThat(plan(ScheduleData(edits = listOf(quiz)))).isNotEmpty()
        assertThat(plan(ScheduleData(edits = listOf(quiz)), on.copy(otherClasses = false))).isEmpty()
    }

    @Test
    fun `edits apply - hidden classes stay silent, notes are included`() {
        val edits =
            listOf(
                ScheduleEdit(DayOfWeek.SATURDAY, 1, hidden = true),
                ScheduleEdit(DayOfWeek.SATURDAY, 2, note = "Quiz 2"),
            )
        val reminders = plan(ScheduleData(listOf(lecture, lab), edits))
        assertThat(reminders.map { it.title }.distinct()).containsExactly("Networks in 15 min")
        assertThat(reminders.first().text).endsWith("Quiz 2")
    }

    @Test
    fun `two classes in one period each keep their reminder`() {
        val other = lecture.copy(courseCode = "PHYS101", courseName = "Physics")
        val reminders = plan(ScheduleData(listOf(lecture, other)))
        assertThat(reminders.map { it.id }.distinct()).hasSize(reminders.size)
    }

    @Test
    fun `no class reminders on a day with an exam`() {
        val exam = Exam("MATH301", "Math III", "Final", now.toLocalDate(), LocalTime.of(9, 0), null, "Hall 3", "12")
        val reminders = plan(ScheduleData(listOf(lecture)), exams = listOf(exam))
        assertThat(reminders.none { it.at < at(now.plusDays(1)) }).isTrue()
    }

    @Test
    fun `exam reminder the evening before, with hall and seat`() {
        val date = LocalDate.of(2025, 10, 22)
        val exam = Exam("MATH301", "Math III", "Final", date, LocalTime.of(9, 0), null, "Hall 3", "12")
        val reminders = plan(ScheduleData(), NotificationPrefs(examReminders = true), listOf(exam))
        val r = reminders.single()
        assertThat(r.at).isEqualTo(at(date.minusDays(1).atTime(18, 0)))
        assertThat(r.title).isEqualTo("Exam tomorrow: Math III")
        assertThat(r.text).isEqualTo("9:00 AM · Hall 3 · seat 12")
    }

    @Test
    fun `a late reminder is still due for 20 minutes`() {
        val minute = 60_000L
        val now = 100 * minute
        val reminders = listOf(79, 81, 100, 101).map { PlannedReminder(it * minute, ReminderKind.CLASS, "$it", "", it) }
        assertThat(reminders.due(now, now).map { it.id }).containsExactly(81, 100).inOrder()
    }

    @Test
    fun `nothing is planned when both kinds are off`() {
        assertThat(plan(ScheduleData(listOf(lecture)), NotificationPrefs())).isEmpty()
    }
}
