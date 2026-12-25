package app.giuportal.parser.portal

import app.giuportal.model.AttendanceSession
import app.giuportal.model.AttendanceStatus
import app.giuportal.model.EvaluationTarget
import app.giuportal.model.Exam
import app.giuportal.model.FinancialItem
import app.giuportal.model.Financials
import app.giuportal.model.GradeItem
import app.giuportal.model.MidtermResult
import app.giuportal.model.PortalNotification
import app.giuportal.model.PortalSection
import app.giuportal.model.ScheduleSlot
import app.giuportal.model.SlotTime
import app.giuportal.model.SlotType
import app.giuportal.model.Transcript
import app.giuportal.model.TranscriptCourse
import app.giuportal.model.TranscriptSemester
import app.giuportal.parser.AspNetForm
import app.giuportal.parser.Hosts
import app.giuportal.parser.Pages
import app.giuportal.parser.Untrusted
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.security.MessageDigest
import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.abs

// Portal parsers: they read tables by header keywords rather than fixed selectors. Every one returns empty results
// rather than throwing on a layout it does not recognise; only a sign-in page is an error. `recognises` tells such a page
// (a maintenance notice, a new layout) from one that really lists nothing.

private const val MAX_ITEMS = 300

/** Finds each section's page from the portal's own menu, by link text, so no URL has to be guessed. */
object PortalMenuParser {
    // Order matters: "Transcript" before "Grade", "Exam seats" before generic "Exam".
    private val KEYWORDS: List<Pair<PortalSection, List<String>>> =
        listOf(
            PortalSection.TRANSCRIPT to listOf("transcript"),
            PortalSection.SCHEDULE to listOf("schedule", "timetable"),
            PortalSection.EXAMS to listOf("exam seat", "exam schedule", "exams", "exam"),
            PortalSection.GRADES to listOf("grade", "result", "marks"),
            PortalSection.ATTENDANCE to listOf("attendance", "absence"),
            PortalSection.FINANCIALS to listOf("balance", "financ", "payment", "fees"),
            PortalSection.EVALUATE to listOf("evaluat", "survey"),
            PortalSection.NOTIFICATIONS to listOf("notification", "announcement"),
        )

    fun parse(
        html: String,
        url: String,
    ): Map<PortalSection, String> {
        val doc = Pages.parse(html, url)
        Pages.requireSignedIn(doc)
        val links =
            doc.select("a[href]").mapNotNull { a ->
                val href = Untrusted.url(a.attr("href"), url, Hosts.ALLOWED) ?: return@mapNotNull null
                if (java.net.URI(href).host != Hosts.PORTAL) return@mapNotNull null
                (Untrusted.text(a.text(), Untrusted.SHORT) + " " + href.substringAfterLast('/')).lowercase() to href
            }
        val found = mutableMapOf<PortalSection, String>()
        for ((section, words) in KEYWORDS) {
            val match =
                words.firstNotNullOfOrNull { w ->
                    links.firstOrNull { (text, href) -> w in text && href !in found.values }?.second
                }
            if (match != null) found[section] = match
        }
        return found
    }
}

object ScheduleParser {
    private val DAYS =
        mapOf(
            "sat" to DayOfWeek.SATURDAY,
            "sun" to DayOfWeek.SUNDAY,
            "mon" to DayOfWeek.MONDAY,
            "tue" to DayOfWeek.TUESDAY,
            "wed" to DayOfWeek.WEDNESDAY,
            "thu" to DayOfWeek.THURSDAY,
            "fri" to DayOfWeek.FRIDAY,
        )
    private val SLOT_NUMBER =
        Regex("""(?i)\b(first|second|third|fourth|fifth|sixth|seventh|eighth|[1-8])(st|nd|rd|th)?\b""")
    private val ORDINALS = listOf("first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth")

    // Most specific first: building room codes (C7.203), then halls (H12), then named rooms. "Lab" alone is a type.
    private val LOCATIONS =
        listOf(
            Regex("""\b[A-Z]\d{1,2}\.\d{1,3}\b"""),
            Regex("""\bH\s?\d{1,2}\b"""),
            Regex("""\b(?:Hall|Room)\s?[\w.]+\b"""),
        )
    private val TYPE_WORD = Regex("""(?i)\b(Lecture|Lect|Tutorial|Tut|Lab|Practical|Project)\b""")
    private val GROUP = Regex("""\b(T\d{1,3}|L\d{1,3}|P\d{1,3}|\d{1,2}[A-Z]{2,4}\s?T?\d{1,3})\b""")
    private val MULTI_SPACE = Regex("""\s{2,}""")

    fun parse(
        html: String,
        url: String,
    ): List<ScheduleSlot> = parse(Pages.parse(html, url))

    /** Same, for a page already parsed (sync reads the timings and the slots from one parse). */
    fun parse(doc: Document): List<ScheduleSlot> {
        Pages.requireSignedIn(doc)
        return (
            grid(doc).ifEmpty {
                list(doc)
            }
        ).distinctBy { listOf(it.day, it.slot, it.courseCode, it.courseName, it.group) }.take(MAX_ITEMS)
    }

    fun recognises(doc: Document): Boolean = gridTable(doc) != null || listTable(doc) != null

    private fun gridTable(doc: Document): HtmlTable? =
        HtmlTables.all(doc).firstOrNull { t -> t.rows.count { row -> day(row.firstOrNull()?.text()) != null } >= 2 }

    private fun listTable(doc: Document): HtmlTable? =
        HtmlTables
            .find(doc, listOf("day"), listOf("slot", "time", "period"), listOf("course", "subject"))
            .firstOrNull()

