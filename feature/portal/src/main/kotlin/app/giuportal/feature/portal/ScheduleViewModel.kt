package app.giuportal.feature.portal

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.giuportal.core.data.schedule.ReadyData
import app.giuportal.core.data.schedule.ScheduleData
import app.giuportal.core.data.schedule.ScheduleRepository
import app.giuportal.core.data.settings.ScheduleView
import app.giuportal.core.data.settings.SettingsRepository
import app.giuportal.core.data.sync.SyncEngine
import app.giuportal.core.data.sync.SyncStatus
import app.giuportal.core.data.sync.WidgetRefresher
import app.giuportal.model.PortalSection
import app.giuportal.model.ScheduleEdit
import app.giuportal.model.SlotTimings
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.DayOfWeek
import javax.inject.Inject

/** The Schedule tab: timetable plus local edits, slot times, and the one-time guide. */
@HiltViewModel
class ScheduleViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val schedule: ScheduleRepository,
        ready: ReadyData,
        private val settings: SettingsRepository,
        private val engine: SyncEngine,
        private val widgets: Set<@JvmSuppressWildcards WidgetRefresher>,
    ) : ViewModel() {
        val status: StateFlow<SyncStatus> = engine.status

        /** Null until the first read from the database; then the cached timetable (maybe empty) and the edits. */
        val data: StateFlow<ScheduleData?> = ready.schedule

        val timings: StateFlow<SlotTimings> =
            settings.settings
                .map { it.slotTimings }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SlotTimings.Default)

        /** True once the user dismissed the guide (or until settings load, so it never flashes). */
        val guideSeen: StateFlow<Boolean> =
            settings.settings
                .map { it.scheduleGuideSeen }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

        /** Day-by-day cards (default) or the week grid. */
        val scheduleView: StateFlow<ScheduleView> =
            settings.settings
                .map { it.scheduleView }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ScheduleView.DAY)

        fun setScheduleView(view: ScheduleView) =
            viewModelScope.launch { settings.update { it.copy(scheduleView = view) } }

        fun refresh() {
            viewModelScope.launch {
                engine.sync(listOf(SyncEngine.targetFor(PortalSection.SCHEDULE)), manual = true, notify = false)
            }
        }

        fun save(edit: ScheduleEdit) =
            viewModelScope.launch {
                schedule.save(edit)
                refreshWidgets()
            }

        fun remove(
            day: DayOfWeek,
            slot: Int,
        ) = viewModelScope.launch {
            schedule.remove(day, slot)
            refreshWidgets()
        }

        private suspend fun refreshWidgets() = widgets.forEach { runCatching { it.refresh() } }

        fun markGuideSeen() = viewModelScope.launch { settings.update { it.copy(scheduleGuideSeen = true) } }

        /**
         * Writes [bitmap] to the share folder (the only folder FileProvider exposes) and returns the file. Replaces the
         * previous picture, so at most one schedule image sits in the cache.
         */
        suspend fun writeShareImage(bitmap: Bitmap): File =
            withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, "share").apply { mkdirs() }
                File(dir, "schedule.png").also { file ->
                    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, it) }
                }
            }

        private companion object {
            const val PNG_QUALITY = 100
        }
    }
