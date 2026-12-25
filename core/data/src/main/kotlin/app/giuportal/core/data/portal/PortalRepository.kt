package app.giuportal.core.data.portal

import app.giuportal.core.data.CmsEndpoints
import app.giuportal.core.data.PortalEndpoints
import app.giuportal.core.data.cache.CacheStore
import app.giuportal.core.data.cache.Cached
import app.giuportal.core.data.settings.SettingsRepository
import app.giuportal.model.CourseAttendance
import app.giuportal.model.CourseGrades
import app.giuportal.model.EvaluationTarget
import app.giuportal.model.Exam
import app.giuportal.model.Financials
import app.giuportal.model.MidtermResult
import app.giuportal.model.PortalNotification
import app.giuportal.model.PortalSection
import app.giuportal.model.ScheduleSlot
import app.giuportal.model.SlotTimings
import app.giuportal.model.Transcript
import app.giuportal.network.PageFetcher
import app.giuportal.network.PageResult
import app.giuportal.parser.AspNetForm
import app.giuportal.parser.Hosts
import app.giuportal.parser.Pages
import app.giuportal.parser.ParseException
import app.giuportal.parser.Untrusted
import app.giuportal.parser.portal.AttendanceParser
import app.giuportal.parser.portal.CoursePicker
import app.giuportal.parser.portal.EvaluationParser
import app.giuportal.parser.portal.ExamsParser
import app.giuportal.parser.portal.FinancialsParser
import app.giuportal.parser.portal.GradesParser
import app.giuportal.parser.portal.NotificationsParser
import app.giuportal.parser.portal.PortalMenuParser
import app.giuportal.parser.portal.ScheduleParser
import app.giuportal.parser.portal.TranscriptParser
import app.giuportal.parser.portal.splitCourse
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.jsoup.nodes.Document
import java.io.IOException
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/** The server answered 401 after a full handshake: the stored credentials no longer work. */
class CredentialsRejectedException : IOException("GIU rejected the stored credentials")

/** The server answered with an error status other than 401. */
class HttpStatusException(
    val code: Int,
) : IOException("HTTP $code")

/** The portal menu has no link for this section. */
class SectionNotFoundException(
    section: PortalSection,
) : IOException("No ${section.name.lowercase()} page in the portal menu")

/** One sync of one section: what was there before and what is there now (for change detection). */
data class SectionSync<T>(
    val old: T?,
    val new: T,
    val changed: Boolean,
)

/** A parsed page, and whether it was the page expected ([value] is also empty when it wasn't). */
internal data class Parsed<T>(
    val value: T,
    val recognised: Boolean = true,
)

/**
 * Refuses to replace cached content with the nothing read from an unrecognised page (a maintenance notice, a new
 * layout): it would blank the section, and the next good sync would then report everything in it as new.
 */
internal fun <T> requireContent(
    old: T?,
    parsed: Parsed<T>,
    isEmpty: (T) -> Boolean,
) {
    val blanks = old != null && !isEmpty(old) && isEmpty(parsed.value)
    if (blanks && !parsed.recognised) throw ParseException("The page wasn't recognised")
}

private const val MAX_COURSES_PER_SYNC = 15
private val MENU_MAX_AGE = Duration.ofDays(7)

/** Longer than one sync of every section takes; short enough that the next refresh reads the home page again. */
private val EMPTY_MENU_RETRY = Duration.ofMinutes(2)
private const val MAX_TRANSCRIPT_YEARS = 6
private val YEAR_MAX_AGE = Duration.ofDays(7)
private val YEAR = Regex("""\d{4}""")