    /** Rows are days, columns are slots (the usual timetable view). */
    private fun grid(doc: Document): List<ScheduleSlot> {
        val table = gridTable(doc) ?: return emptyList()
        val slotColumns = table.headers.mapIndexedNotNull { i, h -> slotNumber(h)?.let { i to it } }.toMap()
        return table.rows.flatMap { row ->
            val day = day(row.firstOrNull()?.text()) ?: return@flatMap emptyList()
            row.drop(1).flatMapIndexed { i, cell ->
                val slot = slotColumns[i + 1] ?: (i + 1)
                giuCell(day, slot, cell).ifEmpty { listOfNotNull(cellSlot(day, slot, cell)) }
            }
        }
    }

    /** One row per session with Day/Slot/Course columns. */
    private fun list(doc: Document): List<ScheduleSlot> {
        val table = listTable(doc) ?: return emptyList()
        val dayCol = table.col("day")
        val slotCol = table.col("slot", "period", "time")
        val courseCol = table.col("course", "subject")
        val typeCol = table.col("type")
        val locCol = table.col("location", "room", "hall", "place")
        val staffCol = table.col("staff", "instructor", "lecturer", "ta")
        val groupCol = table.col("group", "tutorial")
        return table.rows.mapNotNull { row ->
            val day = day(table.cell(row, dayCol)) ?: return@mapNotNull null
            val slot = slotNumber(table.cell(row, slotCol)) ?: return@mapNotNull null
            val (code, name) = splitCourse(table.cell(row, courseCol))
            ScheduleSlot(
                day,
                slot,
                code,
                name,
                type(table.cell(row, typeCol) + " " + table.cell(row, courseCol)),
                table.cell(row, locCol, Untrusted.SHORT),
                table.cell(row, staffCol, Untrusted.SHORT),
                table.cell(row, groupCol, Untrusted.SHORT),
            )
        }
    }

    /**
     * GIU's timetable: each period cell holds a small table with one row per session (two when a slot alternates
     * weekly), cells `name | room | group + type`, e.g. `Physics | I.310 | 1INF T024 Tut`. "Free" cells have none.
     */
    private fun giuCell(
        day: DayOfWeek,
        slot: Int,
        cell: Element,
    ): List<ScheduleSlot> =
        cell.select("table tr").mapNotNull { tr ->
            val tds = tr.select("> td")
            if (tds.size < 3) return@mapNotNull null
            val name = Untrusted.text(tds[0], Untrusted.SHORT)
            if (name.isBlank() || name.equals("free", true)) return@mapNotNull null
            val groupAndType = Untrusted.text(tds[2], Untrusted.SHORT)
            val type = TYPE_WORD.find(groupAndType)
            val group = (type?.let { groupAndType.removeRange(it.range) } ?: groupAndType).trim()
            val (code, courseName) = splitCourse(name)
            ScheduleSlot(day, slot, code, courseName, type(type?.value ?: ""), Untrusted.text(tds[1], 40), "", group)
        }

    /**
     * Period times from the header ("First Period 8:30-10:00"), in column order; empty if none are shown, or if a period
     * between them has no time (dropping it would give every later period the wrong one).
     */
    fun timings(
        html: String,
        url: String,
    ): List<SlotTime> = timings(Pages.parse(html, url))

    fun timings(doc: Document): List<SlotTime> {
        val times =
            gridTable(doc)?.headers.orEmpty().map { h ->
                PortalDates.times(h).takeIf { it.size == 2 }?.let { SlotTime(it[0], it[1]) }
            }
        // The first column is the day's, so it has no time.
        val periods = (if (times.firstOrNull() == null) times.drop(1) else times).dropLastWhile { it == null }
        return if (null in periods) emptyList() else periods.filterNotNull()
    }

    private fun cellSlot(
        day: DayOfWeek,
        slot: Int,
        cell: Element,
    ): ScheduleSlot? {
        val text = Untrusted.text(cell, Untrusted.MEDIUM)
        if (text.isBlank() || text.equals("free", true) || text == "-") return null
        val (code, name) = splitCourse(text)
        val location = LOCATIONS.firstNotNullOfOrNull { it.find(name)?.value }.orEmpty()
        val group = GROUP.find(text)?.value.orEmpty()
        val cleanedName =
            listOf(location, group, "Lecture", "Tutorial", "Lab", "Practical")
                .fold(name) { acc, s -> if (s.isEmpty()) acc else acc.replace(s, "", ignoreCase = true) }
                .replace(MULTI_SPACE, " ")
                .trim()
        return ScheduleSlot(day, slot, code, cleanedName.ifEmpty { name }, type(text), location, "", group)
    }

    internal fun day(text: String?): DayOfWeek? {
        val t = text?.trim()?.lowercase() ?: return null
        if (t.length < 3) return null
        return DAYS[t.take(3)]
    }

    internal fun slotNumber(text: String): Int? {
        val m = SLOT_NUMBER.find(text) ?: return null
        val word = m.groupValues[1].lowercase()
        return word.toIntOrNull() ?: (ORDINALS.indexOf(word) + 1).takeIf { it > 0 }
    }

    /** Word starts, not substrings: "Electronics" is not a lecture, "Institute" a tutorial or "Collaboration" a lab. */
    internal fun type(text: String): SlotType {
        val t = text.lowercase()
        return when {
            LECTURE_WORD.containsMatchIn(t) -> SlotType.LECTURE
            TUTORIAL_WORD.containsMatchIn(t) -> SlotType.TUTORIAL
            LAB_WORD.containsMatchIn(t) -> SlotType.LAB
            PROJECT_WORD.containsMatchIn(t) -> SlotType.PROJECT
            else -> SlotType.OTHER
        }
    }

