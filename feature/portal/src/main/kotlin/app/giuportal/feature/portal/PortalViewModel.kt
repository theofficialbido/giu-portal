package app.giuportal.feature.portal

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.giuportal.core.data.cache.Cached
import app.giuportal.core.data.portal.PortalRepository
import app.giuportal.core.data.schedule.ReadyData
import app.giuportal.core.data.settings.AppSettings
import app.giuportal.core.data.settings.SettingsRepository
import app.giuportal.core.data.sync.SyncEngine
import app.giuportal.core.data.sync.SyncStatus
import app.giuportal.model.CourseAttendance
import app.giuportal.model.CourseGrades
import app.giuportal.model.EvaluationTarget
import app.giuportal.model.Exam
import app.giuportal.model.Financials
import app.giuportal.model.LocalMarks
import app.giuportal.model.MidtermResult
import app.giuportal.model.PortalNotification
import app.giuportal.model.PortalSection
import app.giuportal.model.SlotTimings
import app.giuportal.model.Transcript
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject

@HiltViewModel
class PortalViewModel
    @Inject
    constructor(
        private val portal: PortalRepository,
        ready: ReadyData,
        private val settings: SettingsRepository,
        private val engine: SyncEngine,
    ) : ViewModel() {
        val status: StateFlow<SyncStatus> = engine.status

        private fun <T> Flow<T>.state(initial: T) =
            stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

        /** Slot times as the portal lists them (kept in settings by the sync; never edited by hand). */
        val timings: StateFlow<SlotTimings> = settings.settings.map { it.slotTimings }.state(SlotTimings.Default)
        val exams: StateFlow<Cached<List<Exam>>?> = portal.exams().state(null)
        val midterms: StateFlow<Cached<List<MidtermResult>>?> = portal.midterms().state(null)
        val grades: StateFlow<Cached<List<CourseGrades>>?> = portal.grades().state(null)
        val attendance: StateFlow<Cached<List<CourseAttendance>>?> = ready.attendance
        val transcript: StateFlow<Cached<Transcript>?> = portal.transcript().state(null)
        val financials: StateFlow<Cached<Financials>?> = portal.financials().state(null)
        val evaluations: StateFlow<Cached<List<EvaluationTarget>>?> = portal.evaluations().state(null)
        val notifications: StateFlow<Cached<List<PortalNotification>>?> = portal.notifications().state(null)

        /** Local read/hidden marks on notifications; the portal itself has no read flag and nothing is deleted there. */
        val notificationMarks: StateFlow<NotificationMarks> =
            settings.settings
                .map { NotificationMarks(it.readNotifications.toSet(), it.hiddenNotifications.toSet()) }
                .distinctUntilChanged()
                .state(NotificationMarks())

        fun markRead(ids: Collection<String>) =
            editMarks {
                it.copy(readNotifications = LocalMarks.add(it.readNotifications, ids))
            }

        fun markUnread(ids: Collection<String>) =
            editMarks {
                it.copy(readNotifications = LocalMarks.remove(it.readNotifications, ids))
            }

        fun hide(ids: Collection<String>) =
            editMarks {
                it.copy(hiddenNotifications = LocalMarks.add(it.hiddenNotifications, ids))
            }

        fun unhide(ids: Collection<String>) =
            editMarks {
                it.copy(hiddenNotifications = LocalMarks.remove(it.hiddenNotifications, ids))
            }

        private fun editMarks(transform: (AppSettings) -> AppSettings) {
            viewModelScope.launch { settings.update(transform) }
        }

        /** Per-section fetch time. Empty until the first read; then it has every section (null: never fetched). */
        val updatedAt: StateFlow<Map<PortalSection, Instant?>> = portal.fetchedAt().state(emptyMap())

        fun refresh(section: PortalSection) {
            viewModelScope.launch { engine.sync(listOf(SyncEngine.targetFor(section)), manual = true, notify = false) }
        }

        /** The portal page's link, or null if it can't be found. Cancellation still cancels. */
        suspend fun sectionUrl(section: PortalSection): String? =
            runCatching { portal.sectionUrl(section) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()
    }

/** Notifications dated within this many days count as new (the portal gives no read flag). */
internal const val RECENT_NOTIFICATION_DAYS = 7L

internal fun PortalNotification.isRecent(today: LocalDate = LocalDate.now()): Boolean =
    date?.let { ChronoUnit.DAYS.between(it, today) in 0 until RECENT_NOTIFICATION_DAYS } ?: false

/** What the user did to notifications on this phone: ids marked read, ids hidden. */
data class NotificationMarks(
    val read: Set<String> = emptySet(),
    val hidden: Set<String> = emptySet(),
)

/** New = recent and not marked read here; opening or swiping a notification marks it read. */
internal fun PortalNotification.isUnread(
    marks: NotificationMarks,
    today: LocalDate = LocalDate.now(),
): Boolean = id !in marks.read && isRecent(today)

/** The notifications to show: the visible ones, or (when [hiddenOnly]) the hidden ones. Order is kept. */
internal fun List<PortalNotification>.visibleFor(
    marks: NotificationMarks,
    hiddenOnly: Boolean,
): List<PortalNotification> = filter { (it.id in marks.hidden) == hiddenOnly }
