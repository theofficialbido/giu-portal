package app.giuportal.feature.portal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.giuportal.core.data.sync.SyncEngine
import app.giuportal.core.ui.GlassDefaults
import app.giuportal.core.ui.GlassSurface
import app.giuportal.core.ui.LocalFloatingBarPadding
import app.giuportal.core.ui.LocalShowErrors
import app.giuportal.core.ui.RefreshableContent
import app.giuportal.core.ui.ScreenHeader
import app.giuportal.core.ui.StatusPill
import app.giuportal.core.ui.Tone
import app.giuportal.core.ui.UpdatedLine
import app.giuportal.core.ui.accent
import app.giuportal.core.ui.relativeTime
import app.giuportal.core.ui.theme.GiuTheme
import app.giuportal.core.ui.theme.Overline
import app.giuportal.core.ui.theme.tabular
import app.giuportal.model.AttendanceSession
import app.giuportal.model.AttendanceStatus
import app.giuportal.model.CourseAttendance
import app.giuportal.model.PortalSection
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val DATE = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH)
private const val PERCENT = 100
private const val LEVEL_DANGER = 3
private const val LEVEL_WARNING = 2
private const val BAR_HEIGHT_DP = 6

/** Attendance tab: a warnings summary, then one glass card per course with its absences and, expanded, every session. */
@Composable
fun AttendanceScreen(
    modifier: Modifier = Modifier,
    vm: PortalViewModel = hiltViewModel(),
) {
    val status by vm.status.collectAsStateWithLifecycle()
    val updatedAt by vm.updatedAt.collectAsStateWithLifecycle()
    val cached by vm.attendance.collectAsStateWithLifecycle()
    // The cached copy can be ready before the per-section times have been read.
    val updated = updatedAt[PortalSection.ATTENDANCE] ?: cached?.fetchedAt
    val error = status.errors[SyncEngine.targetFor(PortalSection.ATTENDANCE)]
    val chrome =
        SectionChrome(
            PortalSection.ATTENDANCE,
            updated,
            error,
            loading = PortalSection.ATTENDANCE !in updatedAt || (status.running && updated == null),
        ) {
            vm.refresh(PortalSection.ATTENDANCE)
        }
    val courses = cached?.value.orEmpty()

    Column(modifier.fillMaxSize()) {
        ScreenHeader("Attendance", subtitle = "Updated ${relativeTime(updated)}")
        // With nothing cached, the empty state shows the error itself.
        if (error != null && LocalShowErrors.current && courses.isNotEmpty()) {
            UpdatedLine(updated, error, Modifier.padding(horizontal = 16.dp))
        }
        RefreshableContent(
            status.running,
            onRefresh = chrome.onRefresh,
            modifier = Modifier.weight(1f),
            error = error,
        ) {
            if (courses.isEmpty()) {
                SectionEmpty(chrome, pending = cached == null)
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding =
                        PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp + LocalFloatingBarPadding.current),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "summary") { WarningSummary(courses, Modifier.padding(top = 8.dp)) }
                    itemsIndexed(courses, key = { i, c -> "$i-${c.courseCode}-${c.courseName}" }) { _, c ->
                        CourseAttendanceCard(c)
                    }
                }
            }
        }
    }
}

@Composable
private fun WarningSummary(
    courses: List<CourseAttendance>,
    modifier: Modifier = Modifier,
) {
    val warnings = courses.count { it.warningLevel.isNotBlank() }
    val absences = courses.sumOf { it.absences }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("OVERVIEW", style = Overline, color = GiuTheme.colors.inkMuted)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (warnings > 0) {
                StatusPill(if (warnings == 1) "1 warning" else "$warnings warnings", Tone.Warning)
                Text("Check the courses below.", style = MaterialTheme.typography.bodyMedium)
            } else {
                StatusPill("No warnings", Tone.Success)
                Text(
                    if (absences == 1) "1 absence in total" else "$absences absences in total",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GiuTheme.colors.inkMuted,
                )
            }
        }
    }
}

/**
 * The parser names the levels in words ("First warning", "Course drop (over 25% absence)"); any other text carries its
 * level as a digit ("1st warning", "Level 4"), and no digit counts as level 1.
 */
internal fun warningTone(level: String): Tone? {
    if (level.isBlank()) return null
    val n =
        when {
            level.startsWith("Course drop", ignoreCase = true) -> LEVEL_DANGER
            level.startsWith("Second", ignoreCase = true) -> LEVEL_WARNING
            else -> level.firstOrNull { it.isDigit() }?.digitToInt() ?: 1
        }
    return when {
        n >= LEVEL_DANGER -> Tone.Danger
        n == LEVEL_WARNING -> Tone.Warning
        else -> Tone.Info
    }
}

@Composable
private fun CourseAttendanceCard(c: CourseAttendance) {
    var open by rememberSaveable(c.courseCode, c.courseName) { mutableStateOf(false) }
    val percent = if (c.sessions.isEmpty()) null else (c.absences * PERCENT.toFloat() / c.sessions.size).roundToInt()
    val tone = warningTone(c.warningLevel)
    val look =
        when (tone) {
            Tone.Danger -> GlassDefaults.tinted(GiuTheme.colors.danger)
            Tone.Warning -> GlassDefaults.tinted(GiuTheme.colors.warning)
            else -> GlassDefaults.card()
        }
    GlassSurface(
        Modifier.fillMaxWidth(),
        look = look,
        onClick = if (c.sessions.isEmpty()) null else ({ open = !open }),
        onClickLabel = if (open) "Hide sessions" else "Show sessions",
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    c.courseName.ifBlank { c.courseCode },
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (tone != null) StatusPill(c.warningLevel, tone)
                if (c.sessions.isNotEmpty()) {
                    Icon(
                        if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (open) "Hide sessions" else "Show sessions",
                        tint = GiuTheme.colors.inkMuted,
                    )
                }
            }
            Text(
                if (percent == null) {
                    absenceCount(c.absences)
                } else {
                    "${absenceCount(c.absences)} of ${c.sessions.size} sessions, $percent%"
                },
                style = MaterialTheme.typography.bodyMedium.tabular(),
                color = GiuTheme.colors.inkMuted,
            )
            if (percent != null) AbsenceBar(percent / PERCENT.toFloat(), tone ?: Tone.Success)
            if (open) c.sessions.forEach { SessionRow(it) }
        }
    }
}

/** A thin rounded track in the glass border colour with a fill in the tone colour. */
@Composable
private fun AbsenceBar(
    fraction: Float,
    tone: Tone,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxWidth()
            .height(BAR_HEIGHT_DP.dp)
            .clip(CircleShape)
            .background(GiuTheme.colors.glassBorder),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .clip(CircleShape)
                .background(tone.accent()),
        )
    }
}

@Composable
private fun SessionRow(s: AttendanceSession) {
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            listOfNotNull(s.date?.format(DATE), s.slot.ifBlank { null }).joinToString(", ").ifBlank { "Session" },
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
        )
        val label =
            s.status.name
                .lowercase()
                .replaceFirstChar { it.uppercase() }
        if (s.status == AttendanceStatus.ABSENT) {
            StatusPill(label, Tone.Danger)
        } else {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = GiuTheme.colors.inkMuted)
        }
    }
}

private fun absenceCount(n: Int) = if (n == 1) "1 absence" else "$n absences"
