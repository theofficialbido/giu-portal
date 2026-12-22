package app.giuportal.parser.cms

import app.giuportal.model.CmsCourse
import app.giuportal.model.CmsCourseContent
import app.giuportal.model.CmsHome
import app.giuportal.model.CmsItem
import app.giuportal.model.CmsItemKind
import app.giuportal.model.CmsSemester
import app.giuportal.model.CmsWeek
import app.giuportal.model.SeasonType
import app.giuportal.parser.Hosts
import app.giuportal.parser.Ids
import app.giuportal.parser.Pages
import app.giuportal.parser.Untrusted
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode

// Jsoup parsers over the static CMS HTML. Selectors follow the site's own markup; validation and length caps are ours.

private const val MAX_SEMESTERS = 60
private const val MAX_COURSES = 40
private const val MAX_WEEKS = 40
private const val MAX_ITEMS_PER_WEEK = 200
private const val MAX_CODE = 30
private const val MAX_TAG = 60

private val COURSE_CODE = Regex("""\(\|([^|]{1,30})\|\)""")
private val CODE_PREFIX = Regex("""\(\|[^|]+\|\)\s*""")
private val TRAILING_ID = Regex("""\s*\(\d+\)\s*$""")

/** "(|DMET602|) Network & Media lab (403)" → ("DMET602", "Network & Media lab"). */
internal fun splitCourseLabel(label: String): Pair<String, String> {
    val match = COURSE_CODE.find(label)
    val code =
        match
            ?.groupValues
            ?.get(1)
            ?.trim()
            .orEmpty()
    val name =
        (if (match != null) label.replaceFirst(CODE_PREFIX, "") else label)
            .replace(TRAILING_ID, "")
    return Untrusted.text(code, MAX_CODE) to Untrusted.text(name, Untrusted.SHORT)
}

