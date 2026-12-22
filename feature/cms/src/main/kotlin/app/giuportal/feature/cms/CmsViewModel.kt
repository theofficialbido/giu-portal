package app.giuportal.feature.cms

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.giuportal.core.data.cache.Cached
import app.giuportal.core.data.cms.CmsRepository
import app.giuportal.core.data.db.DownloadEntity
import app.giuportal.core.data.downloads.DownloadRepository
import app.giuportal.core.data.downloads.UnsupportedFileException
import app.giuportal.core.data.settings.SettingsRepository
import app.giuportal.core.data.sync.SyncEngine
import app.giuportal.core.data.sync.SyncTarget
import app.giuportal.model.CmsCourse
import app.giuportal.model.CmsCourseContent
import app.giuportal.model.CmsHome
import app.giuportal.model.CmsItem
import app.giuportal.model.CmsSemester
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.time.Duration
import java.time.Instant
import javax.inject.Inject

/** What's open full-screen on top of the course. */
internal sealed interface Viewer {
    data class Pdf(
        val entity: DownloadEntity,
        val title: String,
    ) : Viewer

    data class Video(
        val url: String,
        val title: String,
    ) : Viewer
}

@HiltViewModel
class CmsViewModel
    @Inject
    constructor(
        private val cms: CmsRepository,
        private val downloadsRepo: DownloadRepository,
        private val engine: SyncEngine,
        private val settings: SettingsRepository,
        /** The NTLM-authenticated, allowlisted client; Media3 streams recordings through it. */
        val httpClient: OkHttpClient,
    ) : ViewModel() {
        val home: StateFlow<Cached<CmsHome>?> = cms.home().stateIn(viewModelScope, SharingStarted.Eagerly, null)
        val semesters: StateFlow<Cached<List<CmsSemester>>?> =
            cms.semesters().stateIn(
                viewModelScope,
                SharingStarted.Eagerly,
                null,
            )
        val opened: StateFlow<Set<String>> = cms.opened().stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
        val downloads: StateFlow<Map<String, DownloadEntity>> =
            downloadsRepo.downloads().stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

        /** The user's own order of the courses on the Courses tab (see [courseKey]); empty until they reorder. */
        val courseOrder: StateFlow<List<String>> =
            settings.settings
                .map { it.courseOrder }
                .distinctUntilChanged()
                .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

        private val _selected = MutableStateFlow<CmsCourse?>(null)
        val selected: StateFlow<CmsCourse?> = _selected.asStateFlow()

        // Held here, not in the screen, so turning the phone doesn't close the file or video being viewed.
        private val viewerState = MutableStateFlow<Viewer?>(null)
        internal val viewer: StateFlow<Viewer?> = viewerState.asStateFlow()

        internal fun view(viewer: Viewer?) {
            viewerState.value = viewer
        }

        @OptIn(ExperimentalCoroutinesApi::class)
        val content: StateFlow<Cached<CmsCourseContent>?> =
            _selected
                .flatMapLatest { c -> c?.let { cms.course(it) } ?: flowOf(null) }
                .stateIn(viewModelScope, SharingStarted.Eagerly, null)

        // A count, not a flag: with two refreshes overlapping, the first to finish must not hide the other's spinner.
        private val busyCount = MutableStateFlow(0)
        val busy: StateFlow<Boolean> =
            busyCount.map { it > 0 }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

        private val _refreshError = MutableStateFlow<String?>(null)

        /** Why the last refresh failed, or null: without it the pull pill says "Updated" over a failure. */
        val refreshError: StateFlow<String?> = _refreshError.asStateFlow()

        private val _listChecked = MutableStateFlow(false)

        /** True once the cached list has been read and the first fetch (if one was due) has ended. */
        val listChecked: StateFlow<Boolean> = _listChecked.asStateFlow()

        private val _downloading = MutableStateFlow<Set<String>>(emptySet())
        val downloading: StateFlow<Set<String>> = _downloading.asStateFlow()

        private val _message = MutableStateFlow<UiMessage?>(null)
        val message: StateFlow<UiMessage?> = _message.asStateFlow()

        init {
            viewModelScope.launch(Dispatchers.IO) { downloadsRepo.clearShareCache() }
            viewModelScope.launch {
                // The first emission is the cache itself; the list is fetched only when it is missing or over an hour old.
                val cached = cms.semesters().first()
                if (cached == null || Duration.between(cached.fetchedAt, Instant.now()) > Duration.ofHours(1)) {
                    busyCount.update { it + 1 }
                    try {
                        runCatching { cms.syncSemesters() }
                    } finally {
                        busyCount.update { it - 1 }
                    }
                }
                _listChecked.value = true
            }
        }

        fun refreshList(): Unit =
            launchBusy(::refreshList) {
                // The engine reports failures in its result instead of throwing.
                val failure =
                    engine
                        .sync(listOf(SyncTarget.CMS), manual = true, notify = false)
                        .errors[SyncTarget.CMS]
                cms.syncSemesters()
                if (failure != null) {
                    _refreshError.value = failure
                    _message.value = UiMessage("Couldn't update: $failure", retry = ::refreshList)
                }
            }

        fun open(course: CmsCourse) {
            _selected.value = course
            if (content.value == null) refreshCourse()
        }

        fun close() {
            viewerState.value = null
            _selected.value = null
        }

        fun refreshCourse(): Unit = launchBusy(::refreshCourse) { _selected.value?.let { cms.syncCourse(it) } }

        fun markOpened(item: CmsItem) {
            viewModelScope.launch { cms.markOpened(item.id) }
        }

        /** Undo of a swipe-to-mark-seen: the item shows as new again. */
        fun markUnopened(item: CmsItem) {
            viewModelScope.launch { cms.markUnopened(item.id) }
        }

        /** Swipe on a new item: seen now, with an Undo in the snackbar. */
        fun markSeenWithUndo(item: CmsItem) {
            markOpened(item)
            _message.value = UiMessage("Marked as seen", actionLabel = "Undo", isError = false) { markUnopened(item) }
        }

        fun setCourseOrder(keys: List<String>) {
            viewModelScope.launch { settings.update { it.copy(courseOrder = keys) } }
        }

        /** Marks every unseen item of the open course as seen (same local flag as opening it). */
        fun markAllSeen(items: List<CmsItem>) {
            viewModelScope.launch { items.forEach { cms.markOpened(it.id) } }
            _message.value =
                UiMessage("${items.size} marked as seen", actionLabel = "Undo", isError = false) {
                    items.forEach(::markUnopened)
                }
        }

        fun download(
            item: CmsItem,
            then: (DownloadEntity) -> Unit = {},
        ) {
            if (item.id in _downloading.value) return
            _downloading.update { it + item.id }
            viewModelScope.launch {
                runCatching { downloadsRepo.download(item) }
                    .onSuccess {
                        markOpened(item)
                        then(it)
                    }.onFailure { e ->
                        _message.value =
                            if (e is UnsupportedFileException) {
                                // Not a connection problem (the demo, an unsupported type): retrying won't help.
                                UiMessage("Couldn't download \"${item.title}\": ${e.message}.")
                            } else {
                                UiMessage("Couldn't download \"${item.title}\". Check your connection and try again.") {
                                    download(item, then)
                                }
                            }
                    }
                _downloading.update { it - item.id }
            }
        }

        fun file(entity: DownloadEntity): File = downloadsRepo.file(entity)

        suspend fun shareCopy(entity: DownloadEntity): File = downloadsRepo.shareCopy(entity)

        fun delete(entity: DownloadEntity) {
            viewModelScope.launch {
                downloadsRepo.delete(entity)
                _message.value = UiMessage("Download deleted")
            }
        }

        fun showMessage(text: String) {
            _message.value = UiMessage(text)
        }

        fun clearMessage() {
            _message.value = null
        }

        private fun launchBusy(
            retry: () -> Unit,
            block: suspend () -> Unit,
        ) {
            viewModelScope.launch {
                if (busyCount.value == 0) _refreshError.value = null
                busyCount.update { it + 1 }
                try {
                    runCatching { block() }.onFailure {
                        val text = "Couldn't refresh. Check your connection and try again."
                        _refreshError.value = text
                        _message.value = UiMessage(text, retry = retry)
                    }
                } finally {
                    busyCount.update { it - 1 }
                }
            }
        }
    }

/** A one-off message for the snackbar; [retry] adds an action ("Retry", or "Undo") when it makes sense. */
class UiMessage(
    val text: String,
    /** Label for [retry]: "Retry" for failures, "Undo" for something the user just did. */
    val actionLabel: String = "Retry",
    /** False for confirmations of the user's own action (shown even when error messages are turned off). */
    val isError: Boolean = true,
    val retry: (() -> Unit)? = null,
)

/** The key a course is ordered by: its code, or (if it has none) its name. Stable across semesters and syncs. */
internal fun courseKey(course: CmsCourse): String = course.code.ifBlank { course.name }