    private val LECTURE_WORD = Regex("""\blect""")
    private val TUTORIAL_WORD = Regex("""\btut""")
    private val LAB_WORD = Regex("""\b(?:lab|pract)""")
    private val PROJECT_WORD = Regex("""\bproject""")
}

private fun examTables(doc: Document) = HtmlTables.findLenient(doc, listOf("course", "subject"), listOf("date", "day"))

object ExamsParser {
    fun parse(
        html: String,
        url: String,
    ): List<Exam> = parse(Pages.parse(html, url))

    fun recognises(doc: Document): Boolean = examTables(doc).isNotEmpty()

    fun parse(doc: Document): List<Exam> {
        Pages.requireSignedIn(doc)
        // The real page (ViewExamSeat_m) was only ever captured empty: a "Table2" whose header row is td>b cells
        // "Course Name - Season | Exam Day | Date | Start Time | End Time | Hall | Seat | Exam Type". So rows are read
        // defensively: cells are realigned when their count differs from the header's, and the whole row is
        // searched for a date and times when the columns don't give them.
        val tables = examTables(doc)
        return tables
            .flatMap { t ->
                val cols = Columns(t)
                if (t.rows.isNotEmpty()) {
                    t.rows.mapNotNull { row -> exam(t, cols, row, strict = false) }
                } else {
                    // A header with no rows of its own: they may sit in the next table (a repeater under a fixed header).
                    separateRows(doc, t, tables).mapNotNull { row -> exam(t, cols, row, strict = true) }
                }
            }.distinct()
            .take(MAX_ITEMS)
    }

    private const val COURSE_SCORE = 2
    private const val DATE_SCORE = 2
    private val SEASON =
        Regex("""\s*[-–|,]?\s*\b(?:winter|spring|summer|fall|autumn)\b[\s\-]*\d{2,4}\s*$""", RegexOption.IGNORE_CASE)
    private val WEEKDAY =
        Regex(
            """\b(?:sat(?:urday)?|sun(?:day)?|mon(?:day)?|tue(?:s|sday)?|wed(?:nesday)?|thu(?:rs|rsday)?|fri(?:day)?)\b""",
            RegexOption.IGNORE_CASE,
        )
    private val HALL_LABEL =
        Regex("""\b(?:hall|room|venue|location)\s*[:#\-]\s*([^\s,;|]+(?:\s\d+)?)""", RegexOption.IGNORE_CASE)
    private val SEAT_LABEL =
        Regex("""\bseat(?:\s*(?:no\.?|number|#))?\s*[:#\-]?\s*(\d+[A-Za-z]?)\b""", RegexOption.IGNORE_CASE)
    private val NAME_ENDS =
        listOf(
            Regex("""\d{1,4}[/.\-]\d{1,2}"""),
            WEEKDAY,
            Regex("""\d{1,2}:\d{2}"""),
            Regex("""\b(?:hall|seat|room)\b""", RegexOption.IGNORE_CASE),
        )

    /** Which header each field reads. Each column is claimed once, so "Exam Day" can't double as the date or type. */
    private class Columns(
        t: HtmlTable,
    ) {
        private val taken = mutableSetOf<Int>()

        private fun claim(index: Int) = index.also { if (it >= 0) taken += it }

        val course = claim(t.bestCol("course", "subject"))
        val date = claim(t.bestCol("date", exclude = taken).takeIf { it >= 0 } ?: t.bestCol("day", exclude = taken))
        val weekday = claim(t.bestCol("day", exclude = taken))
        val start =
            claim(t.bestCol("start", "from", exclude = taken).takeIf { it >= 0 } ?: t.bestCol("time", exclude = taken))
        val end = claim(t.bestCol("end", "until", "finish", "to", exclude = taken))
        val hall = claim(t.bestCol("hall", "room", "location", "venue", exclude = taken))
        val seat = claim(t.bestCol("seat", exclude = taken))
        val type = claim(t.bestCol("exam type", "type", "kind", "exam", exclude = taken))
    }

    /**
     * Rows of the first table after [t] that is neither inside it, around it, nor a header table itself. Only rows
     * shaped like the header (its cell count, give or take a row number) with a date or time in them count, so a
     * footer or notice table ("Copyright GIU 2026") on an empty page isn't read as exams.
     */
    private fun separateRows(
        doc: Document,
        t: HtmlTable,
        headerTables: List<HtmlTable>,
    ): List<List<Element>> {
        val all = doc.select("table").toList()
        val next =
            all.drop(all.indexOf(t.element) + 1).firstOrNull { other ->
                other !in t.element.parents() && t.element !in other.parents()
            } ?: return emptyList()
        if (headerTables.any { it.element === next }) return emptyList()
        return HtmlTables.bodyRows(next).filter { row ->
            row.size in t.headers.size - 1..t.headers.size + 1 &&
                row.any { c ->
                    val text = Untrusted.text(c)
                    PortalDates.date(text) != null || PortalDates.times(text).isNotEmpty()
                }
        }
    }

