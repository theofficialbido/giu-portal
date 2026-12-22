package app.giuportal.parser.portal

import app.giuportal.parser.Untrusted
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private const val MAX_ROWS = 500

/** How many leading rows [HtmlTables.findLenient] considers as the header (a title row can sit above it). */
private const val HEADER_SEARCH = 3
private const val MAX_COLSPAN = 8

/**
 * A table read by its header texts instead of by position or id, so a column added or moved by GIU's portal doesn't
 * break the parser. Nested tables are excluded from the rows of their parent.
 */
class HtmlTable(
    val element: Element,
    val headers: List<String>,
    val rows: List<List<Element>>,
) {
    /** Index of the header matching the earliest of [keywords] (priority order, case-insensitive), or -1. */
    fun col(vararg keywords: String): Int =
        keywords.firstNotNullOfOrNull { k ->
            headers.indexOfFirst { it.contains(k, ignoreCase = true) }.takeIf { it >= 0 }
        }
            ?: -1

    /**
     * Like [col], but for each keyword a header that *is* the keyword ("Date") beats one that only contains it
     * ("Exam Day" for "day"), and columns in [exclude] (already claimed by another field) are never returned.
     */
    fun bestCol(
        vararg keywords: String,
        exclude: Set<Int> = emptySet(),
    ): Int {
        val free = headers.indices.filter { it !in exclude }
        for (k in keywords) {
            free.firstOrNull { headers[it].trim(' ', ':', '.').equals(k, ignoreCase = true) }?.let { return it }
            free.firstOrNull { headers[it].contains(k, ignoreCase = true) }?.let { return it }
        }
        return -1
    }

    fun cell(
        row: List<Element>,
        index: Int,
        max: Int = Untrusted.MEDIUM,
    ): String = if (index < 0) "" else Untrusted.text(row.getOrNull(index), max)
}

object HtmlTables {
    fun all(doc: Document): List<HtmlTable> = doc.select("table").mapNotNull(::read)

    /** Tables whose headers match every group; a group matches when any of its keywords appears in a header. */
    fun find(
        doc: Document,
        vararg groups: List<String>,
    ): List<HtmlTable> = all(doc).filter { t -> groups.all { group -> t.col(*group.toTypedArray()) >= 0 } }

    fun read(table: Element): HtmlTable? {
        val rows = rowsOf(table)
        if (rows.isEmpty()) return null
        val headerRow = rows.firstOrNull { it.select("> th").isNotEmpty() } ?: rows.first()
        val headers = headerRow.select("> th, > td").map { Untrusted.text(it, Untrusted.SHORT) }
        val body = rows.filter { it !== headerRow }.map { it.select("> td").toList() }.filter { it.isNotEmpty() }
        return HtmlTable(table, headers, body.take(MAX_ROWS))
    }

    /**
     * Like [find], but forgiving, for pages captured before they had any data (exam seats): the header may be any
     * `th` row or one of the first rows (a title row can sit above it), a row holding a nested table is never a header,
     * colspans are expanded so cells line up with their headers, body rows may use `th` cells, and rows that repeat
     * the header are dropped.
     */
    fun findLenient(
        doc: Document,
        vararg groups: List<String>,
    ): List<HtmlTable> =
        doc.select("table").mapNotNull { table ->
            val rows = rowsOf(table)
            val candidates = (rows.filter { it.select("> th").isNotEmpty() } + rows.take(HEADER_SEARCH)).distinct()
            candidates.firstNotNullOfOrNull { headerRow -> lenient(table, rows, headerRow, groups) }
        }

    private fun lenient(
        table: Element,
        rows: List<Element>,
        headerRow: Element,
        groups: Array<out List<String>>,
    ): HtmlTable? {
        if (headerRow.select("table").isNotEmpty()) return null
        val headers = expandedCells(headerRow).map { Untrusted.text(it, Untrusted.SHORT) }
        val probe = HtmlTable(table, headers, emptyList())
        if (!groups.all { g -> probe.col(*g.toTypedArray()) >= 0 }) return null
        val body =
            rows
                .drop(rows.indexOf(headerRow) + 1)
                .map(::expandedCells)
                .filter { cells -> cells.isNotEmpty() && cells.map { Untrusted.text(it, Untrusted.SHORT) } != headers }
        return HtmlTable(table, headers, body.take(MAX_ROWS))
    }

