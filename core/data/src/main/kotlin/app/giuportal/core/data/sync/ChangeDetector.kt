package app.giuportal.core.data.sync

import app.giuportal.core.data.settings.NotificationPrefs
import app.giuportal.model.CmsHome
import app.giuportal.model.CourseAttendance
import app.giuportal.model.CourseGrades
import app.giuportal.model.Exam
import app.giuportal.model.FinancialItem
import app.giuportal.model.Financials
import app.giuportal.model.MidtermResult
import app.giuportal.model.PortalNotification

/** Something worth a notification. Carries names only, never a grade value or an amount. */
sealed interface ChangeEvent {
    data class NewGrade(
        val course: String,
    ) : ChangeEvent

    data class NewExam(
        val course: String,
    ) : ChangeEvent

    data class NewNotification(
        val title: String,
    ) : ChangeEvent

    data class AttendanceWarning(
        val course: String,
        val level: String,
    ) : ChangeEvent

    data class NewCourseContent(
        val course: String,
        val count: Int,
    ) : ChangeEvent

    /** A new payment item (installment, fee). Description only; the amount stays in the app. */
    data class NewPayment(
        val description: String,
    ) : ChangeEvent
}

/** Diffs the previous and the new sync. The first sync (old == null) never notifies. */
object ChangeDetector {
    fun grades(
        old: List<CourseGrades>?,
        new: List<CourseGrades>,
    ): List<ChangeEvent> {
        if (old == null) return emptyList()
        val before =
            old.associate {
                label(it.courseCode, it.courseName) to
                    it.items.map { i -> i.name to i.score }.toSet()
            }
        return new.mapNotNull { course ->
            val key = label(course.courseCode, course.courseName)
            // An item listed before it's graded ("/ 10") has no score yet: nothing to announce.
            val items =
                course.items
                    .filter { it.score.isNotBlank() }
                    .map { it.name to it.score }
                    .toSet()
            if ((items - before[key].orEmpty()).isNotEmpty()) ChangeEvent.NewGrade(key) else null
        }
    }

    /** A midterm result that is new or changed reads as a new grade in that course. */
    fun midterms(
        old: List<MidtermResult>?,
        new: List<MidtermResult>,
    ): List<ChangeEvent> {
        if (old == null) return emptyList()
        val before = old.map { label(it.courseCode, it.courseName) to it.percentage }.toSet()
        return new
            .map { label(it.courseCode, it.courseName) to it.percentage }
            .filter { it !in before }
            .map { ChangeEvent.NewGrade(it.first) }
            .distinct()
    }

    fun exams(
        old: List<Exam>?,
        new: List<Exam>,
    ): List<ChangeEvent> {
        if (old == null || writtenByOldExamParser(old)) return emptyList()
        val before = old.map { examKey(it) }.toSet()
        return new
            .filter {
                examKey(
                    it,
                ) !in before
            }.map { ChangeEvent.NewExam(label(it.courseCode, it.courseName)) }
            .distinct()
    }

    fun notifications(
        old: List<PortalNotification>?,
        new: List<PortalNotification>,
    ): List<ChangeEvent> {
        if (old == null) return emptyList()
        val before = old.map { it.id }.toSet()
        return new.filter { it.id !in before }.map { ChangeEvent.NewNotification(it.title) }
    }

    fun attendance(
        old: List<CourseAttendance>?,
        new: List<CourseAttendance>,
    ): List<ChangeEvent> {
        if (old == null) return emptyList()
        val before = old.associate { label(it.courseCode, it.courseName) to it.warningLevel }
        return new.mapNotNull { c ->
            val key = label(c.courseCode, c.courseName)
            if (c.warningLevel.isNotEmpty() &&
                c.warningLevel != before[key]
            ) {
                ChangeEvent.AttendanceWarning(key, c.warningLevel)
            } else {
                null
            }
        }
    }

    fun cms(
        old: CmsHome?,
        new: CmsHome,
    ): List<ChangeEvent> {
        if (old == null) return emptyList()
        return new.unseenCounts.mapNotNull { (code, count) ->
            val before = old.unseenCounts[code] ?: 0
            if (count > before) ChangeEvent.NewCourseContent(code, count - before) else null
        }
    }

    fun financials(
        old: Financials?,
        new: Financials,
    ): List<ChangeEvent> {
        if (old == null) return emptyList()
        val before = old.items.map { paymentKey(it) }.toSet()
        return new.items
            .filter { paymentKey(it) !in before }
            .map { ChangeEvent.NewPayment(it.description) }
            .distinct()
    }

    /** Whether the user wants a notification for [event] ([NotificationPrefs] categories). */
    fun wanted(
        event: ChangeEvent,
        prefs: NotificationPrefs,
    ): Boolean =
        when (event) {
            is ChangeEvent.NewGrade -> prefs.grades
            is ChangeEvent.NewExam -> prefs.exams
            is ChangeEvent.NewNotification -> prefs.announcements
            is ChangeEvent.AttendanceWarning -> prefs.attendance
            is ChangeEvent.NewCourseContent -> prefs.courseContent
            is ChangeEvent.NewPayment -> prefs.financials
        }

    private fun paymentKey(i: FinancialItem) = listOf(i.description, i.dueDate?.toString()).joinToString("|")

    /** The season the portal appends to a course name ("Computer Architecture - Winter 2026"); not part of the key. */
    private val SEASON =
        Regex("""\s*[-–|,]?\s*\b(?:winter|spring|summer|fall|autumn)\b[\s\-]*\d{2,4}\s*$""", RegexOption.IGNORE_CASE)

    private fun examKey(e: Exam) =
        listOf(e.courseCode, e.courseName.replace(SEASON, "").trim(), e.type, e.date?.toString()).joinToString("|")

    /**
     * A cache from before exams kept their printed date and time ([Exam.dateText], [Exam.timeText], blank on every
     * exam then): that parser kept the season in the name and read some dates the other way round, so its keys don't
     * compare with today's. The first sync after the update only takes the new list as the baseline.
     */
    private fun writtenByOldExamParser(old: List<Exam>) =
        old.all { it.dateText.isEmpty() && it.timeText.isEmpty() } && old.any { it.date != null || it.start != null }

    private fun label(
        code: String,
        name: String,
    ) = listOf(code, name).filter { it.isNotBlank() }.joinToString(" ")
}