    /**
     * [date] or, when the row's weekday says it is the other reading of an ambiguous d/m ("11/12/2026" on a Thursday
     * is 12 November, not 11 December), that one.
     */
    private fun matchWeekday(
        date: LocalDate?,
        weekdayText: String,
    ): LocalDate? {
        if (date == null) return null
        val weekday = WEEKDAY.find(weekdayText)?.value ?: return date
        val day = DayOfWeek.entries.firstOrNull { it.name.startsWith(weekday.take(3).uppercase()) } ?: return date
        if (date.dayOfWeek == day) return date
        val swapped =
            try {
                LocalDate.of(date.year, date.dayOfMonth, date.monthValue)
            } catch (_: DateTimeException) {
                return date
            }
        return if (swapped.dayOfWeek == day) swapped else date
    }

    /** [strict]: rows that aren't known to belong to the header's table need a course code to count. */
    private fun exam(
        t: HtmlTable,
        cols: Columns,
        row: List<Element>,
        strict: Boolean,
    ): Exam? {
        val distinct = row.distinct()
        val rowText = Untrusted.text(distinct.joinToString(" ") { it.text() })
        if (rowText.isBlank()) return null
        if (distinct.size == 1 && t.headers.size > 2) {
            // One cell for the whole exam: a wrapper around a nested table, or plain text.
            val leaves = distinct[0].select("td, th").filter { it.select("table").isEmpty() }
            return if (leaves.size >= t.headers.size - 1) exam(t, cols, leaves, strict) else fromText(rowText, strict)
        }
        val shift = bestShift(t, cols, row)

        fun cell(
            index: Int,
            max: Int = Untrusted.MEDIUM,
        ) = if (index < 0) "" else Untrusted.text(row.getOrNull(index + shift), max)

        var (code, name) = course(cell(cols.course))
        if (code.isEmpty()) {
            row.firstNotNullOfOrNull { c -> course(Untrusted.text(c)).takeIf { it.first.isNotEmpty() } }?.let {
                code = it.first
                if (name.isEmpty()) name = it.second
            }
        }
        if (code.isEmpty() && (strict || name.isEmpty())) return null

        // Dates are read before the midnight is stripped: ".NET's M/d/yyyy 12:00:00 AM" is how month first is told.
        val dateCell = cell(cols.date)
        val dateRaw = PortalDates.stripMidnight(dateCell)
        val weekdayRaw = cell(cols.weekday, Untrusted.SHORT)
        // Every cell but the course and date ones, for a date or times the columns didn't give.
        val othersCells =
            row.indices
                .filter { it - shift != cols.course && it - shift != cols.date }
                .joinToString(" ") { Untrusted.text(row[it]) }
        val others = PortalDates.stripMidnight(othersCells)
        val date =
            matchWeekday(
                PortalDates.date(dateCell) ?: PortalDates.date(weekdayRaw) ?: PortalDates.date(othersCells),
                weekdayRaw,
            )
        val dateText =
            listOf(weekdayRaw.takeUnless { dateRaw.contains(it, ignoreCase = true) }.orEmpty(), dateRaw)
                .filter { it.isNotBlank() }
                .joinToString(", ")

        val startRaw = cell(cols.start)
        val endRaw = cell(cols.end)
        val startTimes = PortalDates.times(startRaw)
        val endTimes = PortalDates.times(endRaw)
        // A combined "Date/Time" column holds the times too; then any other cell.
        val fallback =
            if (startTimes.isEmpty()) PortalDates.times(dateRaw).ifEmpty { PortalDates.times(others) } else emptyList()
        val timeText = listOf(startRaw, endRaw).filter { it.isNotBlank() }.distinct().joinToString(" – ")

        return Exam(
            courseCode = code,
            courseName = name,
            type = cell(cols.type, Untrusted.SHORT),
            date = date,
            start = startTimes.firstOrNull() ?: fallback.getOrNull(0),
            end = endTimes.firstOrNull() ?: startTimes.getOrNull(1) ?: fallback.getOrNull(1),
            hall = cell(cols.hall, Untrusted.SHORT).ifBlank { label(HALL_LABEL, rowText) },
            seat = cell(cols.seat, Untrusted.SHORT).ifBlank { label(SEAT_LABEL, rowText) },
            dateText = Untrusted.text(dateText, Untrusted.SHORT),
            timeText = Untrusted.text(timeText, Untrusted.SHORT),
        )
    }

    /**
     * For a row with more or fewer cells than the header (a leading row number, a cell the header spans), the shift
     * that makes its cells read best as a course, a date, a weekday and times. Ties go to the smallest shift.
     */
    private fun bestShift(
        t: HtmlTable,
        cols: Columns,
        row: List<Element>,
    ): Int {
        val extra = row.size - t.headers.size
        if (extra == 0) return 0
        return (minOf(0, extra)..maxOf(0, extra)).sortedBy { abs(it) }.maxBy { shift ->
            fun cell(index: Int) = if (index < 0) "" else Untrusted.text(row.getOrNull(index + shift))
            var score = 0
            if (splitCourse(cell(cols.course)).first.isNotEmpty()) score += COURSE_SCORE
            if (PortalDates.date(cell(cols.date)) != null) score += DATE_SCORE
            if (PortalDates.times(cell(cols.start)).isNotEmpty()) score++
            if (PortalDates.times(cell(cols.end)).isNotEmpty()) score++
            if (WEEKDAY.matches(cell(cols.weekday))) score++
            score
        }
    }

