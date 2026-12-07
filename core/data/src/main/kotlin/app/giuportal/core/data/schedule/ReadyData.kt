package app.giuportal.core.data.schedule

import app.giuportal.core.data.cache.Cached
import app.giuportal.core.data.portal.PortalRepository
import app.giuportal.core.data.session.Session
import app.giuportal.model.CourseAttendance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The timetable and attendance decoded once and held in memory while the vault is open, so a tab has them on its first
 * frame instead of querying and decoding its own copy. Null while the vault is closed or the first read is running.
 *
 * Screens only: the values can trail a write by a moment, so code that must see what a sync just stored reads the
 * repositories instead.
 */
@Singleton
class ReadyData
    @Inject
    constructor(
        private val session: Session,
        private val scheduleRepository: ScheduleRepository,
        private val portal: PortalRepository,
    ) {
        private val scheduleState = MutableStateFlow<ScheduleData?>(null)
        private val attendanceState = MutableStateFlow<Cached<List<CourseAttendance>>?>(null)

        val schedule: StateFlow<ScheduleData?> = scheduleState.asStateFlow()
        val attendance: StateFlow<Cached<List<CourseAttendance>>?> = attendanceState.asStateFlow()

        fun start(scope: CoroutineScope) {
            scope.launch { mirror(scheduleRepository.data(), scheduleState) }
            scope.launch { mirror(portal.attendance(), attendanceState) }
        }

        /** Follows [source] while the database is open and drops the value when it closes (the app locked). */
        private suspend fun <T : Any> mirror(
            source: Flow<T?>,
            into: MutableStateFlow<T?>,
        ) {
            session.databaseFlow
                .map { it != null }
                .distinctUntilChanged()
                .collectLatest { open ->
                    into.value = null
                    if (open) {
                        source
                            // A query on a database that just closed must not kill the process (see Reminders.start).
                            .catch { Timber.w(it, "Stopped following the cache") }
                            .collect { into.value = it }
                    }
                }
        }
    }
