package app.giuportal.core.data.demo

import app.giuportal.model.AttendanceSession
import app.giuportal.model.AttendanceStatus
import app.giuportal.model.CmsCourse
import app.giuportal.model.CmsCourseContent
import app.giuportal.model.CmsHome
import app.giuportal.model.CmsItem
import app.giuportal.model.CmsItemKind
import app.giuportal.model.CmsSemester
import app.giuportal.model.CmsWeek
import app.giuportal.model.CourseAttendance
import app.giuportal.model.CourseGrades
import app.giuportal.model.EvaluationTarget
import app.giuportal.model.Exam
import app.giuportal.model.FinancialItem
import app.giuportal.model.Financials
import app.giuportal.model.GradeItem
import app.giuportal.model.MidtermResult
import app.giuportal.model.PortalNotification
import app.giuportal.model.ScheduleEdit
import app.giuportal.model.ScheduleMath
import app.giuportal.model.ScheduleSlot
import app.giuportal.model.SeasonType
import app.giuportal.model.SlotType
import app.giuportal.model.Transcript
import app.giuportal.model.TranscriptCourse
import app.giuportal.model.TranscriptSemester
import java.time.DayOfWeek
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.LocalDate
import java.time.LocalTime

/**
 * The demo account: an invented student's semester, built around [today] so it always looks current. Every course,
 * person, room, grade and amount here is made up; nothing comes from GIU or from a real student.
 */