    /** A row that is a single block of text: read the code, a date, times and labelled hall and seat from it. */
    private fun fromText(
        text: String,
        strict: Boolean,
    ): Exam? {
        val (code, rest) = splitCourse(text)
        if (code.isEmpty()) return null
        val cut = NAME_ENDS.mapNotNull { it.find(rest)?.range?.first }.minOrNull() ?: rest.length
        val name = course(rest.substring(0, cut)).second
        if (strict && name.isEmpty()) return null
        val clean = PortalDates.stripMidnight(text)
        val times = PortalDates.times(clean)
        val date = matchWeekday(PortalDates.date(text), WEEKDAY.find(text)?.value.orEmpty())
        val printed = Untrusted.text(clean, Untrusted.SHORT)
        return Exam(
            courseCode = code,
            courseName = name,
            type = "",
            date = date,
            start = times.getOrNull(0),
            end = times.getOrNull(1),
            hall = label(HALL_LABEL, text),
            seat = label(SEAT_LABEL, text),
            // Without its printed text a list of these looks like one cached before exams kept it, and new ones in it
            // would never be announced. Only shown when the date or time couldn't be read, so not set then.
            dateText = if (date != null) printed else "",
            timeText = if (times.isNotEmpty()) printed else "",
        )
    }

    /** Code and name, without the season the portal appends ("Computer Architecture - Winter 2026"). */
    private fun course(label: String): Pair<String, String> {
        val (code, name) = splitCourse(label)
        return code to name.replace(SEASON, "").trim(' ', '-', '–', '|', ',')
    }

    private fun label(
        pattern: Regex,
        text: String,
    ) = pattern
        .find(text)
        ?.groupValues
        ?.get(1)
        ?.let { Untrusted.text(it, Untrusted.SHORT) }
        .orEmpty()
}

/**
 * Pages that show one course at a time, chosen from a dropdown that posts back (grades, attendance).
 * [options] are the dropdown's (value, label) pairs, so the repository can post back for each course.
 */
data class CoursePicker(
    val selectName: String,
    val options: List<Pair<String, String>>,
    val selected: String?,
)

/** A dropdown, even one without courses: only the page itself has one. */
private fun hasPicker(doc: Document): Boolean = AspNetForm.parse(doc)?.selects?.isNotEmpty() == true

private fun coursePicker(doc: Document): CoursePicker? {
    val form = AspNetForm.parse(doc) ?: return null
    val (name, options) =
        form.selects.entries
            .map {
                it.key to
                    it.value.filter { (v, l) ->
                        v.isNotBlank() && v != "0" && !l.startsWith("choose", true) &&
                            !l.startsWith("select", true)
                    }
            }.maxByOrNull { it.second.size } ?: return null
    if (options.isEmpty()) return null
    val selected = doc.selectFirst("select[name=\"${name.replace("\"", "")}\"] option[selected]")?.attr("value")
    return CoursePicker(name, options.take(40), selected)
}

data class GradesPage(
    val picker: CoursePicker?,
    val items: List<GradeItem>,
    /** The "Mid-Term Results" table (the same on every course's page); null when the page has no such table. */
    val midterms: List<MidtermResult>? = null,
)

object GradesParser {
    /** "8.5 / 10" (or "8,5 / 10"), or "/ 10" while an item isn't graded yet (score stays empty). */
    private val FRACTION = Regex("""^\s*([\d.,]*)\s*/\s*([\d.,]+)\s*$""")
    private val MIDTERM = Regex("""mid[\s\-_]*term""", RegexOption.IGNORE_CASE)
    private val HEADING = Regex("""h[1-6]""")
    private val PERCENT = Regex("""^\s*(\d+(?:[.,]\d+)?)\s*%?\s*$""")

    fun parse(
        html: String,
        url: String,
    ): GradesPage = parse(Pages.parse(html, url))

    fun recognises(doc: Document): Boolean = hasPicker(doc) || gradeTables(doc).isNotEmpty()

    private fun gradeTables(doc: Document) =
        HtmlTables.find(
            doc,
            listOf("element", "quiz", "assignment", "item", "name", "course"),
            listOf("grade", "score", "mark", "percentage"),
        )

    fun parse(doc: Document): GradesPage {
        Pages.requireSignedIn(doc)
        val (midtermTables, tables) = gradeTables(doc).partition(::isMidtermTable)
        val items =
            tables.flatMap { t ->
                val nameCol = t.col("element", "item", "name", "quiz", "assignment", "course")
                val gradeCol = t.col("grade", "score", "mark", "percentage")
                val outOfCol = t.col("out of", "max", "total")
                val kindCol = t.col("quiz/ass", "type", "category")
                t.rows.mapNotNull { row ->
                    val name =
                        listOf(t.cell(row, kindCol, Untrusted.SHORT), t.cell(row, nameCol, Untrusted.SHORT))
                            .filter { it.isNotBlank() }
                            .distinct()
                            .joinToString(" · ")
                    val raw = t.cell(row, gradeCol, Untrusted.SHORT)
                    // No grade in it yet: listed as pending, but only for a full row that names its item (not a pager).
                    val item = t.cell(row, nameCol, Untrusted.SHORT)
                    val nothing = raw.isBlank() && (item.isBlank() || row.size < t.headers.size)
                    if (name.isBlank() || nothing) return@mapNotNull null
                    val frac = FRACTION.find(raw)
                    if (frac != null) {
                        val (score, outOf) = frac.destructured
                        GradeItem(name, score.replace(',', '.'), outOf.replace(',', '.'))
                    } else {
                        GradeItem(name, raw, t.cell(row, outOfCol, Untrusted.SHORT))
                    }
                }
            }
        val midterms =
            midtermTables
                .takeIf { it.isNotEmpty() }
                ?.flatMap { t ->
                    val courseCol = t.col("course", "subject")
                    val percentCol = t.col("percentage", "%", "grade", "mark", "score")
                    t.rows.mapNotNull { row ->
                        val course = t.cell(row, courseCol, Untrusted.SHORT)
                        val raw = t.cell(row, percentCol, Untrusted.SHORT)
                        if (course.isBlank() || raw.isBlank()) return@mapNotNull null
                        val (code, name) = splitCourse(course)
                        val percentage =
                            PERCENT
                                .find(raw)
                                ?.groupValues
                                ?.get(1)
                                ?.replace(',', '.') ?: raw
                        MidtermResult(code, name, percentage)
                    }
                }?.distinct()
                ?.take(MAX_ITEMS)
        return GradesPage(coursePicker(doc), items.distinct().take(MAX_ITEMS), midterms)
    }

