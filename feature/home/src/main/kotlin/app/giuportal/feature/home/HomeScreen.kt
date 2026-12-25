package app.giuportal.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.giuportal.core.data.portal.PortalRepository
import app.giuportal.core.data.schedule.ReadyData
import app.giuportal.core.data.schedule.ScheduleData
import app.giuportal.core.data.schedule.ScheduleRepository
import app.giuportal.core.data.settings.SettingsRepository
import app.giuportal.core.data.sync.SyncEngine
import app.giuportal.core.data.sync.SyncStatus
import app.giuportal.core.ui.Banner
import app.giuportal.core.ui.CountBadge
import app.giuportal.core.ui.GlassDefaults
import app.giuportal.core.ui.GlassSurface
import app.giuportal.core.ui.LocalFloatingBarPadding
import app.giuportal.core.ui.LocalOpenMail
import app.giuportal.core.ui.MutedText
import app.giuportal.core.ui.PillChip
import app.giuportal.core.ui.RefreshableContent
import app.giuportal.core.ui.ScreenHeader
import app.giuportal.core.ui.SessionKindTag
import app.giuportal.core.ui.StatusPill
import app.giuportal.core.ui.Tone
import app.giuportal.core.ui.glass
import app.giuportal.core.ui.relativeDay
import app.giuportal.core.ui.relativeTime
import app.giuportal.core.ui.sessionKindOf
import app.giuportal.core.ui.theme.GiuTheme
import app.giuportal.core.ui.theme.Overline
import app.giuportal.core.ui.untilLabel
import app.giuportal.model.CourseAttendance
import app.giuportal.model.DisplaySlot
import app.giuportal.model.Exam
import app.giuportal.model.ScheduleMath
import app.giuportal.model.SlotTime
import app.giuportal.model.SlotTimings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import javax.inject.Inject

/** The first class of the next teaching day, shown when today is over. */
data class TomorrowFirst(
    val dayLabel: String,
    val slot: DisplaySlot,
    val time: SlotTime,
)

data class HomeUi(
    val today: List<Pair<DisplaySlot, SlotTime?>> = emptyList(),
    val exams: List<Exam> = emptyList(),
    val warnings: List<CourseAttendance> = emptyList(),
    val updated: Instant? = null,
    val hasSchedule: Boolean = false,
    val nextDay: TomorrowFirst? = null,
    val nickname: String = "",
    /** False until the saved data has been read, so nothing claims to be empty before then. */
    val loaded: Boolean = false,
    /** False while exams have never been fetched. */
    val examsFetched: Boolean = false,
)

/** Today's date, again just after each midnight, so a screen left open overnight moves on to the new day. */
private fun today() =
    flow {
        while (true) {
            val date = LocalDate.now()
            emit(date)
            delay(Duration.between(LocalDateTime.now(), date.plusDays(1).atStartOfDay()).toMillis() + 1_000L)
        }
    }

