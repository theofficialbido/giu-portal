package app.giuportal.core.data.reminders

import app.giuportal.core.data.schedule.ScheduleData
import app.giuportal.core.data.settings.NotificationPrefs
import app.giuportal.model.Exam
import app.giuportal.model.ScheduleMath
import app.giuportal.model.SlotTimings
import app.giuportal.model.SlotType
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Serializable
enum class ReminderKind { CLASS, EXAM }

/** One notification to post at [at] (epoch milliseconds). [id] is stable, so a replanned reminder replaces itself. */
@Serializable
data class PlannedReminder(
    val at: Long,
    val kind: ReminderKind,
    val title: String,
    val text: String,
    val id: Int,
)

/**
 * Turns the timetable and exams into the reminders for the next [DAYS] days. Pure, so it is unit-tested.
 *
 * - Class reminders: [NotificationPrefs.classMinutesBefore] before each class of an enabled type, with local edits
 *   applied (renamed, hidden, every-other-week). None on a day that has an exam: classes are usually off then.
 * - Exam reminders: [NotificationPrefs.examDaysBefore] days before at 18:00, or at 07:30 on the day when that is 0.
 */
object ReminderPlanner {
    const val DAYS = 14L
    private const val MAX_REMINDERS = 200
    private val EVENING = LocalTime.of(18, 0)
    private val MORNING = LocalTime.of(7, 30)
    private val CLOCK = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

    fun plan(
        schedule: ScheduleData,
        exams: List<Exam>,
        timings: SlotTimings,
        prefs: NotificationPrefs,
        now: LocalDateTime,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<PlannedReminder> {
        val examDays = exams.mapNotNull { it.date }.toSet()
        val classes =
            if (prefs.classReminders) {
                classReminders(schedule, timings, prefs, examDays, now.toLocalDate())
            } else {
                emptyList()
            }
        val examReminders = if (prefs.examReminders) examReminders(exams, prefs.examDaysBefore) else emptyList()
        return (classes + examReminders)
            .filter { it.first.isAfter(now) }
            .sortedBy { it.first }
            .take(MAX_REMINDERS)
            .map { (time, r) -> r.copy(at = time.atZone(zone).toInstant().toEpochMilli()) }
    }

    private fun classReminders(
        schedule: ScheduleData,
        timings: SlotTimings,
        prefs: NotificationPrefs,
        examDays: Set<LocalDate>,
        today: LocalDate,
    ): List<Pair<LocalDateTime, PlannedReminder>> {
        val minutes = prefs.classMinutesBefore.coerceIn(0, MAX_MINUTES).toLong()
        return (0 until DAYS).flatMap { offset ->
            val date = today.plusDays(offset)
            if (date in examDays) return@flatMap emptyList()
            val classes = ScheduleMath.onDate(schedule.slots, schedule.edits, date).filter { prefs.wants(it.type) }
            classes
                .mapNotNull { s ->
                    val time = timings.slots.getOrNull(s.slot - 1) ?: return@mapNotNull null
                    val title = if (minutes == 0L) "${s.title} starts now" else "${s.title} in $minutes min"
                    val text =
                        listOfNotNull(
                            s.location.ifBlank { null },
                            "${time.start.format(CLOCK)}–${time.end.format(CLOCK)}",
                            s.note,
                        ).joinToString(" · ")
                    // A period that alternates weekly holds two classes: each needs its own notification.
                    val shared = classes.count { it.slot == s.slot } > 1
                    val id = ("class|$date|${s.slot}" + if (shared) "|${s.title}|${s.subtitle}" else "").hashCode()
                    val at = date.atTime(time.start).minusMinutes(minutes)
                    at to PlannedReminder(0, ReminderKind.CLASS, title, text, id)
                }
        }
    }

    private fun examReminders(
        exams: List<Exam>,
        daysBefore: Int,
    ): List<Pair<LocalDateTime, PlannedReminder>> {
        val days = daysBefore.coerceIn(0, MAX_EXAM_DAYS).toLong()
        return exams.mapNotNull { e ->
            val date = e.date ?: return@mapNotNull null
            val course = e.courseName.ifBlank { e.courseCode }
            val title =
                when (days) {
                    0L -> "Exam today: $course"
                    1L -> "Exam tomorrow: $course"
                    else -> "Exam in $days days: $course"
                }
            val text =
                listOfNotNull(
                    e.start?.format(CLOCK),
                    e.hall.ifBlank { null },
                    e.seat.ifBlank { null }?.let { "seat $it" },
                ).joinToString(" · ")
            val at = date.minusDays(days).atTime(if (days == 0L) MORNING else EVENING)
            val id = "exam|$date|${e.courseCode}|${e.type}".hashCode()
            at to PlannedReminder(0, ReminderKind.EXAM, title, text, id)
        }
    }

    private fun NotificationPrefs.wants(type: SlotType) =
        when (type) {
            SlotType.LECTURE -> lectures
            SlotType.TUTORIAL -> tutorials
            SlotType.LAB -> labs
            SlotType.PROJECT, SlotType.QUIZ, SlotType.OTHER -> otherClasses
        }

    private const val MAX_MINUTES = 120
    private const val MAX_EXAM_DAYS = 7
}