    /**
     * The real page puts the midterm table (id `midDg`, under a "Mid-Term Results" heading, columns Course and
     * Percentage) below every course's coursework, so it's told apart rather than read as that course's grades.
     */
    private fun isMidtermTable(t: HtmlTable): Boolean {
        if (t.element.id().contains("midDg", ignoreCase = true)) return true
        val heading =
            generateSequence(t.element.previousElementSibling()) { it.previousElementSibling() }
                .take(2)
                .firstOrNull { it.tagName().matches(HEADING) || it.tagName() == "b" }
        if (heading != null && MIDTERM.containsMatchIn(heading.text())) return true
        return t.headers.any { MIDTERM.containsMatchIn(it) }
    }
}

data class AttendancePage(
    val picker: CoursePicker?,
    val warningLevel: String,
    val sessions: List<AttendanceSession>,
)

object AttendanceParser {
    private val SESSION_TYPE = Regex("""(?i)\b(Lecture|Tutorial|Lab|Practical|Project)\b""")
    private val SLOT = Regex("""(?i)\bSlot\s*(\d{1,2})\b""")
    private val EXCUSE_REFUSED = Regex("""\bun-?excus|\bnot\s+(?:excus|accepted)|\bno\s+excuse|\breject""")
    private val NOT_THERE = Regex("""\bnot\s+(?:attend|present)|\bunattended""")

    /** The legend under GIU's absence report. */
    internal fun levelName(level: String): String =
        when (level.trim()) {
            "", "0" -> ""
            "1" -> "First warning"
            "2" -> "Second warning"
            "3" -> "Course drop (over 25% absence)"
            else -> "Level ${level.trim()}"
        }

    fun parse(
        html: String,
        url: String,
    ): AttendancePage = parse(Pages.parse(html, url))

    fun recognises(doc: Document): Boolean =
        hasPicker(doc) || HtmlTables.find(doc, listOf("attendance", "status", "attended")).isNotEmpty()

    fun parse(doc: Document): AttendancePage {
        Pages.requireSignedIn(doc)
        val picker = coursePicker(doc)
        // Sessions: GIU's DG_StudentCourseAttendance ("RowNumber | Attendance | SessionDsc"), where the description
        // reads "W26 - DE 101 - German 1 - 1INF III DE1 T086 Tutorial @2026.10.17 - Regular - Slot4 - 2h".
        val sessions =
            HtmlTables
                .find(doc, listOf("attendance", "status", "attended"))
                .flatMap { t ->
                    val statusCol = t.col("attendance", "status", "attended")
                    val dateCol = t.col("date", "day")
                    val descCol = t.col("sessiondsc", "session", "slot", "description", "lecture")
                    t.rows.mapNotNull { row ->
                        val status = status(t.cell(row, statusCol, Untrusted.SHORT))
                        val description = t.cell(row, descCol, Untrusted.SHORT)
                        if (status == AttendanceStatus.UNKNOWN && description.isBlank()) return@mapNotNull null
                        val label =
                            listOfNotNull(
                                SESSION_TYPE.find(description)?.value,
                                SLOT
                                    .find(description)
                                    ?.groupValues
                                    ?.get(1)
                                    ?.let { "Slot $it" },
                            ).joinToString(" · ").ifEmpty { description }
                        AttendanceSession(PortalDates.date(t.cell(row, dateCol) + " " + description), label, status)
                    }
                }
        // Warning level: GIU's DG_AbsenceReport ("SettingsTitle | Code | Name | AbsenceLevel") lists every course with a
        // warning; match the selected course by code. Reading the page text instead would match the legend below it.
        val selectedLabel =
            picker
                ?.options
                ?.firstOrNull { it.first == picker.selected }
                ?.second
                .orEmpty()
        val selectedCode = splitCourse(selectedLabel).first
        val level =
            HtmlTables
                .find(doc, listOf("absencelevel", "absence level", "level"), listOf("code"))
                .flatMap { t ->
                    val codeCol = t.col("code")
                    val levelCol = t.col("absencelevel", "absence level", "level")
                    t.rows.map { row ->
                        splitCourse(t.cell(row, codeCol, 30)).first.ifEmpty { t.cell(row, codeCol, 30) } to
                            t.cell(row, levelCol, 10)
                    }
                }.firstOrNull { (code, _) -> code.replace(" ", "").equals(selectedCode, true) }
                ?.second
                .orEmpty()
        return AttendancePage(picker, levelName(level), sessions.take(MAX_ITEMS))
    }