@Suppress("LargeClass", "MagicNumber", "TooManyFunctions")
internal class DemoData(
    private val today: LocalDate,
) {
    private class Course(
        val code: String,
        val name: String,
        val staff: String,
        val cmsId: String,
    ) {
        val cmsCode = code.replace(" ", "")
    }

    private val arch = Course("CSEN 601", "Computer System Architecture", "Dr. Rania Adel", "9101")
    private val os = Course("CSEN 602", "Operating Systems", "Dr. Karim Mansour", "9102")
    private val se = Course("CSEN 603", "Software Engineering", "Dr. Yasmin Farouk", "9103")
    private val db = Course("CSEN 604", "Database Systems II", "Dr. Tarek Hosny", "9104")
    private val net = Course("NETW 601", "Computer Networks", "Dr. Salma Ezzat", "9105")
    private val research = Course("HUMA 601", "Research Methods", "Dr. Nadia Lotfy", "9106")
    private val courses = listOf(arch, os, se, db, net, research)

    // ---------------------------------------------------------------- timetable

    val schedule: List<ScheduleSlot> =
        listOf(
            slot(SATURDAY, 1, arch, SlotType.LECTURE, "H1", "Lecture 14"),
            slot(SATURDAY, 2, os, SlotType.LECTURE, "H2", "Lecture 14"),
            slot(SATURDAY, 3, net, SlotType.TUTORIAL, "C3.105", "T-14"),
            slot(SUNDAY, 1, se, SlotType.LECTURE, "H3", "Lecture 14"),
            slot(SUNDAY, 2, db, SlotType.TUTORIAL, "C4.204", "T-14"),
            slot(SUNDAY, 4, arch, SlotType.LAB, "B2.08", "L-14"),
            slot(MONDAY, 2, os, SlotType.TUTORIAL, "C3.110", "T-14"),
            slot(MONDAY, 3, research, SlotType.LECTURE, "H14", "Lecture 6"),
            slot(MONDAY, 4, net, SlotType.LECTURE, "H2", "Lecture 14"),
            slot(TUESDAY, 1, db, SlotType.LECTURE, "H4", "Lecture 14"),
            slot(TUESDAY, 2, arch, SlotType.TUTORIAL, "C3.201", "T-14"),
            slot(TUESDAY, 3, se, SlotType.TUTORIAL, "C5.101", "T-14"),
            slot(TUESDAY, 5, os, SlotType.LAB, "B3.12", "L-14"),
            slot(WEDNESDAY, 2, net, SlotType.LAB, "B4.05", "L-14"),
            slot(WEDNESDAY, 3, se, SlotType.PROJECT, "C6.110", "P-14"),
            slot(WEDNESDAY, 4, db, SlotType.LAB, "B2.10", "L-14"),
            slot(THURSDAY, 1, research, SlotType.TUTORIAL, "C2.203", "T-14"),
            slot(THURSDAY, 2, arch, SlotType.LECTURE, "H1", "Lecture 14"),
            slot(THURSDAY, 3, os, SlotType.QUIZ, "Exam Hall 2", "Quiz 3"),
        )

    /** Two local edits, as a student would make them: a note on a slot and a study group of their own. */
    val edits: List<ScheduleEdit> =
        listOf(
            ScheduleEdit(TUESDAY, 3, note = "Bring the UML draft"),
            ScheduleEdit(MONDAY, 5, label = "Study group", location = "Library, room 2", type = SlotType.OTHER),
        )

    private fun slot(
        day: DayOfWeek,
        number: Int,
        course: Course,
        type: SlotType,
        room: String,
        group: String,
    ) = ScheduleSlot(day, number, course.code, course.name, type, room, course.staff, group)

    // ---------------------------------------------------------------- exams

    val exams: List<Exam> =
        listOf(
            exam(se, "Midterm", -20, 12, 0, 13, 30, "Exam Hall 3", "A-114"),
            exam(os, "Quiz 3", 3, 10, 15, 11, 0, "Exam Hall 2", "B-017"),
            exam(net, "Final", 9, 8, 30, 10, 30, "Exam Hall 1", "C-042"),
            exam(arch, "Final", 12, 12, 0, 14, 0, "Exam Hall 3", "A-108"),
            exam(db, "Final", 16, 8, 30, 10, 30, "Exam Hall 1", "D-015"),
            exam(research, "Final", 19, 12, 0, 13, 30, "Exam Hall 4", "E-033"),
        )

    @Suppress("LongParameterList")
    private fun exam(
        course: Course,
        type: String,
        inDays: Long,
        startH: Int,
        startM: Int,
        endH: Int,
        endM: Int,
        hall: String,
        seat: String,
    ) = Exam(
        course.code,
        course.name,
        type,
        today.plusDays(inDays),
        LocalTime.of(startH, startM),
        LocalTime.of(endH, endM),
        hall,
        seat,
    )

    // ---------------------------------------------------------------- grades

    val grades: List<CourseGrades> =
        listOf(
            grades(arch, "Quiz 1" to "8.5/10", "Quiz 2" to "9/10", "Assignment 1" to "18/20"),
            grades(os, "Quiz 1" to "7/10", "Quiz 2" to "8/10", "Assignment 1" to "17.5/20"),
            grades(se, "Milestone 1" to "9/10", "Milestone 2" to "8.5/10"),
            grades(db, "Quiz 1" to "10/10", "Assignment 1" to "19/20"),
            grades(net, "Quiz 1" to "6.5/10", "Lab report 1" to "9/10"),
            grades(research, "Proposal" to "17/20", "Literature review" to "8/10"),
        )

    /** The portal lists midterms in a table of their own, as a percentage per course. */
    val midterms: List<MidtermResult> =
        listOf(
            MidtermResult(arch.code, arch.name, "80"),
            MidtermResult(os.code, os.name, "71.67"),
            MidtermResult(se.code, se.name, "86.67"),
            MidtermResult(db.code, db.name, "90"),
            MidtermResult(net.code, net.name, "Absent"),
        )

    private fun grades(
        course: Course,
        vararg items: Pair<String, String>,
    ) = CourseGrades(
        course.code,
        course.name,
        items.map { (name, score) -> GradeItem(name, score.substringBefore('/'), score.substringAfter('/')) },
    )

    // ---------------------------------------------------------------- attendance

    /** Ten weeks of sessions per course; Research Methods has crossed the first warning. */
    val attendance: List<CourseAttendance> =
        listOf(
            attendance(arch, setOf(4)),
            attendance(os, emptySet()),
            attendance(se, setOf(7)),
            attendance(db, emptySet()),
            attendance(net, setOf(2, 6)),
            attendance(research, setOf(1, 3, 5), warning = "1st Warning"),
        )

    private fun attendance(
        course: Course,
        absentWeeks: Set<Int>,
        warning: String = "",
    ): CourseAttendance {
        val first = schedule.first { it.courseCode == course.code }
        val lastDay =
            today.minusDays(1).with(
                java.time.temporal.TemporalAdjusters
                    .previousOrSame(first.day),
            )
        val sessions =
            (WEEKS_OF_ATTENDANCE - 1 downTo 0).map { week ->
                val status = if (week in absentWeeks) AttendanceStatus.ABSENT else AttendanceStatus.ATTENDED
                AttendanceSession(lastDay.minusWeeks(week.toLong()), "Slot ${first.slot}", status)
            }
        return CourseAttendance(
            course.code,
            course.name,
            warning,
            sessions.count { it.status == AttendanceStatus.ABSENT },
            sessions,
        )
    }

    // ---------------------------------------------------------------- transcript

    val transcript: Transcript =
        Transcript(
            semesters =
                listOf(
                    semester(
                        "Winter ${today.year - 1}",
                        "1.54",
                        listOf(
                            TranscriptCourse("CSEN 501", "Data Structures", "A-", "1.3", "6"),
                            TranscriptCourse("CSEN 502", "Theory of Computation", "B+", "1.7", "6"),
                            TranscriptCourse("MATH 501", "Probability and Statistics", "B", "2.0", "4"),
                            TranscriptCourse("DMET 501", "Introduction to Media", "A", "1.0", "4"),
                            TranscriptCourse("HUMA 501", "Communication Skills", "A-", "1.3", "2"),
                        ),
                    ),
                    semester(
                        "Spring ${today.year}",
                        "1.71",
                        listOf(
                            TranscriptCourse("CSEN 503", "Algorithms", "B+", "1.7", "6"),
                            TranscriptCourse("CSEN 504", "Database Systems I", "A-", "1.3", "6"),
                            TranscriptCourse("CSEN 505", "Digital System Design", "B", "2.0", "6"),
                            TranscriptCourse("MATH 502", "Numerical Analysis", "B-", "2.3", "4"),
                            TranscriptCourse("HUMA 502", "Ethics in Computing", "A", "1.0", "2"),
                        ),
                    ),
                ),
            cumulativeGpa = "1.63",
        )

    private fun semester(
        title: String,
        gpa: String,
        list: List<TranscriptCourse>,
    ) = TranscriptSemester(title, list, gpa)

    // ---------------------------------------------------------------- financials, evaluation, notifications

    val financials: Financials =
        Financials(
            items =
                listOf(
                    FinancialItem(
                        "Tuition fees, Winter ${today.year} (second instalment)",
                        "48,500 EGP",
                        today.plusDays(10),
                        "Unpaid",
                    ),
                    FinancialItem(
                        "Tuition fees, Winter ${today.year} (first instalment)",
                        "48,500 EGP",
                        today.minusDays(70),
                        "Paid",
                    ),
                    FinancialItem("Bus subscription, Winter ${today.year}", "6,200 EGP", today.minusDays(60), "Paid"),
                    FinancialItem("Lab materials fee", "750 EGP", today.minusDays(45), "Paid"),
                ),
            balance = "48,500 EGP",
        )

    val evaluations: List<EvaluationTarget> =
        listOf(
            EvaluationTarget("demo-eval-1", "${se.code} ${se.name}", se.staff),
            EvaluationTarget("demo-eval-2", "${net.code} ${net.name}", net.staff),
        )

    val notifications: List<PortalNotification> =
        listOf(
            note(
                1,
                0,
                "Final exam schedule published",
                "The final exam schedule for this semester is now on the portal. Check your halls and seats under " +
                    "Exams, and bring your student ID to every exam.",
                "Examinations Office",
            ),
            note(
                2,
                1,
                "${se.code}: Milestone 3 deadline moved",
                "The deadline for project milestone 3 has moved by one week. Teams present in their usual project slot.",
                se.staff,
            ),
            note(
                3,
                2,
                "Library opening hours during exams",
                "The library stays open until 9 pm on weekdays during the exam period. Group rooms can be booked at the desk.",
                "Library",
            ),
            note(
                4,
                4,
                "Course evaluation is open",
                "Tell us how your courses went this semester. The evaluation is anonymous and closes before the finals.",
                "Quality Assurance",
            ),
            note(
                5,
                8,
                "Bus routes during the exam period",
                "Buses run on the exam timetable from next week. The updated routes are posted at the main gate.",
                "Student Services",
            ),
            note(
                6,
                13,
                "Career fair registration",
                "Registration for the spring career fair is open. Upload your CV before the end of the month.",
                "Career Center",
            ),
        )

    /** Already read in the demo, so the list shows both kinds. */
    val readNotifications: List<String> = listOf("demo-n5", "demo-n6")

    private fun note(
        n: Int,
        daysAgo: Long,
        title: String,
        body: String,
        sender: String,
    ) = PortalNotification("demo-n$n", title, body, today.minusDays(daysAgo), sender)

    // ---------------------------------------------------------------- CMS

    private val season = "demo-w${today.year % 100}"
    private val previousSeason = "demo-s${today.year % 100}"

    private val cmsCourses = courses.map { CmsCourse(it.cmsCode, it.name, it.cmsId, season) }

    val cmsHome: CmsHome =
        CmsHome(
            activeSeasonTitle = "Winter ${today.year}",
            courses = cmsCourses,
            unseenCounts = mapOf(arch.cmsCode to 2, se.cmsCode to 1, net.cmsCode to 2),
        )

    val cmsSemesters: List<CmsSemester> =
        listOf(
            CmsSemester(season, SeasonType.WINTER, "Winter ${today.year}", cmsCourses),
            CmsSemester(
                previousSeason,
                SeasonType.SPRING,
                "Spring ${today.year}",
                listOf(
                    CmsCourse("CSEN503", "Algorithms", "8101", previousSeason),
                    CmsCourse("CSEN504", "Database Systems I", "8102", previousSeason),
                    CmsCourse("CSEN505", "Digital System Design", "8103", previousSeason),
                    CmsCourse("MATH502", "Numerical Analysis", "8104", previousSeason),
                ),
            ),
        )

    /** Course content by CMS course; the newest week first, as CMS lists it. */
    val cmsContent: Map<CmsCourse, CmsCourseContent> =
        cmsCourses.associateWith { course ->
            val source = courses.first { it.cmsId == course.id }
            val unseen = cmsHome.unseenCounts[course.code] ?: 0
            CmsCourseContent(description(source), weeks(source, unseen))
        }

    private fun description(course: Course) =
        when (course) {
            arch -> {
                "Pipelining, caches, memory hierarchies and instruction-level parallelism, " +
                    "with weekly labs on a simulator."
            }

            os -> {
                "Processes, threads, scheduling, synchronisation, memory management and file systems."
            }

            se -> {
                "Requirements, design, testing and teamwork, through a semester-long team project."
            }

            db -> {
                "Query processing and optimisation, transactions, concurrency control and recovery."
            }

            net -> {
                "The internet protocol stack from links to applications, with packet-capture labs."
            }

            else -> {
                "How to plan, carry out and write up a small research project."
            }
        }

    private fun weeks(
        course: Course,
        unseen: Int,
    ): List<CmsWeek> {
        val thisWeek = ScheduleMath.weekStart(today)
        val topics = TOPICS.getValue(course.cmsCode)
        return topics.indices.reversed().map { i ->
            val weekStart = thisWeek.minusWeeks((topics.lastIndex - i).toLong())
            val newest = i == topics.lastIndex
            val items =
                buildList {
                    add(file(course, i, "Lecture ${i + 1}: ${topics[i]}", "Lecture Slides"))
                    if (i % 2 == 1) add(file(course, i, "Tutorial ${i / 2 + 1} sheet", "Tutorial", suffix = "t"))
                    if (i ==
                        2
                    ) {
                        add(text(course, i, "Assignment 1 is out: submit by the end of next week", "Assignment"))
                    }
                    if (i == topics.lastIndex - 1) add(video(course, i, "Lecture ${i + 1} recording"))
                }
            CmsWeek(
                "Week: $weekStart",
                // The newest items are the unseen ones, so the course's badge matches what is marked new.
                items.mapIndexed { n, item -> if (newest && n < unseen) item.copy(seen = false) else item },
            )
        }
    }

    private fun file(
        course: Course,
        week: Int,
        title: String,
        tag: String,
        suffix: String = "s",
    ) = CmsItem(
        id = "demo-${course.cmsId}-$week$suffix",
        title = title,
        tag = tag,
        kind = CmsItemKind.FILE,
        url = "https://cms.giu-uni.de/apps/student/demo/${course.cmsId}-$week$suffix.pdf",
        seen = true,
    )

    private fun text(
        course: Course,
        week: Int,
        title: String,
        tag: String,
    ) = CmsItem("demo-${course.cmsId}-${week}a", title, tag, CmsItemKind.TEXT, null, seen = true)

    private fun video(
        course: Course,
        week: Int,
        title: String,
    ) = CmsItem(
        "demo-${course.cmsId}-${week}v",
        title,
        "VoD",
        CmsItemKind.VIDEO_PLAYER,
        // No link: the demo never opens the real CMS.
        null,
        seen = true,
    )

    private companion object {
        const val WEEKS_OF_ATTENDANCE = 10

        val TOPICS =
            mapOf(
                "CSEN601" to
                    listOf("Instruction sets", "Pipelining", "Hazards", "Caches", "Virtual memory", "Multicore"),
                "CSEN602" to
                    listOf("Processes", "Threads", "Scheduling", "Synchronisation", "Deadlocks", "File systems"),
                "CSEN603" to listOf("Requirements", "UML modelling", "Design patterns", "Testing", "Code review"),
                "CSEN604" to listOf("Query plans", "Join algorithms", "Transactions", "Locking", "Recovery"),
                "NETW601" to listOf("The link layer", "IP addressing", "Routing", "TCP", "Congestion control", "DNS"),
                "HUMA601" to listOf("Research questions", "Literature review", "Methods", "Writing up"),
            )
    }
}