@HiltViewModel
class HomeViewModel
    @Inject
    constructor(
        schedule: ScheduleRepository,
        ready: ReadyData,
        portal: PortalRepository,
        settings: SettingsRepository,
        private val engine: SyncEngine,
    ) : ViewModel() {
        val status: StateFlow<SyncStatus> = engine.status

        val ui: StateFlow<HomeUi> =
            combine(
                ready.schedule.filterNotNull(),
                settings.settings.map { it.slotTimings to it.nickname }.distinctUntilChanged(),
                portal.exams(),
                ready.attendance,
                today(),
            ) { data, (timings, nickname), exams, attendance, _ ->
                build(data, timings, exams?.value.orEmpty(), attendance?.value.orEmpty())
                    .copy(nickname = nickname, loaded = true, examsFetched = exams != null)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUi())

        init {
            // One polite automatic refresh per app start if the data is over an hour old.
            viewModelScope.launch {
                val updated = schedule.data().first().fetchedAt
                if (updated == null || Duration.between(updated, Instant.now()) > Duration.ofHours(1)) {
                    engine.sync(manual = false, notify = false)
                }
            }
        }

        fun refresh() {
            viewModelScope.launch { engine.sync(manual = true, notify = false) }
        }

        private fun build(
            data: ScheduleData,
            timings: SlotTimings,
            exams: List<Exam>,
            attendance: List<CourseAttendance>,
        ): HomeUi {
            val now = LocalDateTime.now()
            val slots = ScheduleMath.onDate(data.slots, data.edits, now.toLocalDate())
            val today = slots.map { it to timings.slots.getOrNull(it.slot - 1) }
            val upcoming =
                exams
                    .filter { it.date == null || !it.date!!.isBefore(LocalDate.now()) }
                    .sortedWith(compareBy(nullsLast()) { it.date })
                    .take(3)
            return HomeUi(
                today = today,
                exams = upcoming,
                warnings = attendance.filter { it.warningLevel.isNotEmpty() },
                updated = data.fetchedAt,
                hasSchedule = data.slots.isNotEmpty() || data.edits.isNotEmpty(),
                // Always: Home may still be open when today's last class ends, and then needs the next day to show.
                nextDay = nextTeachingDay(data, timings, now.toLocalDate()),
            )
        }

        /** First class on the next day (up to a week ahead) that has one; Friday and empty days are skipped. */
        private fun nextTeachingDay(
            data: ScheduleData,
            timings: SlotTimings,
            today: LocalDate,
        ): TomorrowFirst? {
            for (offset in 1L..LOOKAHEAD_DAYS) {
                val date = today.plusDays(offset)
                val first =
                    ScheduleMath
                        .onDate(data.slots, data.edits, date)
                        .mapNotNull { s -> timings.slots.getOrNull(s.slot - 1)?.let { s to it } }
                        .minByOrNull { it.second.start } ?: continue
                val label =
                    if (offset ==
                        1L
                    ) {
                        "Tomorrow"
                    } else {
                        date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
                    }
                return TomorrowFirst(label, first.first, first.second)
            }
            return null
        }
    }

private val DAY_FORMAT = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH)
private val TIME_FORMAT = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
private const val SOON_MINUTES = 15L
private const val LOOKAHEAD_DAYS = 7L
private const val EXAM_SOON_DAYS = 3L
private const val NOON = 12
private const val EVENING = 18

/** "8:30 AM–10:00 AM". */
fun SlotTime.label() = "${start.format(TIME_FORMAT)}–${end.format(TIME_FORMAT)}"

/** Room and group are stored joined with middle dots; show them comma-separated. */
private fun String.rooms() = replace(" · ", ", ")

/** The current local time, refreshed at the top of every minute. */
@Composable
private fun rememberMinuteClock(): State<LocalTime> =
    produceState(LocalTime.now()) {
        while (true) {
            value = LocalTime.now()
            delay(60_000L - (System.currentTimeMillis() % 60_000L))
        }
    }

@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    onSignInAgain: () -> Unit = {},
    onOpenExams: () -> Unit = {},
    onOpenSchedule: () -> Unit = {},
    onOpenAttendance: () -> Unit = {},
    onOpenCourses: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val clock by rememberMinuteClock()

    RefreshableContent(
        refreshing = status.running,
        onRefresh = viewModel::refresh,
        modifier = modifier.fillMaxSize(),
        error = status.errors.values.firstOrNull(),
    ) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            ScreenHeader(
                title = "Home",
                subtitle =
                    LocalDate.now().format(DAY_FORMAT) + ", " +
                        (ui.updated?.let { "updated ${relativeTime(it)}" } ?: "not updated yet"),
            )
            Column(
                Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Alerts(status, onSignInAgain, viewModel::refresh)
                Text(
                    greeting(clock.hour, ui.nickname),
                    style = MaterialTheme.typography.displaySmall,
                    color = GiuTheme.colors.signalText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).semantics { heading() },
                )
                QuickLinks(onOpenCourses)
                UpcomingSlotCard(ui, clock, onOpenSchedule)
            }
            UpdatesPanel(
                ui = ui,
                onOpenExams = onOpenExams,
                onOpenAttendance = onOpenAttendance,
                modifier = Modifier.padding(top = 20.dp),
            )
        }
    }
}

@Composable
private fun Alerts(
    status: SyncStatus,
    onSignInAgain: () -> Unit,
    onRetry: () -> Unit,
) {
    if (status.credentialsRejected) {
        Banner(
            message = "GIU rejected your saved password. Log out in Settings, then sign in again to keep syncing.",
            tone = Tone.Danger,
            actionLabel = "Open Settings",
            onAction = onSignInAgain,
            essential = true,
        )
    } else {
        status.errors.values.firstOrNull()?.let {
            Banner(
                message = "Couldn't update: $it",
                tone = Tone.Danger,
                actionLabel = "Try again",
                onAction = onRetry,
            )
        }
    }
}