    internal fun status(text: String): AttendanceStatus {
        val t = text.lowercase()
        return when {
            EXCUSE_REFUSED.containsMatchIn(t) -> AttendanceStatus.ABSENT
            "excus" in t || "accepted" in t -> AttendanceStatus.EXCUSED
            "absent" in t || NOT_THERE.containsMatchIn(t) || t == "a" || t == "x" -> AttendanceStatus.ABSENT
            "attend" in t || "present" in t || t == "p" || t == "✓" -> AttendanceStatus.ATTENDED
            else -> AttendanceStatus.UNKNOWN
        }
    }
}

object TranscriptParser {
    private val GPA_VALUE = Regex("""(?i)gpa\s*:?\s*([0-9]+(?:[.,][0-9]+)?)""")
    private val CUMULATIVE = Regex("""(?i)cumulative\s+gpa\s*:?\s*([0-9]+(?:[.,][0-9]+)?)""")
    private val SEASON = Regex("""(?i)(winter|spring|summer|fall|autumn)\s*(?:semester\s*)?\d{4}(?:\s*/\s*\d{2,4})?""")

    fun parse(
        html: String,
        url: String,
    ): Transcript {
        val doc = Pages.parse(html, url)
        Pages.requireSignedIn(doc)
        val semesters =
            HtmlTables
                .find(doc, listOf("course", "subject"), listOf("grade", "numeric"))
                .mapIndexed { index, t ->
                    val courseCol = t.col("course", "subject")
                    val numericCol = t.col("numeric")
                    val gradeCol =
                        t.headers.indexOfFirst {
                            it.contains(
                                "grade",
                                true,
                            ) && !it.contains("numeric", true)
                        }
                    val hoursCol = t.col("hours", "credit", "ects")
                    var gpa = ""
                    val courses =
                        t.rows.mapNotNull { row ->
                            val rowText = row.joinToString(" ") { it.text() }
                            if (GPA_VALUE.containsMatchIn(rowText)) {
                                semesterGpa(rowText)?.let { gpa = it }
                                return@mapNotNull null
                            }
                            val (code, name) = splitCourse(t.cell(row, courseCol))
                            if (code.isEmpty() && name.isEmpty()) return@mapNotNull null
                            TranscriptCourse(
                                code,
                                name,
                                t.cell(row, gradeCol, 10),
                                t.cell(row, numericCol, 10),
                                t.cell(row, hoursCol, 10),
                            )
                        }
                    val title = semesterTitle(t.element) ?: "Semester ${index + 1}"
                    if (gpa.isEmpty()) gpa = semesterGpa(followingText(t.element)).orEmpty()
                    TranscriptSemester(title, courses, gpa)
                }.filter { it.courses.isNotEmpty() }
        val cumulative =
            CUMULATIVE
                .find(
                    Untrusted.text(doc.body().text(), Untrusted.LONG),
                )?.groupValues
                ?.get(1)
                .orEmpty()
        return Transcript(semesters, cumulative)
    }

    /** The GPA in [text] that isn't the cumulative one. */
    private fun semesterGpa(text: String): String? = GPA_VALUE.find(text.replace(CUMULATIVE, " "))?.groupValues?.get(1)

    /** The nearest text before the table that names a season ("Winter 2024"). */
    private fun semesterTitle(table: Element): String? {
        var el: Element? = table
        repeat(6) {
            el = el?.previousElementSibling() ?: el?.parent()
            val text = el?.ownText().orEmpty() + " " + (el?.takeIf { it.tagName() != "table" }?.text()?.take(200) ?: "")
            SEASON.find(text)?.let { return Untrusted.text(it.value, Untrusted.SHORT) }
        }
        return null
    }

    private fun followingText(table: Element): String =
        table
            .nextElementSibling()
            ?.text()
            ?.take(200)
            .orEmpty()
}

object FinancialsParser {
    private val PAYMENT_ORDER = Regex("(?i)(installment|payment)$")

    // A whole word, then a number that starts with a digit: not "Overdue 3 items", not "balance." (a full stop), and
    // not a date ("Due 1/3/2025").
    private val BALANCE =
        Regex(
            """(?i)(?:total\s+)?\b(?:balance|due|outstanding)\s*:?\s*""" +
                """([-+]?\d[\d.,]*+(?!\s*[/\-]\s*\d)\s*(?:EGP|LE|EUR|€)?)""",
        )

    fun parse(
        html: String,
        url: String,
    ): Financials = parse(Pages.parse(html, url))

    fun parse(doc: Document): Financials {
        Pages.requireSignedIn(doc)
        val items =
            HtmlTables
                .find(
                    doc,
                    listOf("description", "item", "fee", "type"),
                    listOf("amount", "value", "balance", "debit", "credit"),
                ).flatMap { t ->
                    val descCol = t.col("description", "item", "fee", "type")
                    val amountCol = t.col("amount", "value", "debit", "balance", "credit")
                    val dueCol = t.col("due", "date", "deadline")
                    val statusCol = t.col("status", "paid", "state")
                    t.rows.mapNotNull { row ->
                        val desc = t.cell(row, descCol, Untrusted.SHORT)
                        val amount = t.cell(row, amountCol, 40)
                        if (desc.isBlank() && amount.isBlank()) return@mapNotNull null
                        FinancialItem(desc, amount, PortalDates.date(t.cell(row, dueCol)), t.cell(row, statusCol, 40))
                    }
                }
        val balance =
            balanceTexts(doc)
                .firstNotNullOfOrNull { BALANCE.find(it) }
                ?.groupValues
                ?.get(1)
                ?.trim()
                .orEmpty()
        // GIU's FinancialRequests page has no amounts table: it lists payment orders to print ("Financial Winter Down
        // payment installment", ...). Those are listed as items so the screen can send the user to the page.
        val orders =
            if (items.isNotEmpty()) {
                emptyList()
            } else {
                doc
                    .select("h4, h5, h6, a, input[type=submit], button")
                    .map { Untrusted.text(it.text().ifBlank { it.attr("value") }, Untrusted.SHORT) }
                    .filter { t -> PAYMENT_ORDER.containsMatchIn(t) }
                    .distinct()
                    .map { FinancialItem(it, "", null, "Payment order") }
            }
        return Financials((items + orders).take(MAX_ITEMS), Untrusted.text(balance, 40))
    }