    /** Every row of [table] as cell lists, colspans expanded; for rows held in a table separate from their header. */
    fun bodyRows(table: Element): List<List<Element>> =
        rowsOf(table).map(::expandedCells).filter { it.isNotEmpty() }.take(MAX_ROWS)

    private fun rowsOf(table: Element) = table.select("> tr, > tbody > tr, > thead > tr, > tfoot > tr").toList()

    /** The row's cells, each repeated by its colspan so later cells keep the index of their header. */
    private fun expandedCells(row: Element): List<Element> =
        row.select("> th, > td").flatMap { c ->
            val span =
                c
                    .attr("colspan")
                    .trim()
                    .toIntOrNull()
                    ?.coerceIn(1, MAX_COLSPAN) ?: 1
            List(span) { c }
        }
}

/**
 * Dates and times in the formats the portal is likely to use. Unparseable input gives null, never an exception.
 *
 * Dates are read by shape rather than from a list of formatter patterns: numeric ("25/11/2026", "25/11/26",
 * "2026-11-25", "2026-11-25T00:00:00", "25.11.2026"), day-month ("25-Nov-2026", "25 November 2026", "Saturday - 25 Nov
 * 26") and month-day ("Nov 25 2026", "November 25, 2026"). Every candidate in the text is tried, in order.
 */
object PortalDates {
    private val MONTHS =
        listOf(
            "january",
            "february",
            "march",
            "april",
            "may",
            "june",
            "july",
            "august",
            "september",
            "october",
            "november",
            "december",
        )

    private val NUMERIC = Regex("""(?<![\d/.\-])(\d{1,4})([/.\-])(\d{1,2})\2(\d{1,4})(?![\d/])""")
    private val DAY_MONTH =
        Regex(
            """(?<![\dA-Za-z])(\d{1,2})(?:st|nd|rd|th)?[\s\-/.]*(?:of\s+)?([A-Za-z]{3,9})\.?,?[\s\-/.]*""" +
                // The year isn't the hour of "25 Nov 14:00" or "25 Nov 10 AM".
                """(\d{4}|\d{2})(?!\d|:\d|\s*[AaPp]\.?\s?[Mm]\b)""",
        )
    private val MONTH_DAY =
        Regex("""(?<![A-Za-z])([A-Za-z]{3,9})\.?[\s\-/.]*(\d{1,2})(?:st|nd|rd|th)?,?[\s\-/.]*(\d{4})(?!\d)""")

    /** ASP.NET's default DateTime.ToString() on this (en-US) server: "11/25/2026 12:00:00 AM", month first. */
    private val DOTNET_TIME_AFTER = Regex("""^\s+\d{1,2}:\d{2}:\d{2}\s*[AaPp][Mm]""")

    private val TIME_IN_TEXT =
        Regex("""(?<![\d:])(\d{1,2}):(\d{2})(?::(\d{2}))?(?:\s*([AaPp])\.?\s?[Mm]\b\.?)?(?![\d:])""")
    private val HOUR_ONLY = Regex("""(?<![\d:.])(\d{1,2})\s*([AaPp])\.?\s?[Mm]\b""")

    /** The midnight a DateTime column prints after its date ("11/25/2026 12:00:00 AM", "2026-11-25T00:00:00"). */
    private val MIDNIGHT_AFTER_DATE =
        Regex(
            """(\d{1,4}[/.\-]\d{1,2}[/.\-]\d{1,4})[T\s]+(?:12:00(?::00)?\s*[Aa]\.?\s?[Mm]\.?|0?0:00(?::00)?(?:\.\d+)?)(?![\d:])""",
        )

    /**
     * [monthFirst]: read an ambiguous "10/11/2026" as 11 October (the CMS) instead of 10 November. Portal pages are
     * day first, except a date printed in .NET's default "M/d/yyyy h:mm:ss AM" form, which is month first. Either way
     * a date that only fits the other order ("25/11/2026" month first) is still read.
     */
    fun date(
        text: String,
        monthFirst: Boolean = false,
    ): LocalDate? {
        val candidates =
            (NUMERIC.findAll(text) + DAY_MONTH.findAll(text) + MONTH_DAY.findAll(text)).sortedBy { it.range.first }
        return candidates.firstNotNullOfOrNull { m ->
            val g = m.groupValues
            when {
                m.groups.size == 5 -> numeric(m, text, monthFirst)
                g[1].first().isDigit() -> textual(day = g[1], monthName = g[2], yearText = g[3])
                else -> textual(day = g[2], monthName = g[1], yearText = g[3])
            }
        }
    }