/** "Good morning, Sara" (or without a name), by the hour. */
internal fun greeting(
    hour: Int,
    name: String,
): String {
    val part =
        when {
            hour < NOON -> "Good morning"
            hour < EVENING -> "Good afternoon"
            else -> "Good evening"
        }
    return if (name.isBlank()) part else "$part, 👋 ${name.trim()}"
}

/** Two big shortcuts: Courses (the CMS tab) and Mail (webmail in the browser, from the shell). */
@Composable
private fun QuickLinks(onOpenCourses: () -> Unit) {
    val openMail = LocalOpenMail.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        QuickLink(
            label = "Courses",
            icon = Icons.Outlined.School,
            description = "Open Courses",
            fill = MaterialTheme.colorScheme.primary,
            content = MaterialTheme.colorScheme.onPrimary,
            onClick = onOpenCourses,
            modifier = Modifier.weight(1f),
        )
        if (openMail != null) {
            QuickLink(
                label = "Mail",
                icon = Icons.Outlined.Mail,
                description = "Open Mail in your browser",
                fill = GiuTheme.colors.mailBlue,
                content = Color.White,
                onClick = openMail,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun QuickLink(
    label: String,
    icon: ImageVector,
    description: String,
    fill: Color,
    content: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = MaterialTheme.shapes.medium
    Row(
        modifier
            .height(QUICK_LINK_HEIGHT)
            .clip(shape)
            .background(fill)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(24.dp))
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            color = content,
            modifier = Modifier.padding(start = 10.dp),
        )
    }
}

/** The class running or next, and how many are left. Tapping opens the Schedule tab. */
@Composable
private fun UpcomingSlotCard(
    ui: HomeUi,
    now: LocalTime,
    onOpenSchedule: () -> Unit,
) {
    val remaining =
        ui.today
            .mapNotNull { (slot, time) -> time?.takeIf { it.end > now }?.let { slot to it } }
            .sortedBy { it.second.start }
    val next = remaining.firstOrNull()
    GlassSurface(Modifier.fillMaxWidth(), onClick = onOpenSchedule, role = Role.Button) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (next != null) {
                val (slot, time) = next
                val running = ScheduleMath.isRunning(time, now)
                val soon = Duration.between(now, time.start).toMinutes() <= SOON_MINUTES
                val left = remaining.size - 1
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconCircle(Icons.Outlined.CalendarMonth, Modifier.padding(end = 12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (running) "Current slot" else "Upcoming slot",
                            style = MaterialTheme.typography.bodySmall,
                            color = GiuTheme.colors.inkMuted,
                        )
                        Text(slot.title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                    }
                    SessionKindTag(sessionKindOf(slot.type.name), Modifier.padding(start = 8.dp))
                }
                Text(
                    "Today • Slot ${slot.slot} • ${time.label()}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GiuTheme.colors.inkMuted,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        StatusPill(
                            if (running) {
                                "Ends ${untilLabel(now, time.end)}"
                            } else {
                                "Starts ${untilLabel(now, time.start)}"
                            },
                            if (running || soon) Tone.Signal else Tone.Neutral,
                        )
                        Text(
                            when (left) {
                                0 -> "Last class today"
                                1 -> "1 more after this"
                                else -> "$left more after this"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = GiuTheme.colors.inkMuted,
                        )
                    }
                    slot.subtitle.rooms().ifBlank { null }?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.End,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconCircle(Icons.Outlined.CalendarMonth, Modifier.padding(end = 12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Upcoming slot",
                            style = MaterialTheme.typography.bodySmall,
                            color = GiuTheme.colors.inkMuted,
                        )
                        Text(
                            when {
                                !ui.loaded -> "Loading…"
                                ui.hasSchedule -> "No more classes today"
                                else -> "Your timetable appears after the first sync"
                            },
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
                ui.nextDay?.takeIf { ui.hasSchedule }?.let {
                    Text(
                        "${it.dayLabel}: ${it.slot.title}\nStarts ${it.time.start.format(TIME_FORMAT)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = GiuTheme.colors.inkMuted,
                    )
                }
            }
        }
    }
}

/** A 40dp circle with a faint marigold tint and a marigold [icon]. */
@Composable
private fun IconCircle(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = GiuTheme.colors.signalText,
) {
    Box(
        modifier.size(ICON_CIRCLE).clip(CircleShape).background(tint.copy(alpha = ICON_CIRCLE_ALPHA)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
    }
}

/** The exams and attendance warnings in one glass panel with rounded top corners, running under the tab bar. */
@Composable
private fun UpdatesPanel(
    ui: HomeUi,
    onOpenExams: () -> Unit,
    onOpenAttendance: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val count = ui.exams.size + ui.warnings.size
    val shape = RoundedCornerShape(topStart = PANEL_RADIUS, topEnd = PANEL_RADIUS)
    Column(
        modifier
            .fillMaxWidth()
            .glass(shape, GlassDefaults.card())
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp + LocalFloatingBarPadding.current),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Updates",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            if (count > 0) CountBadge(count, Modifier.padding(start = 8.dp))
        }
        PanelLabel("Upcoming exams", "See all", onOpenExams)
        if (ui.exams.isEmpty()) {
            MutedText(
                when {
                    !ui.loaded -> "Loading…"
                    ui.examsFetched -> "No exams scheduled."
                    else -> "Your exams appear after the first sync."
                },
            )
        } else {
            ui.exams.forEach { e ->
                val soon = e.date?.let { ChronoUnit.DAYS.between(LocalDate.now(), it) <= EXAM_SOON_DAYS } == true
                val where =
                    listOfNotNull(
                        e.start?.format(TIME_FORMAT) ?: e.timeText.ifBlank { null },
                        e.hall.ifBlank { null },
                        e.seat.ifBlank { null }?.let { "seat $it" },
                    ).joinToString(", ")
                NoticeRow(
                    icon = Icons.Outlined.Quiz,
                    title = e.courseName.ifBlank { e.courseCode },
                    subtitle =
                        listOfNotNull(
                            e.courseCode.takeIf { it.isNotBlank() && e.courseName.isNotBlank() },
                            where.ifBlank { null },
                        ).joinToString(" • ").ifBlank { null },
                    date = e.date?.let { relativeDay(it) } ?: e.dateText.ifBlank { null },
                    urgent = soon,
                    onClick = onOpenExams,
                )
            }
        }
        if (ui.warnings.isNotEmpty()) {
            PanelLabel("Attendance warnings", "Details", onOpenAttendance)
            ui.warnings.forEach {
                NoticeRow(
                    icon = Icons.Outlined.Warning,
                    title = it.courseName.ifBlank { it.courseCode },
                    subtitle = it.warningLevel,
                    date = null,
                    urgent = true,
                    onClick = onOpenAttendance,
                )
            }
        }
    }
}

