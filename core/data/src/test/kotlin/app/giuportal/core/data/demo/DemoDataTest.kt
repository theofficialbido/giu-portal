package app.giuportal.core.data.demo

import app.giuportal.model.AttendanceStatus
import app.giuportal.model.ScheduleMath
import app.giuportal.model.SlotTimings
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate

class DemoDataTest {
    private val today = LocalDate.of(2026, 12, 8)
    private val data = DemoData(today)

    @Test
    fun `every teaching day has classes, within the shown periods`() {
        ScheduleMath.WEEK.forEach { day -> assertThat(data.schedule.any { it.day == day }).isTrue() }
        assertThat(data.schedule.all { it.slot in 1..SlotTimings.MAX_SLOT }).isTrue()
        val cells = data.schedule.map { it.day to it.slot }
        assertThat(cells).containsNoDuplicates()
    }

    @Test
    fun `upcoming exams have a date, time, hall and seat`() {
        val upcoming = data.exams.filter { !it.date!!.isBefore(today) }
        assertThat(upcoming.size).isAtLeast(3)
        upcoming.forEach {
            assertThat(it.start).isNotNull()
            assertThat(it.hall).isNotEmpty()
            assertThat(it.seat).isNotEmpty()
        }
    }

    @Test
    fun `attendance lies in the past and one course carries a warning`() {
        data.attendance.forEach { course ->
            assertThat(course.sessions.all { it.date!!.isBefore(today) }).isTrue()
            assertThat(course.absences).isEqualTo(course.sessions.count { it.status == AttendanceStatus.ABSENT })
        }
        assertThat(data.attendance.count { it.warningLevel.isNotEmpty() }).isEqualTo(1)
    }

    @Test
    fun `course badges match the items marked new`() {
        data.cmsContent.forEach { (course, content) ->
            val unseen = content.weeks.sumOf { w -> w.items.count { !it.seen } }
            assertThat(unseen).isEqualTo(data.cmsHome.unseenCounts[course.code] ?: 0)
        }
        assertThat(data.cmsContent.keys.map { it.code }).containsExactlyElementsIn(data.cmsHome.courses.map { it.code })
    }

    @Test
    fun `every id is marked as demo data`() {
        assertThat(data.notifications.all { it.id.startsWith("demo-") }).isTrue()
        assertThat(data.readNotifications.all { id -> data.notifications.any { it.id == id } }).isTrue()
        val items = data.cmsContent.values.flatMap { c -> c.weeks.flatMap { it.items } }
        assertThat(items.all { it.id.startsWith("demo-") }).isTrue()
        assertThat(items.map { it.id }).containsNoDuplicates()
    }
}
