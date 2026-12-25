package app.giuportal.feature.portal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Grading
import androidx.compose.material.icons.outlined.HowToReg
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.outlined.School
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.giuportal.core.data.sync.SyncEngine
import app.giuportal.core.ui.Banner
import app.giuportal.core.ui.DetailTopBar
import app.giuportal.core.ui.EmptyState
import app.giuportal.core.ui.RefreshableContent
import app.giuportal.core.ui.SecureScreen
import app.giuportal.core.ui.SkeletonCards
import app.giuportal.core.ui.Tone
import app.giuportal.core.ui.UpdatedLine
import app.giuportal.model.PortalSection
import java.time.Instant

private const val SECTION_GAP_DP = 12

internal val PortalSection.label: String
    get() =
        when (this) {
            PortalSection.SCHEDULE -> "Schedule"
            PortalSection.EXAMS -> "Exams"
            PortalSection.GRADES -> "Grades"
            PortalSection.ATTENDANCE -> "Attendance"
            PortalSection.TRANSCRIPT -> "Transcript"
            PortalSection.FINANCIALS -> "Financials"
            PortalSection.EVALUATE -> "Evaluate"
            PortalSection.NOTIFICATIONS -> "Notifications"
        }

internal val PortalSection.icon: ImageVector
    get() =
        when (this) {
            PortalSection.SCHEDULE -> Icons.Outlined.CalendarMonth
            PortalSection.EXAMS -> Icons.Outlined.Quiz
            PortalSection.GRADES -> Icons.Outlined.Grading
            PortalSection.ATTENDANCE -> Icons.Outlined.HowToReg
            PortalSection.TRANSCRIPT -> Icons.Outlined.School
            PortalSection.FINANCIALS -> Icons.Outlined.Payments
            PortalSection.EVALUATE -> Icons.Outlined.RateReview
            PortalSection.NOTIFICATIONS -> Icons.Outlined.Notifications
        }

/** Screens that show grades or money are FLAG_SECURE: no screenshots, blank in recents. */
internal val PortalSection.sensitive: Boolean
    get() = this == PortalSection.GRADES || this == PortalSection.TRANSCRIPT || this == PortalSection.FINANCIALS

/** What a section view needs to show freshness, errors and a way to refresh. */
internal class SectionChrome(
    val section: PortalSection,
    val updated: Instant?,
    val error: String?,
    /** First sync still running with nothing cached: show a skeleton, not the empty state. */
    val loading: Boolean = false,
    val onRefresh: () -> Unit,
)

/**
 * One portal section (Exams, Grades, Transcript, Financials, Evaluate, Notifications) as a full-screen detail page
 * with a back arrow. Schedule and Attendance have their own tabs; asking for them here just shows those screens.
 */
@Composable
fun PortalSectionScreen(
    section: PortalSection,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    vm: PortalViewModel = hiltViewModel(),
) {
    BackHandler(onBack = onBack)
    when (section) {
        PortalSection.SCHEDULE -> ScheduleScreen(modifier)
        PortalSection.ATTENDANCE -> AttendanceScreen(modifier)
        else -> SectionDetail(vm, section, onBack, modifier)
    }
}

@Composable
private fun SectionDetail(
    vm: PortalViewModel,
    section: PortalSection,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val status by vm.status.collectAsStateWithLifecycle()
    val updatedAt by vm.updatedAt.collectAsStateWithLifecycle()
    if (section.sensitive) SecureScreen()
    val chrome =
        SectionChrome(
            section,
            updatedAt[section],
            status.errors[SyncEngine.targetFor(section)],
            loading = section !in updatedAt || (status.running && updatedAt[section] == null),
            onRefresh = { vm.refresh(section) },
        )
    Column(modifier.fillMaxSize()) {
        DetailTopBar(section.label, onBack)
        RefreshableContent(
            status.running,
            onRefresh = chrome.onRefresh,
            modifier = Modifier.weight(1f),
            error = chrome.error,
        ) {
            when (section) {
                PortalSection.EXAMS -> ExamsView(vm, chrome)
                PortalSection.GRADES -> GradesView(vm, chrome)
                PortalSection.TRANSCRIPT -> TranscriptView(vm, chrome)
                PortalSection.FINANCIALS -> FinancialsView(vm, chrome)
                PortalSection.EVALUATE -> EvaluateView(vm, chrome)
                PortalSection.NOTIFICATIONS -> NotificationsView(vm, chrome)
                else -> Unit
            }
        }
    }
}

/** Scrolling content for a section, with the "Updated …" line (or the sync error) on top. */
@Composable
internal fun SectionList(
    chrome: SectionChrome,
    extraBottom: Dp = 0.dp,
    content: LazyListScope.() -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp + extraBottom),
        verticalArrangement = Arrangement.spacedBy(SECTION_GAP_DP.dp),
    ) {
        item(key = "updated") { UpdatedLine(chrome.updated, chrome.error) }
        content()
    }
}

private fun PortalSection.emptyCopy(): Pair<String, String> =
    when (this) {
        PortalSection.SCHEDULE -> {
            "No classes yet" to
                "Your weekly timetable will appear here once it has synced from the portal."
        }

        PortalSection.EXAMS -> {
            "No exams yet" to
                "Exam dates, halls and seats will appear here once the portal lists them."
        }

        PortalSection.GRADES -> {
            "No grades yet" to
                "Graded items for each course will appear here once the portal publishes them."
        }

        PortalSection.ATTENDANCE -> {
            "No attendance yet" to
                "Absences and warnings for each course will appear here once they sync."
        }

        PortalSection.TRANSCRIPT -> {
            "No transcript yet" to
                "Your semesters and GPA will appear here once they sync from the portal."
        }

        PortalSection.FINANCIALS -> {
            "No payments yet" to
                "Payment orders and balances will appear here once the portal lists them."
        }

        PortalSection.EVALUATE -> {
            "Nothing to evaluate" to
                "Courses waiting for your evaluation will appear here when the portal opens them."
        }

        PortalSection.NOTIFICATIONS -> {
            "No notifications yet" to
                "Messages from the portal will appear here as they arrive."
        }
    }

/** Empty state with the section icon and the action that fills it. */
@Composable
internal fun SectionEmpty(
    chrome: SectionChrome,
    /** The view's cached copy hasn't arrived yet. */
    pending: Boolean = false,
) {
    // A fetch time without data means the saved copy is still being decoded, not that there is none.
    if (chrome.loading || (pending && chrome.updated != null)) {
        SkeletonCards()
        return
    }
    val (title, body) = chrome.section.emptyCopy()
    Column(Modifier.fillMaxSize()) {
        chrome.error?.let { Banner(it, Tone.Danger, Modifier.padding(horizontal = 16.dp)) }
        EmptyState(
            chrome.section.icon,
            title,
            body,
            modifier = Modifier.weight(1f),
            actionLabel = "Refresh now",
            onAction = chrome.onRefresh,
        )
    }
}
