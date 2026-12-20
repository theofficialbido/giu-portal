package app.giuportal.core.data.demo

import android.content.Context
import androidx.room.Room
import app.giuportal.core.data.cache.CacheStore
import app.giuportal.core.data.cms.CmsRepository
import app.giuportal.core.data.db.CmsOpenedEntity
import app.giuportal.core.data.db.GiuDatabase
import app.giuportal.core.data.portal.PortalRepository
import app.giuportal.core.data.schedule.toEntity
import app.giuportal.core.data.session.Session
import app.giuportal.core.data.settings.SettingsRepository
import app.giuportal.model.CmsCourseContent
import app.giuportal.model.CmsHome
import app.giuportal.model.CmsSemester
import app.giuportal.model.Financials
import app.giuportal.model.PortalSection
import app.giuportal.model.Transcript
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * "Explore the demo" on the sign-in screen: the whole app on an invented student's data ([DemoData]).
 *
 * Kept apart from real data by construction: it opens only when no account is on the phone, its database lives in
 * memory only (nothing is written to disk), its settings are an in-memory copy ([SettingsRepository.beginDemo]), and
 * nothing is fetched while it is open (the portal client refuses every request). "Exit demo", or the process ending,
 * drops all of it.
 */
@Singleton
class DemoMode
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val session: Session,
        private val settings: SettingsRepository,
        private val cache: CacheStore,
        private val portal: PortalRepository,
    ) {
        val active: StateFlow<Boolean> = session.demo

        /** Fills an in-memory database and opens the app on it. False if an account is on the phone. */
        suspend fun start(): Boolean =
            withContext(Dispatchers.IO) {
                val data = DemoData(LocalDate.now())
                val database = Room.inMemoryDatabaseBuilder(context, GiuDatabase::class.java).build()
                try {
                    fill(database, data)
                } catch (e: Exception) {
                    database.close()
                    throw e
                }
                settings.beginDemo { real ->
                    real.copy(
                        nickname = "Nour",
                        readNotifications = data.readNotifications,
                        hiddenNotifications = emptyList(),
                        courseOrder = emptyList(),
                        appLock = false,
                        backgroundSync = false,
                        widget = false,
                        whatsNewSeen = Int.MAX_VALUE,
                        scheduleGuideSeen = true,
                    )
                }
                val opened = session.startDemo(database)
                if (!opened) settings.endDemo()
                opened
            }

        /** Back to the sign-in screen; the demo's database and settings are dropped. */
        suspend fun exit() {
            session.endDemo()
            settings.endDemo()
        }

        private suspend fun fill(
            database: GiuDatabase,
            data: DemoData,
        ) {
            fun key(section: PortalSection) = PortalRepository.Keys.of(section)
            cache.putInto(database, key(PortalSection.SCHEDULE), portal.scheduleSerializer, data.schedule)
            cache.putInto(database, key(PortalSection.EXAMS), portal.examsSerializer, data.exams)
            cache.putInto(database, key(PortalSection.GRADES), portal.gradesSerializer, data.grades)
            cache.putInto(database, PortalRepository.Keys.MIDTERMS, portal.midtermsSerializer, data.midterms)
            cache.putInto(database, key(PortalSection.ATTENDANCE), portal.attendanceSerializer, data.attendance)
            cache.putInto(database, key(PortalSection.TRANSCRIPT), Transcript.serializer(), data.transcript)
            cache.putInto(database, key(PortalSection.FINANCIALS), Financials.serializer(), data.financials)
            cache.putInto(database, key(PortalSection.EVALUATE), portal.evaluateSerializer, data.evaluations)
            cache.putInto(
                database,
                key(PortalSection.NOTIFICATIONS),
                portal.notificationsSerializer,
                data.notifications,
            )
            cache.putInto(database, CmsRepository.Keys.HOME, CmsHome.serializer(), data.cmsHome)
            cache.putInto(
                database,
                CmsRepository.Keys.SEMESTERS,
                ListSerializer(CmsSemester.serializer()),
                data.cmsSemesters,
            )
            data.cmsContent.forEach { (course, content) ->
                cache.putInto(database, CmsRepository.Keys.course(course), CmsCourseContent.serializer(), content)
            }
            data.edits.forEach { database.scheduleEdits().put(it.toEntity()) }
            // One item already opened in the app, as after a first look around.
            database.cmsOpened().put(CmsOpenedEntity("demo-9104-0s", System.currentTimeMillis()))
        }
    }