    private fun numeric(
        m: MatchResult,
        text: String,
        monthFirst: Boolean,
    ): LocalDate? {
        val (a, sep, b, c) = m.destructured
        if (a.length == 4) return of(a.toInt(), b.toInt(), c.toInt())
        if (a.length > 2) return null
        val year = year(c) ?: return null
        val dotNet = sep == "/" && DOTNET_TIME_AFTER.containsMatchIn(text.substring(m.range.last + 1))
        val dayFirst = of(year, b.toInt(), a.toInt())
        val monthFirstDate = of(year, a.toInt(), b.toInt())
        return if (monthFirst || dotNet) monthFirstDate ?: dayFirst else dayFirst ?: monthFirstDate
    }

    private fun textual(
        day: String,
        monthName: String,
        yearText: String,
    ): LocalDate? {
        val month = month(monthName) ?: return null
        return of(year(yearText) ?: return null, month, day.toInt())
    }

    private fun month(name: String): Int? {
        val n = name.lowercase()
        if (n.length < 3) return null
        return MONTHS.indexOfFirst { it.startsWith(n) }.takeIf { it >= 0 }?.plus(1)
    }

    private fun year(text: String): Int? =
        when (text.length) {
            4 -> text.toInt()
            2 -> 2000 + text.toInt()
            else -> null
        }

    private fun of(
        year: Int,
        month: Int,
        day: Int,
    ): LocalDate? =
        try {
            LocalDate.of(year, month, day)
        } catch (_: DateTimeException) {
            null
        }

    /** Every clock time in [text], in order: "9:00", "9:00 AM", "9:00:00 AM", "13:30:00", "9am". */
    fun times(text: String): List<LocalTime> {
        val full = TIME_IN_TEXT.findAll(text).toList()
        val hourOnly =
            HOUR_ONLY.findAll(text).filter { h ->
                full.none { it.range.first <= h.range.last && h.range.first <= it.range.last }
            }
        return (full + hourOnly).sortedBy { it.range.first }.mapNotNull { m ->
            val g = m.groupValues
            if (m.groups.size == 5) time(g[1], g[2], g[3], g[4]) else time(g[1], "0", "", g[2])
        }
    }

    private fun time(
        hourText: String,
        minuteText: String,
        secondText: String,
        meridiem: String,
    ): LocalTime? {
        var hour = hourText.toInt()
        val minute = minuteText.toInt()
        val second = secondText.toIntOrNull() ?: 0
        if (meridiem.isNotEmpty()) {
            if (hour !in 1..12) return null
            hour = hour % 12 + if (meridiem.equals("p", ignoreCase = true)) 12 else 0
        }
        if (hour !in 0..23 || minute !in 0..59 || second !in 0..59) return null
        return LocalTime.of(hour, minute, second)
    }

    /** Drops the midnight a DateTime column prints after a date, so it isn't mistaken for a start time. */
    fun stripMidnight(text: String): String = text.replace(MIDNIGHT_AFTER_DATE, "$1")

    val ISO: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
}

private val COURSE_CODE = Regex("""\b([A-Z]{2,5})\s?(\d{3,4}[A-Z]?)\b""")

/** "CSEN 601 - Computer Architecture" → ("CSEN601", "Computer Architecture"). */
fun splitCourse(label: String): Pair<String, String> {
    val match = COURSE_CODE.find(label) ?: return "" to Untrusted.text(label, Untrusted.SHORT)
    val code = match.groupValues[1] + match.groupValues[2]
    // GIU labels put the faculty or season first ("GIU-Cairo.General - AS101 English", "Winter 2026 - AS 101 - English"),
    // so the name is what follows the code; what precedes it is only used when nothing follows.
    val separators = charArrayOf('-', ':', '|', ' ', '(', ')')
    val after = label.substring(match.range.last + 1).trim(*separators)
    val name = after.ifEmpty { label.substring(0, match.range.first).trim(*separators) }
    return code to Untrusted.text(name.ifEmpty { label }, Untrusted.SHORT)
}