    /**
     * The page's text outside its data tables, then each table row by itself: read as one text, a "Balance" header is
     * followed by the first row's number.
     */
    private fun balanceTexts(doc: Document): List<String> {
        val outside = doc.body().clone()
        outside.select(DATA_TABLE).remove()
        val rows = doc.select(DATA_TABLE).flatMap { it.select("tr") }
        return (listOf(outside) + rows).map { Untrusted.text(it, Untrusted.LONG) }
    }

    /** A table with no table inside it; the others only lay the page out. */
    private const val DATA_TABLE = "table:not(:has(table))"
}

object EvaluationParser {
    /** What needs evaluating. Filling the form is always left to the user (in the browser). */
    fun parse(
        html: String,
        url: String,
    ): List<EvaluationTarget> = parse(Pages.parse(html, url))

    fun parse(doc: Document): List<EvaluationTarget> {
        Pages.requireSignedIn(doc)
        val fromSelects =
            AspNetForm
                .parse(doc)
                ?.selects
                ?.flatMap { (name, options) ->
                    options
                        .filter { (v, l) ->
                            v.isNotBlank() && v != "0" && !l.startsWith("choose", true) &&
                                !l.startsWith("select", true)
                        }.map { (v, l) ->
                            val staff =
                                name.contains("staff", true) || name.contains("instructor", true)
                            EvaluationTarget(
                                Untrusted.id(v).ifEmpty { hash(l) },
                                if (staff) "" else l,
                                if (staff) l else "",
                            )
                        }
                }.orEmpty()
        val fromTables =
            HtmlTables.find(doc, listOf("course", "subject")).flatMap { t ->
                val c = t.col("course", "subject")
                val s = t.col("staff", "instructor", "ta", "lecturer")
                t.rows.mapNotNull { row ->
                    val course = t.cell(row, c, Untrusted.SHORT)
                    if (course.isBlank()) {
                        null
                    } else {
                        EvaluationTarget(
                            hash(course + t.cell(row, s)),
                            course,
                            t.cell(row, s, Untrusted.SHORT),
                        )
                    }
                }
            }
        // A course and a staff member can have the same option value: the later one gets an id of its own.
        val all = (fromSelects + fromTables).distinct()
        val firstWithId = all.asReversed().associateBy { it.id }
        return all
            .map { if (firstWithId[it.id] === it) it else it.copy(id = hash(it.id + it.courseName + it.staffName)) }
            .distinctBy { it.id }
            .take(MAX_ITEMS)
    }
}

object NotificationsParser {
    fun parse(
        html: String,
        url: String,
    ): List<PortalNotification> {
        val doc = Pages.parse(html, url)
        Pages.requireSignedIn(doc)
        val fromTables =
            HtmlTables.find(doc, listOf("title", "subject", "notification")).flatMap { t ->
                val title = t.col("title", "subject", "notification")
                val body = t.col("body", "message", "description", "details", "content")
                val date = t.col("date", "time", "posted")
                val sender = t.col("staff", "from", "sender", "by")
                t.rows.mapNotNull { row ->
                    val ti = t.cell(row, title, Untrusted.SHORT)
                    if (ti.isBlank()) return@mapNotNull null
                    val d = t.cell(row, date, 60)
                    val s = t.cell(row, sender, Untrusted.SHORT)
                    PortalNotification(
                        hash(ti + d + s),
                        ti,
                        Untrusted.blockText(row.getOrNull(body), 4_000),
                        PortalDates.date(d, monthFirst = true),
                        s,
                    )
                }
            }
        val fromCards =
            if (fromTables.isNotEmpty()) {
                emptyList()
            } else {
                doc.select(".card, .notification, .panel").mapNotNull { card ->
                    val ti =
                        Untrusted.text(
                            card.selectFirst(".card-title, .panel-heading, h3, h4, h5, strong"),
                            Untrusted.SHORT,
                        )
                    if (ti.isBlank()) return@mapNotNull null
                    val text = Untrusted.blockText(card.selectFirst(".card-text, .panel-body, p") ?: card, 4_000)
                    PortalNotification(
                        hash(ti + text.take(100)),
                        ti,
                        text,
                        PortalDates.date(card.text(), monthFirst = true),
                        "",
                    )
                }
            }
        return (separate(fromTables) + fromCards).distinctBy { it.id }.take(MAX_ITEMS)
    }

    /**
     * The id leaves the body out, so two notices with the same title, date and sender share one. The last (the oldest on
     * a newest-first page) keeps it, as it may be marked read under it; the others add their body to theirs.
     */
    private fun separate(notices: List<PortalNotification>): List<PortalNotification> {
        val all = notices.distinct()
        val lastWithId = all.associateBy { it.id }
        return all.map { if (lastWithId[it.id] === it) it else it.copy(id = hash(it.id + it.body)) }
    }
}

internal fun hash(text: String): String =
    MessageDigest
        .getInstance("SHA-256")
        .digest(text.toByteArray())
        .take(8)
        .joinToString("") { "%02x".format(it) }
