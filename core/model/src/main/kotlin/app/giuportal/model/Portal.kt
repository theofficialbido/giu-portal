package app.giuportal.model

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

// Portal models: what the app reads from the portal pages (schedule, exams, grades, attendance and so on).

@Serializable
data class ScheduleSlot(
    val day: DayOfWeek,
    /** 1-based slot number within the day. */
    val slot: Int,
    val courseCode: String,
    val courseName: String,
    val type: SlotType,
    val location: String,
    val staff: String,
    val group: String,
)

@Serializable
enum class SlotType { LECTURE, TUTORIAL, LAB, PROJECT, QUIZ, OTHER }

@Serializable
data class Exam(
    val courseCode: String,
    val courseName: String,
    val type: String,
    @Serializable(LocalDateSerializer::class) val date: LocalDate?,
    @Serializable(LocalTimeSerializer::class) val start: LocalTime?,
    @Serializable(LocalTimeSerializer::class) val end: LocalTime?,
    val hall: String,
    val seat: String,
    /** The date as the portal printed it, shown when [date] couldn't be parsed. Defaulted so old caches still decode. */
    val dateText: String = "",
    /** The start and end times as printed, shown when [start] couldn't be parsed. */
    val timeText: String = "",
)

@Serializable
data class CourseGrades(
    val courseCode: String,
    val courseName: String,
    val items: List<GradeItem>,
)

@Serializable
data class GradeItem(
    val name: String,
    /** Kept as shown ("8.5", "Absent", "-") because the portal mixes numbers and words. */
    val score: String,
    val outOf: String,
)

/** One row of the grades page's "Mid-Term Results" table, which lists every course whatever course is picked. */
@Serializable
data class MidtermResult(
    val courseCode: String,
    val courseName: String,
    /** The number without its "%" ("82.5"), or the portal's text when it isn't a number ("Absent"). */
    val percentage: String,
)

@Serializable
data class CourseAttendance(
    val courseCode: String,
    val courseName: String,
    /** The portal's warning level, e.g. "1st Warning", or empty. */
    val warningLevel: String,
    val absences: Int,
    val sessions: List<AttendanceSession>,
)

@Serializable
data class AttendanceSession(
    @Serializable(LocalDateSerializer::class) val date: LocalDate?,
    val slot: String,
    val status: AttendanceStatus,
)

@Serializable
enum class AttendanceStatus { ATTENDED, ABSENT, EXCUSED, UNKNOWN }

@Serializable
data class Transcript(
    val semesters: List<TranscriptSemester>,
    val cumulativeGpa: String,
)

@Serializable
data class TranscriptSemester(
    val title: String,
    val courses: List<TranscriptCourse>,
    val semesterGpa: String,
)

@Serializable
data class TranscriptCourse(
    val code: String,
    val name: String,
    val grade: String,
    val numericGrade: String,
    val creditHours: String,
)

@Serializable
data class Financials(
    val items: List<FinancialItem>,
    val balance: String,
)

@Serializable
data class FinancialItem(
    val description: String,
    val amount: String,
    @Serializable(LocalDateSerializer::class) val dueDate: LocalDate?,
    val status: String,
)

/** A course/staff member waiting for evaluation. The form itself is filled and submitted by the user. */
@Serializable
data class EvaluationTarget(
    val id: String,
    val courseName: String,
    val staffName: String,
)

@Serializable
data class PortalNotification(
    val id: String,
    val title: String,
    val body: String,
    @Serializable(LocalDateSerializer::class) val date: LocalDate?,
    val sender: String,
)