/** ViewAllCourseStn.aspx: every semester the student was registered in, with its courses. */
object CmsSemestersParser {
    private val SEASON = Regex("""Season\s*:\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val TITLE = Regex("""Title\s*:\s*([^,\n\r]+)""", RegexOption.IGNORE_CASE)

    fun parse(
        html: String,
        url: String,
    ): List<CmsSemester> {
        val doc = Pages.parse(html, url)
        Pages.requireSignedIn(doc)
        // Headers and tables in page order. A semester without courses has no table, so they aren't paired by position:
        // a row's sid names its semester, and a table without one belongs to the header above it.
        val elements = doc.select(".menu-header-title, table[id*=GridView1]").toList()
        val bySeason = elements.filter(::isTable).mapNotNull { t -> tableSeason(t)?.let { it to t } }.toMap()
        val semesters = mutableListOf<CmsSemester>()
        for (titleElement in elements.filterNot(::isTable)) {
            if (semesters.size >= MAX_SEMESTERS) break
            val text = titleElement.text()
            val seasonId = Untrusted.id(SEASON.find(text)?.groupValues?.get(1))
            val title = Untrusted.text(TITLE.find(text)?.groupValues?.get(1), Untrusted.SHORT)
            // Headers that don't parse are not semesters.
            if (seasonId.isEmpty() || title.length < 3) continue
            val table =
                bySeason[seasonId]
                    ?: elements
                        .drop(elements.indexOf(titleElement) + 1)
                        .takeWhile { isTable(it) || !SEASON.containsMatchIn(it.text()) }
                        .firstOrNull { isTable(it) && tableSeason(it) == null }
            val courses = table?.let { courseRows(it, seasonIdFallback = seasonId) }.orEmpty()
            semesters += CmsSemester(seasonId, seasonType(title), title, courses)
        }
        return semesters
    }

    /** Whether this is the page with the semesters: anything else (a maintenance notice) also parses to none. */
    fun recognises(doc: Document): Boolean = doc.selectFirst(".menu-header-title") != null

    private fun isTable(element: Element) = element.normalName() == "table"

    /** The season id its rows carry in their last (hidden) cell, or null. */
    private fun tableSeason(table: Element): String? =
        table.select("tbody tr").firstNotNullOfOrNull { row ->
            val cells = row.select("> td")
            if (cells.size >= 4) Untrusted.id(cells[cells.size - 1].text()).ifEmpty { null } else null
        }

    private fun courseRows(
        table: Element,
        seasonIdFallback: String,
    ): List<CmsCourse> =
        table
            .select("tbody tr")
            .drop(1)
            .mapNotNull { row ->
                val cells = row.select("> td")
                if (cells.size < 2) return@mapNotNull null
                val (code, name) = splitCourseLabel(cells[1].text())
                // id and sid are the last two (display:none) cells.
                val id = if (cells.size >= 4) Untrusted.id(cells[cells.size - 2].text()) else ""
                val sid = if (cells.size >= 4) Untrusted.id(cells[cells.size - 1].text()) else ""
                if (code.isEmpty() &&
                    name.isEmpty()
                ) {
                    null
                } else {
                    CmsCourse(code, name, id, sid.ifEmpty { seasonIdFallback })
                }
            }.take(MAX_COURSES)

    internal fun seasonType(title: String): SeasonType {
        val t = title.lowercase()
        return when {
            "fall" in t -> SeasonType.FALL
            "winter" in t -> SeasonType.WINTER
            "spring" in t -> SeasonType.SPRING
            "summer" in t -> SeasonType.SUMMER
            else -> SeasonType.UNKNOWN
        }
    }
}

/** HomePageStn.aspx: the active season's courses and the unseen-items count per course. */
object CmsHomeParser {
    private val LEADING_NUMBER = Regex("""^(\d{1,5})""")

    /** Whether this is the home page: anything else (a maintenance notice) also parses to no courses. */
    fun recognises(doc: Document): Boolean =
        listOf(Ids.COURSES, Ids.ACTIVE_SEASON).any { doc.getElementById(it) != null }

    fun parse(
        html: String,
        url: String,
    ): CmsHome {
        val doc = Pages.parse(html, url)
        Pages.requireSignedIn(doc)
        val active = Untrusted.text(doc.getElementById(Ids.ACTIVE_SEASON), Untrusted.SHORT)

        val courses =
            doc
                .getElementById(Ids.COURSES)
                ?.select("tbody tr")
                ?.drop(1)
                ?.mapNotNull { row ->
                    val cells = row.select("> td")
                    if (cells.size < 2) return@mapNotNull null
                    val (code, name) = splitCourseLabel(cells[1].text())
                    val id = Untrusted.id(cells[cells.size - 2].text())
                    val sid = Untrusted.id(cells[cells.size - 1].text())
                    if (id.isEmpty() || sid.isEmpty()) null else CmsCourse(code, name, id, sid)
                }.orEmpty()
                .take(MAX_COURSES)

        val counts = mutableMapOf<String, Int>()
        doc.getElementById(Ids.UNSEEN)?.select("tr")?.drop(1)?.forEach { row ->
            val cells = row.select("> td")
            if (cells.size < 2) return@forEach
            val label = cells[0].text()
            val key = COURSE_CODE.find(label)?.groupValues?.get(1) ?: label.split('|').first()
            val code = Untrusted.text(key, MAX_CODE)
            val count =
                LEADING_NUMBER
                    .find(cells[1].text().trim())
                    ?.groupValues
                    ?.get(1)
                    ?.toIntOrNull() ?: 0
            if (code.isNotEmpty() && count > 0) counts[code] = count
        }
        return CmsHome(active, courses, counts)
    }
}

/** CourseViewStn.aspx?id=&sid=: the course description and its weekly items. */
object CmsCourseParser {
    // \s does not match U+00A0, which is what "&nbsp;" after </strong> becomes in wholeText.
    private val TAG = Regex("""^[\s\xA0]*\(([^)]{1,60})\)""")
    private val VOD = Regex("^vod$", RegexOption.IGNORE_CASE)

    /** Whether this is a course page: anything else (a maintenance notice) also parses to no items. */
    fun recognises(doc: Document): Boolean =
        doc.getElementById(Ids.COURSE_DESCRIPTION) != null || doc.selectFirst(".weeksdata") != null

    fun parse(
        html: String,
        url: String,
    ): CmsCourseContent {
        val doc = Pages.parse(html, url)
        Pages.requireSignedIn(doc)
        val description = Untrusted.blockText(doc.getElementById(Ids.COURSE_DESCRIPTION))

        val weeks =
            doc
                .select(".weeksdata")
                .asSequence()
                .mapNotNull { week ->
                    val title =
                        Untrusted.text(
                            week.selectFirst("h2.text-big") ?: return@mapNotNull null,
                            Untrusted.SHORT,
                        )
                    val items =
                        week
                            .select(".card.mb-4")
                            .asSequence()
                            .mapNotNull { card -> item(card, doc.location()) }
                            .take(MAX_ITEMS_PER_WEEK)
                            .toList()
                    if (items.isEmpty()) null else CmsWeek(title, items)
                }.take(MAX_WEEKS)
                .toList()

        return CmsCourseContent(description, weeks)
    }

    private fun item(
        card: Element,
        pageUrl: String,
    ): CmsItem? {
        val contentDiv = card.selectFirst("[id^=content]") ?: return null
        val strong = contentDiv.selectFirst("strong")
        val title = Untrusted.text(strong, Untrusted.SHORT)
        if (title.isEmpty()) return null

        // The tag is the "(Lecture Slides)" text right after </strong>.
        val afterStrong = strong?.nextSibling()?.let { (it as? TextNode)?.wholeText }.orEmpty()
        val tag = Untrusted.text(TAG.find(afterStrong)?.groupValues?.get(1), MAX_TAG)

        val download = card.selectFirst("a[download]")
        val contentId =
            Untrusted
                .id(contentDiv.id().removePrefix("content"))
                .ifEmpty { Untrusted.id(download?.attr("data-contentid")) }

        val eye = card.selectFirst(".fa-eye")
        val seen = contentId.isNotEmpty() && eye != null && !eye.attr("style").replace(" ", "").contains("display:none")

        val (kind, link) = link(card, pageUrl, isVod = VOD.matches(tag))
        return CmsItem(contentId, title, tag, kind, link, seen)
    }

    /** Direct file first, then (for VoD) an inline recording link, then the CMS player. */
    private fun link(
        card: Element,
        pageUrl: String,
        isVod: Boolean,
    ): Pair<CmsItemKind, String?> {
        fun resolve(raw: String?): String? =
            Untrusted.url(raw, pageUrl, Hosts.ALLOWED)?.takeUnless { samePage(it, pageUrl) }

        val download = card.selectFirst("a[download]")
        val button = card.selectFirst("input.vodbutton[value=Watch Video]")
        resolve(download?.attr("href"))?.let { return (if (isVod) CmsItemKind.VIDEO_FILE else CmsItemKind.FILE) to it }
        if (!isVod) return CmsItemKind.TEXT to null
        resolve(button?.attr("data-url"))?.let { return CmsItemKind.VIDEO_FILE to it }

        val inline =
            card
                .select("a[href]:not([download]):not(.contentbtn)")
                .filterNot { it.attr("style").replace(" ", "").contains("display:none") }
                .firstNotNullOfOrNull { resolve(it.attr("href")) }
        if (inline != null) return CmsItemKind.LINK to inline

        // Only playable inside CMS's own player (a Dacast iframe opened by jQuery): hand the course page to Custom Tabs.
        return CmsItemKind.VIDEO_PLAYER to Untrusted.url(pageUrl, pageUrl, Hosts.ALLOWED)
    }

    private fun samePage(
        url: String,
        page: String,
    ): Boolean {
        val a = java.net.URI(url)
        val b = java.net.URI(page)
        return a.host == b.host && a.rawPath == b.rawPath && a.rawQuery == b.rawQuery
    }
}