/** Overline section label with a small pill action at the right. */
@Composable
private fun PanelLabel(
    text: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text.uppercase(Locale.ROOT),
            style = Overline,
            color = GiuTheme.colors.inkMuted,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        PillChip(actionLabel, selected = false, onClick = onAction, role = Role.Button)
    }
}

/** One panel row: a 3dp accent bar, a 40dp icon circle, title and subtitle, and the date at the right. */
@Composable
private fun NoticeRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    date: String?,
    urgent: Boolean,
    onClick: () -> Unit,
) {
    val accent = if (urgent) GiuTheme.colors.danger else MaterialTheme.colorScheme.primary
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(3.dp)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(accent),
        )
        IconCircle(
            icon,
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            tint = if (urgent) accent else GiuTheme.colors.signalText,
        )
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = GiuTheme.colors.signalText)
            }
        }
        if (date != null) {
            Text(
                date,
                style = MaterialTheme.typography.bodySmall,
                color = GiuTheme.colors.inkMuted,
                textAlign = TextAlign.End,
                modifier = Modifier.padding(start = 8.dp, end = 4.dp),
            )
        }
    }
}

private val QUICK_LINK_HEIGHT = 64.dp
private val ICON_CIRCLE = 40.dp
private val PANEL_RADIUS = 28.dp
private const val ICON_CIRCLE_ALPHA = 0.14f