@Singleton
class PortalRepository
    @Inject
    constructor(
        private val fetcher: PageFetcher,
        private val cache: CacheStore,
        private val settings: SettingsRepository,
    ) {
        object Keys {
            const val MENU = "portal:menu"

            fun of(section: PortalSection) = "portal:${section.name}"

            /** Filled from the grades page but shown with the exams. */
            const val MIDTERMS = "portal:MIDTERMS"
        }

        private val menuSerializer = MapSerializer(PortalSection.serializer(), String.serializer())

        /** When the home page last came back without a menu ([System.nanoTime]), or null. */
        @Volatile private var emptyMenuAt: Long? = null

        val scheduleSerializer = ListSerializer(ScheduleSlot.serializer())
        val examsSerializer = ListSerializer(Exam.serializer())
        val gradesSerializer = ListSerializer(CourseGrades.serializer())
        val midtermsSerializer = ListSerializer(MidtermResult.serializer())
        val attendanceSerializer = ListSerializer(CourseAttendance.serializer())
        val evaluateSerializer = ListSerializer(EvaluationTarget.serializer())
        val notificationsSerializer = ListSerializer(PortalNotification.serializer())

        fun schedule(): Flow<Cached<List<ScheduleSlot>>?> =
            cache.observe(Keys.of(PortalSection.SCHEDULE), scheduleSerializer)

        /** When each section was last fetched (null: never), without decoding any payload. */
        fun fetchedAt(): Flow<Map<PortalSection, Instant?>> =
            cache.fetchedAt(PortalSection.entries.map { Keys.of(it) }).map { rows ->
                PortalSection.entries.associateWith { rows[Keys.of(it)] }
            }

        fun exams(): Flow<Cached<List<Exam>>?> = cache.observe(Keys.of(PortalSection.EXAMS), examsSerializer)

        fun grades(): Flow<Cached<List<CourseGrades>>?> = cache.observe(Keys.of(PortalSection.GRADES), gradesSerializer)

        fun midterms(): Flow<Cached<List<MidtermResult>>?> = cache.observe(Keys.MIDTERMS, midtermsSerializer)

        fun attendance(): Flow<Cached<List<CourseAttendance>>?> =
            cache.observe(Keys.of(PortalSection.ATTENDANCE), attendanceSerializer)

        fun transcript(): Flow<Cached<Transcript>?> =
            cache.observe(Keys.of(PortalSection.TRANSCRIPT), Transcript.serializer())

        fun financials(): Flow<Cached<Financials>?> =
            cache.observe(Keys.of(PortalSection.FINANCIALS), Financials.serializer())

        fun evaluations(): Flow<Cached<List<EvaluationTarget>>?> =
            cache.observe(Keys.of(PortalSection.EVALUATE), evaluateSerializer)

        fun notifications(): Flow<Cached<List<PortalNotification>>?> =
            cache.observe(Keys.of(PortalSection.NOTIFICATIONS), notificationsSerializer)

        /** URL of a section's page, for "open in browser" (Evaluate). */
        suspend fun sectionUrl(section: PortalSection): String? = menu()[section]

        suspend fun syncSchedule() =
            store(PortalSection.SCHEDULE, scheduleSerializer, { it.isEmpty() }) { url ->
                val doc = Pages.parse(html(url), url)
                val times = ScheduleParser.timings(doc)
                if (times.isNotEmpty()) {
                    settings.update { s ->
                        val portalTimes = SlotTimings(times)
                        s.copy(
                            portalSlotTimings = portalTimes,
                            slotTimings = if (s.slotTimingsAuto) portalTimes else s.slotTimings,
                        )
                    }
                }
                Parsed(ScheduleParser.parse(doc), ScheduleParser.recognises(doc))
            }

        suspend fun syncExams() =
            store(PortalSection.EXAMS, examsSerializer, { it.isEmpty() }) { url ->
                val doc = Pages.parse(html(url), url)
                Parsed(ExamsParser.parse(doc), ExamsParser.recognises(doc))
            }

        /**
         * The midterm results from the grades page (one GET, no per-course postbacks). Null when the portal menu has no
         * grades page; the cache is left alone when the page has no midterm table, so a changed layout doesn't blank it.
         */
        suspend fun syncMidterms(): SectionSync<List<MidtermResult>>? {
            val url = menu()[PortalSection.GRADES] ?: return null
            val old = cache.get(Keys.MIDTERMS, midtermsSerializer)?.value
            val value = GradesParser.parse(html(url), url).midterms ?: return SectionSync(old, old.orEmpty(), false)
            return SectionSync(old, value, cache.put(Keys.MIDTERMS, midtermsSerializer, value))
        }

        suspend fun syncTranscript() =
            store(PortalSection.TRANSCRIPT, Transcript.serializer(), { it.semesters.isEmpty() }) { url ->
                val value = transcriptByYear(url)
                val old = cache.get(Keys.of(PortalSection.TRANSCRIPT), Transcript.serializer())?.value
                // No year matched or no year page parsed: keep the transcript we have instead of blanking it.
                if (value.semesters.isEmpty() && !old?.semesters.isNullOrEmpty()) {
                    throw ParseException("The transcript page looked empty")
                }
                Parsed(value)
            }

        suspend fun syncFinancials() =
            store(PortalSection.FINANCIALS, Financials.serializer(), { it.items.isEmpty() }) { url ->
                val doc = Pages.parse(html(url), url)
                // Nothing to pay, or nothing to evaluate, may have no table at all: any signed-in page will do.
                Parsed(FinancialsParser.parse(doc), Pages.hasUser(doc))
            }

        suspend fun syncEvaluations() =
            store(PortalSection.EVALUATE, evaluateSerializer, { it.isEmpty() }) { url ->
                val doc = Pages.parse(html(url), url)
                Parsed(EvaluationParser.parse(doc), Pages.hasUser(doc))
            }

        /** GIU's notifications are the CMS's (AllNotification.aspx); the portal menu has none. */
        suspend fun syncNotifications(): SectionSync<List<PortalNotification>> {
            val url = CmsEndpoints.NOTIFICATIONS.toString()
            val value = NotificationsParser.parse(html(url), url)
            val key = Keys.of(PortalSection.NOTIFICATIONS)
            val old = cache.get(key, notificationsSerializer)?.value
            // An unrecognised page parses to an empty list. Keeping the old list avoids replacing it and then reporting
            // every notification as new on the next good sync.
            if (value.isEmpty() && !old.isNullOrEmpty()) throw ParseException("The notifications page looked empty")
            return SectionSync(old, value, cache.put(key, notificationsSerializer, value))
        }

        /**
         * The transcript page shows one study year per postback. Recent years only (a student's own), each from a
         * freshly loaded page: chaining postbacks on this page makes the server answer HTTP 500.
         */
        private suspend fun transcriptByYear(url: String): Transcript {
            val first = html(url)
            val picker = AspNetForm.parse(Pages.parse(first, url))
            val select =
                picker?.selects?.keys?.firstOrNull { it.contains("Yr", ignoreCase = true) || it.contains("year", true) }
                    ?: return TranscriptParser.parse(first, url)
            val thisYear =
                java.time.LocalDate
                    .now()
                    .year
            val years =
                picker.selects.getValue(select).filter { (value, label) ->
                    val start = YEAR.find(label)?.value?.toIntOrNull() ?: return@filter false
                    value.isNotBlank() && start in (thisYear - MAX_TRANSCRIPT_YEARS)..thisYear
                }
            val starts = years.associate { (value, label) -> value to (YEAR.find(label)?.value?.toIntOrNull() ?: 0) }
            val recent =
                starts.values
                    .distinct()
                    .sortedDescending()
                    .take(2)
            // Finished years rarely change (a resit, a late grade): their cached page is reused for a while. The newest
            // two are always read, since last year's grades can still arrive once a new year has started.
            var fresh: String? = first // the page as first loaded; each postback needs an untouched one
            val pages =
                years.mapNotNull { (value, _) ->
                    val key = "${Keys.of(PortalSection.TRANSCRIPT)}:year:$value"
                    val cached = cache.get(key, Transcript.serializer())
                    if (cached != null &&
                        starts[value] !in recent &&
                        Duration.between(cached.fetchedAt, Instant.now()) < YEAR_MAX_AGE
                    ) {
                        return@mapNotNull value to cached.value
                    }
                    val source = fresh ?: html(url)
                    fresh = null
                    val form =
                        AspNetForm.parse(Pages.parse(source, url))
                            ?: return@mapNotNull cached?.let { value to it.value }
                    val page =
                        TranscriptParser.parse(
                            post(form.action, form.postBack(select, overrides = mapOf(select to value))),
                            url,
                        )
                    if (page.semesters.isNotEmpty()) cache.put(key, Transcript.serializer(), page)
                    value to (cached?.value?.takeIf { page.semesters.isEmpty() } ?: page)
                }
            return Transcript(
                semesters = pages.flatMap { it.second.semesters },
                // The newest year's, whichever way round the portal lists them.
                cumulativeGpa =
                    pages
                        .filter { it.second.cumulativeGpa.isNotBlank() }
                        .maxByOrNull { starts[it.first] ?: 0 }
                        ?.second
                        ?.cumulativeGpa
                        .orEmpty(),
            )
        }

        suspend fun syncGrades() =
            store(PortalSection.GRADES, gradesSerializer, { it.isEmpty() }) { url ->
                val courses =
                    perCourse(
                        url,
                        GradesParser::recognises,
                        { doc -> GradesParser.parse(doc).let { it.picker to it } },
                    ) { label, page ->
                        val (code, name) = splitCourse(label)
                        CourseGrades(code, name, page.items)
                    }
                Parsed(courses.value.filter { it.items.isNotEmpty() }, courses.recognised)
            }

        suspend fun syncAttendance() =
            store(PortalSection.ATTENDANCE, attendanceSerializer, { it.isEmpty() }) { url ->
                val courses =
                    perCourse(
                        url,
                        AttendanceParser::recognises,
                        { doc -> AttendanceParser.parse(doc).let { it.picker to it } },
                    ) { label, page ->
                        val (code, name) = splitCourse(label)
                        val absences = page.sessions.count { it.status == app.giuportal.model.AttendanceStatus.ABSENT }
                        CourseAttendance(code, name, page.warningLevel, absences, page.sessions)
                    }
                Parsed(
                    courses.value.filter { it.sessions.isNotEmpty() || it.warningLevel.isNotEmpty() },
                    courses.recognised,
                )
            }

        suspend fun sync(section: PortalSection): SectionSync<*> =
            when (section) {
                PortalSection.SCHEDULE -> syncSchedule()
                PortalSection.EXAMS -> syncExams()
                PortalSection.GRADES -> syncGrades()
                PortalSection.ATTENDANCE -> syncAttendance()
                PortalSection.TRANSCRIPT -> syncTranscript()
                PortalSection.FINANCIALS -> syncFinancials()
                PortalSection.EVALUATE -> syncEvaluations()
                PortalSection.NOTIFICATIONS -> syncNotifications()
            }

        private suspend fun <T> store(
            section: PortalSection,
            serializer: KSerializer<T>,
            isEmpty: (T) -> Boolean,
            load: suspend (url: String) -> Parsed<T>,
        ): SectionSync<T> {
            val url = menu()[section] ?: throw SectionNotFoundException(section)
            val parsed = load(url)
            val key = Keys.of(section)
            val old = cache.get(key, serializer)?.value
            requireContent(old, parsed, isEmpty)
            val changed = cache.put(key, serializer, parsed.value)
            return SectionSync(old, parsed.value, changed)
        }

        /**
         * Pages that show one course at a time from a dropdown: read the selected one, then post back for each other
         * option (sequentially, rate-limited by the client, capped). Each postback uses the latest page's ViewState.
         */
        private suspend fun <P, T> perCourse(
            url: String,
            recognises: (Document) -> Boolean,
            parse: (Document) -> Pair<CoursePicker?, P>,
            build: (String, P) -> T,
        ): Parsed<List<T>> {
            var doc = Pages.parse(html(url), url)
            val (picker, first) = parse(doc)
            if (picker == null) return Parsed(listOf(build("", first)), recognises(doc))
            val results = mutableListOf<T>()
            for ((value, label) in picker.options.take(MAX_COURSES_PER_SYNC)) {
                val page =
                    if (value == picker.selected) {
                        first
                    } else {
                        // Not `break`: a partial list would replace the cache, and the next good sync would then report
                        // every missing course as new.
                        val form = AspNetForm.parse(doc) ?: throw ParseException("The course picker form went missing")
                        val fields = form.postBack(picker.selectName, overrides = mapOf(picker.selectName to value))
                        doc = Pages.parse(post(form.action, fields), url)
                        val page = parse(doc).second
                        if (!recognises(doc)) throw ParseException("A course's page wasn't recognised")
                        page
                    }
                results += build(label, page)
            }
            return Parsed(results)
        }

        /** Section links from the portal's own menu, re-read weekly or when missing. */
        private suspend fun menu(): Map<PortalSection, String> {
            val cached = cache.get(Keys.MENU, menuSerializer)
            if (cached != null &&
                cached.value.isNotEmpty() &&
                Duration.between(cached.fetchedAt, Instant.now()) < MENU_MAX_AGE
            ) {
                return cached.value
            }
            // A home page with no menu is not cached, and not re-read for every other section of the same sync.
            val stale = cached?.value.orEmpty()
            val emptyAt = emptyMenuAt
            if (emptyAt != null && System.nanoTime() - emptyAt < EMPTY_MENU_RETRY.toNanos()) return stale
            val home = page(PortalEndpoints.DEFAULT.toString())
            var menu = PortalMenuParser.parse(home.html, home.url.toString())
            if (menu.isEmpty()) {
                // Some WebForms portals put the menu in a frame.
                val doc = Pages.parse(home.html, home.url.toString())
                val frame =
                    doc
                        .select("frame[src], iframe[src]")
                        .firstNotNullOfOrNull { Untrusted.url(it.attr("src"), home.url.toString(), Hosts.ALLOWED) }
                if (frame != null) menu = PortalMenuParser.parse(html(frame), frame)
            }
            if (menu.isEmpty()) {
                emptyMenuAt = System.nanoTime()
                return stale
            }
            emptyMenuAt = null
            cache.put(Keys.MENU, menuSerializer, menu)
            return menu
        }

        private suspend fun html(url: String): String = page(url).html

        private suspend fun page(url: String): PageResult.Page {
            val requested = url.toHttpUrl()
            val first = check(fetcher.get(requested))
            val bounced =
                first.url.encodedPath.endsWith("/Home.aspx", ignoreCase = true) &&
                    !requested.encodedPath.endsWith("/Home.aspx", ignoreCase = true) &&
                    !requested.encodedPath.endsWith("/Default.aspx", ignoreCase = true)
            // A fresh portal session sends its first request to Home.aspx; the second one goes through.
            return if (bounced) check(fetcher.get(requested)) else first
        }

        private suspend fun post(
            url: String,
            fields: List<Pair<String, String>>,
        ): String = check(fetcher.post(url.toHttpUrl(), fields)).html

        private fun check(result: PageResult): PageResult.Page =
            when (result) {
                is PageResult.Page -> result
                PageResult.Unauthorized -> throw CredentialsRejectedException()
                is PageResult.HttpError -> throw HttpStatusException(result.code)
            }
    }
