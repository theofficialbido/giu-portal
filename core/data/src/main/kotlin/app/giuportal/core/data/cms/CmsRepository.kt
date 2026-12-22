package app.giuportal.core.data.cms

import app.giuportal.core.data.CmsEndpoints
import app.giuportal.core.data.cache.CacheStore
import app.giuportal.core.data.cache.Cached
import app.giuportal.core.data.db.CmsOpenedEntity
import app.giuportal.core.data.portal.CredentialsRejectedException
import app.giuportal.core.data.portal.HttpStatusException
import app.giuportal.core.data.portal.Parsed
import app.giuportal.core.data.portal.SectionSync
import app.giuportal.core.data.portal.requireContent
import app.giuportal.core.data.session.Session
import app.giuportal.model.CmsCourse
import app.giuportal.model.CmsCourseContent
import app.giuportal.model.CmsHome
import app.giuportal.model.CmsSemester
import app.giuportal.network.PageFetcher
import app.giuportal.network.PageResult
import app.giuportal.parser.Pages
import app.giuportal.parser.cms.CmsCourseParser
import app.giuportal.parser.cms.CmsHomeParser
import app.giuportal.parser.cms.CmsSemestersParser
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.HttpUrl
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CmsRepository
    @Inject
    constructor(
        private val fetcher: PageFetcher,
        private val cache: CacheStore,
        private val session: Session,
    ) {
        internal object Keys {
            const val HOME = "cms:home"
            const val SEMESTERS = "cms:semesters"

            fun course(c: CmsCourse) = "cms:course:${c.id}:${c.seasonId}"
        }

        private val semestersSerializer = ListSerializer(CmsSemester.serializer())

        fun home(): Flow<Cached<CmsHome>?> = cache.observe(Keys.HOME, CmsHome.serializer())

        fun semesters(): Flow<Cached<List<CmsSemester>>?> = cache.observe(Keys.SEMESTERS, semestersSerializer)

        fun course(course: CmsCourse): Flow<Cached<CmsCourseContent>?> =
            cache.observe(Keys.course(course), CmsCourseContent.serializer())

        @OptIn(ExperimentalCoroutinesApi::class)
        fun opened(): Flow<Set<String>> =
            session.databaseFlow.flatMapLatest { db ->
                db?.cmsOpened()?.observe()?.map { it.toSet() }
                    ?: flowOf(emptySet())
            }

        suspend fun markOpened(itemId: String) {
            if (itemId.isNotEmpty()) {
                session.database()?.cmsOpened()?.put(
                    CmsOpenedEntity(itemId, System.currentTimeMillis()),
                )
            }
        }

        /** Undo of [markOpened]: the item shows as new again (only if the site itself had not marked it seen). */
        suspend fun markUnopened(itemId: String) {
            if (itemId.isNotEmpty()) session.database()?.cmsOpened()?.remove(itemId)
        }

        suspend fun syncHome(): SectionSync<CmsHome> {
            val page = page(CmsEndpoints.HOME)
            val home = CmsHomeParser.parse(page.html, page.url.toString())
            val old = cache.get(Keys.HOME, CmsHome.serializer())?.value
            requireContent(old, Parsed(home, CmsHomeParser.recognises(document(page)))) { it.courses.isEmpty() }
            return SectionSync(old, home, cache.put(Keys.HOME, CmsHome.serializer(), home))
        }

        suspend fun syncSemesters(): SectionSync<List<CmsSemester>> {
            if (session.demo.value) return unchanged(cache.get(Keys.SEMESTERS, semestersSerializer)?.value.orEmpty())
            val page = page(CmsEndpoints.ALL_COURSES)
            val semesters = CmsSemestersParser.parse(page.html, page.url.toString())
            val old = cache.get(Keys.SEMESTERS, semestersSerializer)?.value
            requireContent(old, Parsed(semesters, CmsSemestersParser.recognises(document(page)))) { it.isEmpty() }
            return SectionSync(old, semesters, cache.put(Keys.SEMESTERS, semestersSerializer, semesters))
        }

        suspend fun syncCourse(course: CmsCourse): SectionSync<CmsCourseContent> {
            require(course.id.isNotEmpty() && course.seasonId.isNotEmpty()) { "course has no id" }
            if (session.demo.value) {
                // The demo works offline: a course it has no content for just shows as empty.
                val cached = cache.get(Keys.course(course), CmsCourseContent.serializer())?.value
                return unchanged(cached ?: CmsCourseContent("", emptyList()))
            }
            val page = page(CmsEndpoints.course(course.id, course.seasonId))
            val content = CmsCourseParser.parse(page.html, page.url.toString())
            val old = cache.get(Keys.course(course), CmsCourseContent.serializer())?.value
            requireContent(old, Parsed(content, CmsCourseParser.recognises(document(page)))) { it.weeks.isEmpty() }
            return SectionSync(old, content, cache.put(Keys.course(course), CmsCourseContent.serializer(), content))
        }

        private fun document(page: PageResult.Page) = Pages.parse(page.html, page.url.toString())

        private fun <T> unchanged(value: T) = SectionSync(value, value, changed = false)

        private suspend fun page(url: HttpUrl): PageResult.Page =
            when (val r = fetcher.get(url)) {
                is PageResult.Page -> r
                PageResult.Unauthorized -> throw CredentialsRejectedException()
                is PageResult.HttpError -> throw HttpStatusException(r.code)
            }
    }
