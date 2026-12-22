package app.giuportal.feature.portal

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.CalendarViewWeek
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.ViewDay
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.giuportal.core.data.settings.ScheduleView
import app.giuportal.core.data.sync.SyncEngine
import app.giuportal.core.ui.BoardPanel
import app.giuportal.core.ui.GlassDefaults
import app.giuportal.core.ui.GlassIconButton
import app.giuportal.core.ui.GlassSheet
import app.giuportal.core.ui.GlassSurface
import app.giuportal.core.ui.LocalFloatingBarPadding
import app.giuportal.core.ui.LocalShowErrors
import app.giuportal.core.ui.PillChip
import app.giuportal.core.ui.PrimaryButton
import app.giuportal.core.ui.RefreshableContent
import app.giuportal.core.ui.ScreenHeader
import app.giuportal.core.ui.SessionKind
import app.giuportal.core.ui.SessionKindTag
import app.giuportal.core.ui.StatusPill
import app.giuportal.core.ui.Tone
import app.giuportal.core.ui.UpdatedLine
import app.giuportal.core.ui.colors
import app.giuportal.core.ui.relativeTime
import app.giuportal.core.ui.rememberFeedback
import app.giuportal.core.ui.rememberHaptics
import app.giuportal.core.ui.rememberReducedMotion
import app.giuportal.core.ui.sessionKindOf
import app.giuportal.core.ui.theme.GiuTheme
import app.giuportal.core.ui.theme.tabular
import app.giuportal.model.DisplaySlot
import app.giuportal.model.PortalSection
import app.giuportal.model.ScheduleMath
import app.giuportal.model.SlotTime
import app.giuportal.model.SlotTimings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val CellHeight = 64.dp
private val GridMargin = 8.dp
private val DayColumnWidth = 44.dp
private val MIN_CELL_WIDTH = 40.dp
private val CardRadius = 16.dp
private val DashLength = 6.dp
private val EditButtonTouch = 48.dp
private val EditButtonSize = 32.dp
private val CLOCK = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
private val CLOCK_SHORT = DateTimeFormatter.ofPattern("h:mm", Locale.ENGLISH)
private val LONG_DATE = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)
private const val SOON_MINUTES = 15L
private const val MS_PER_MINUTE = 60_000L
private const val MS_PER_SECOND = 1000L
private const val NANOS_PER_MS = 1_000_000L
private const val TICK_PADDING_MS = 50L
private const val MINUTES_PER_HOUR = 60
private const val DAYS_IN_WEEK = 7
private const val MAX_FONT_SCALE = 2f
private const val TODAY_TINT_ALPHA = 0.08f
private const val KIND_TINT_ALPHA = 0.16f
private const val DISABLED_ALPHA = 0.4f
private const val COMPACT_FONT_SCALE = 1.5f
private const val END_TIME_ALPHA = 0.7f
private const val SHORT_TITLE_CHARS = 6

/**
 * Schedule tab: your classes day by day (swipe the days or tap a day pill) or as the whole week grid, with the user's
 * local edits applied. The day view marks what is running now; the grid shows periods across the top and days down the
 * side and always fits the screen width. Tap a class for details and Edit; tap a free slot or an empty cell to add a
 * class. [active] is true while this pager page is the one on screen (the first-run guide waits for it).
 */
@Composable
fun ScheduleScreen(
    modifier: Modifier = Modifier,
    active: Boolean = true,
    vm: ScheduleViewModel = hiltViewModel(),
) {
    val status by vm.status.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()
    val timings by vm.timings.collectAsStateWithLifecycle()
    val guideSeen by vm.guideSeen.collectAsStateWithLifecycle()
    val scheduleView by vm.scheduleView.collectAsStateWithLifecycle()
    val updated = data?.fetchedAt
    val error = status.errors[SyncEngine.targetFor(PortalSection.SCHEDULE)]
    val chrome =
        SectionChrome(
            PortalSection.SCHEDULE,
            updated,
            error,
            loading = data == null || (status.running && updated == null),
        ) {
            vm.refresh()
        }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val feedback = rememberFeedback()
    val haptics = rememberHaptics()

    // Minute-resolution clock; also re-read on resume so a day change while away is picked up at once.
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            val t = LocalDateTime.now()
            now = t
            delay(MS_PER_MINUTE - (t.second * MS_PER_SECOND + t.nano / NANOS_PER_MS) + TICK_PADDING_MS)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { now = LocalDateTime.now() }

    val today = now.toLocalDate()
    // After this week's last class, both views show the week of the next one (every-other-week classes differ).
    val shownDate = remember(data, today) { data?.let { ScheduleMath.shownDate(it.slots, it.edits, today) } ?: today }
    val nextWeek = shownDate != today
    val week = remember(data, shownDate) { data?.let { ScheduleMath.apply(it.slots, it.edits, shownDate) }.orEmpty() }
    val days = remember(week) { teachingDays(week) }
    // The cell being edited, saved so turning the phone keeps the sheet and what was typed in it.
    var editingDay by rememberSaveable { mutableStateOf<DayOfWeek?>(null) }
    var editingSlot by rememberSaveable { mutableStateOf(0) }
    val editing =
        editingDay?.let { day ->
            data?.let { all ->
                CellTarget(
                    day,
                    editingSlot,
                    all.slots.filter { it.day == day && it.slot == editingSlot },
                    all.edits.firstOrNull { it.day == day && it.slot == editingSlot },
                )
            }
        }
    var detail by remember { mutableStateOf<List<DisplaySlot>?>(null) }
    var showGuide by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }

    val showErrors = LocalShowErrors.current

    fun share() {
        if (sharing || week.isEmpty()) return
        sharing = true
        scope.launch {
            var bitmap: Bitmap? = null
            try {
                bitmap = withContext(Dispatchers.Default) { ScheduleImage.render(context, week, timings, shownDate) }
                val file = vm.writeShareImage(bitmap)
                val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
                val send =
                    Intent(Intent.ACTION_SEND)
                        .setType("image/png")
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                send.clipData = ClipData.newRawUri(null, uri)
                context.startActivity(Intent.createChooser(send, "Share your week"))
            } catch (_: ActivityNotFoundException) {
                if (showErrors) feedback.show("No app on this phone can share pictures.", Tone.Danger)
            } catch (_: IOException) {
                // Storage full or unwritable. These run in a composition scope with no handler, so uncaught = crash.
                if (showErrors) feedback.show("Couldn't prepare the picture.", Tone.Danger)
            } catch (_: IllegalArgumentException) {
                if (showErrors) feedback.show("Couldn't prepare the picture.", Tone.Danger)
            } catch (_: SecurityException) {
                if (showErrors) feedback.show("Couldn't prepare the picture.", Tone.Danger)
            } catch (_: OutOfMemoryError) {
                if (showErrors) feedback.show("Couldn't prepare the picture.", Tone.Danger)
            } finally {
                bitmap?.recycle()
                sharing = false
            }
        }
    }

    fun editCell(
        day: DayOfWeek,
        slot: Int,
    ) {
        editingSlot = slot
        editingDay = day
    }

    // With nothing to page through (an empty week) the grid is the only view that can add a class.
    val dayView = scheduleView == ScheduleView.DAY && days.isNotEmpty()

    Column(modifier.fillMaxSize()) {
        ScreenHeader(
            "Schedule",
            subtitle = "${now.format(LONG_DATE)}, updated ${relativeTime(updated)}",
            actions = {
                GlassIconButton(
                    icon = if (dayView) Icons.Outlined.CalendarViewWeek else Icons.Outlined.ViewDay,
                    contentDescription = if (dayView) "Show week grid" else "Show day view",
                    onClick = { vm.setScheduleView(if (dayView) ScheduleView.WEEK else ScheduleView.DAY) },
                )
                GlassIconButton(
                    icon = Icons.Outlined.IosShare,
                    contentDescription = "Share schedule as a picture",
                    onClick = ::share,
                    modifier = Modifier.alpha(if (week.isNotEmpty() && !sharing) 1f else DISABLED_ALPHA),
                )
            },
        )
        // With nothing cached, the empty state shows the error itself.
        if (error != null && showErrors && week.isNotEmpty()) {
            UpdatedLine(updated, error, Modifier.padding(horizontal = 16.dp))
        }
        RefreshableContent(
            status.running,
            onRefresh = chrome.onRefresh,
            modifier = Modifier.weight(1f),
            error = error,
        ) {
            val all = data
            if (all == null || (all.slots.isEmpty() && all.edits.isEmpty())) {
                SectionEmpty(chrome)
            } else if (dayView) {
                DayView(
                    days = days,
                    slots = week,
                    timings = timings,
                    now = now,
                    nextWeek = nextWeek,
                    onShow = { detail = it },
                    onEdit = ::editCell,
                    onHelp = { showGuide = true },
                )
            } else {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    NowCard(week, timings, now, nextWeek, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                    WeekGrid(week, timings, now, nextWeek, onShow = { detail = it }, onEditCell = ::editCell)
                    HelpLink({ showGuide = true }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                    FloatingBarSpacer()
                }
            }
        }
    }

    val firstRun = active && !guideSeen && week.isNotEmpty()
    if (showGuide || firstRun) {
        ScheduleGuideSheet {
            showGuide = false
            vm.markGuideSeen()
        }
    }
    detail?.let { sessions ->
        SessionSheet(
            sessions,
            timings,
            onEdit = {
                detail = null
                editCell(sessions.first().day, sessions.first().slot)
            },
        ) { detail = null }
    }
    editing?.let { target ->
        SlotEditSheet(
            target = target,
            timeLabel = timings.slots.getOrNull(target.slot - 1)?.range(),
            today = today,
            onSave = { edit ->
                vm.save(edit)
                haptics.confirm()
                feedback.show("Saved on this phone")
                editingDay = null
            },
            onRemove = {
                val previous = target.edit
                vm.remove(target.day, target.slot)
                haptics.confirm()
                feedback.show(
                    if (target.portal.isEmpty()) "Class deleted" else "Back to the portal's version",
                    actionLabel = previous?.let { "Undo" },
                    onAction = previous?.let { p -> { vm.save(p) } },
                )
                editingDay = null
            },
            onDismiss = { editingDay = null },
        )
    }
}

private fun SlotTime.range(): String = "${start.format(CLOCK_SHORT)}–${end.format(CLOCK_SHORT)}"

private fun SlotTime.rangeLong(): String = "${start.format(CLOCK)} to ${end.format(CLOCK)}"

/** Course code for portal classes (short enough for a cell); the user's own title for renamed or added ones. */
internal fun DisplaySlot.cellLabel(): String {
    val p = portal ?: return title
    val renamed = title != p.portalTitle()
    return if (renamed) title else p.courseCode.ifBlank { p.courseName.take(SHORT_TITLE_CHARS) }
}

/** Days that have at least one class, in teaching-week order (extra days such as Friday last). */
private fun teachingDays(slots: List<DisplaySlot>): List<DayOfWeek> {
    val present = slots.map { it.day }.toSet()
    return (ScheduleMath.WEEK + present.filter { it !in ScheduleMath.WEEK }).filter { it in present }
}

/** Index of today in [days], or of the next teaching day after it. */
private fun initialDayIndex(
    days: List<DayOfWeek>,
    today: DayOfWeek,
): Int {
    for (offset in 0 until DAYS_IN_WEEK) {
        val i = days.indexOf(today.plus(offset.toLong()))
        if (i >= 0) return i
    }
    return 0
}

private fun periodCount(
    slots: List<DisplaySlot>,
    timings: SlotTimings,
): Int = maxOf(timings.slots.size, slots.maxOfOrNull { it.slot } ?: 0).coerceAtLeast(1)

/** Empty space at the bottom of a tab's scrolling content so the last row can clear the floating tab bar. */
@Composable
private fun FloatingBarSpacer() {
    Spacer(Modifier.height(LocalFloatingBarPadding.current + 24.dp))
}

/** Opens the first-run guide again (the header has no room for a third button). */
@Composable
private fun HelpLink(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.AutoMirrored.Outlined.HelpOutline,
            contentDescription = null,
            tint = GiuTheme.colors.inkMuted,
            modifier = Modifier.size(18.dp),
        )
        Text(
            "How the schedule works",
            style = MaterialTheme.typography.bodySmall,
            color = GiuTheme.colors.inkMuted,
        )
    }
}

// ---------------------------------------------------------------- Day view

/**
 * One page per teaching day under a row of day pills; the pills and the pager follow each other. Starts on today (or
 * the next teaching day).
 */
@Composable
private fun DayView(
    days: List<DayOfWeek>,
    slots: List<DisplaySlot>,
    timings: SlotTimings,
    now: LocalDateTime,
    nextWeek: Boolean,
    onShow: (List<DisplaySlot>) -> Unit,
    onEdit: (DayOfWeek, Int) -> Unit,
    onHelp: () -> Unit,
) {
    val reduced = rememberReducedMotion()
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = initialDayIndex(days, now.dayOfWeek)) { days.size }
    val pillState = rememberLazyListState()
    val selected = pagerState.currentPage.coerceIn(0, days.lastIndex)
    LaunchedEffect(selected) {
        if (reduced) pillState.scrollToItem(selected) else pillState.animateScrollToItem(selected)
    }
    val periods = periodCount(slots, timings)

    Column(Modifier.fillMaxSize()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            state = pillState,
        ) {
            itemsIndexed(days, key = { _, d -> d }) { i, d ->
                PillChip(
                    label = d.getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
                    selected = i == selected,
                    onClick = {
                        scope.launch {
                            if (reduced) pagerState.scrollToPage(i) else pagerState.animateScrollToPage(i)
                        }
                    },
                )
            }
        }
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            pageSpacing = 16.dp,
            key = { days.getOrNull(it) ?: it },
        ) { page ->
            val day = days.getOrNull(page) ?: return@HorizontalPager
            DayPage(day, slots, periods, timings, now, nextWeek, onShow, onEdit, onHelp)
        }
    }
}

@Composable
private fun DayPage(
    day: DayOfWeek,
    slots: List<DisplaySlot>,
    periods: Int,
    timings: SlotTimings,
    now: LocalDateTime,
    nextWeek: Boolean,
    onShow: (List<DisplaySlot>) -> Unit,
    onEdit: (DayOfWeek, Int) -> Unit,
    onHelp: () -> Unit,
) {
    val byPeriod = remember(slots, day) { slots.filter { it.day == day }.groupBy { it.slot } }
    val time = now.toLocalTime()
    val currentPeriod = timings.slots.indexOfFirst { ScheduleMath.isRunning(it, time) } + 1
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            day.getDisplayName(TextStyle.FULL, Locale.ENGLISH),
            Modifier.fillMaxWidth().padding(top = 4.dp).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
            color = GiuTheme.colors.signalText,
            textAlign = TextAlign.Center,
        )
        for (period in 1..periods) {
            val sessions = byPeriod[period].orEmpty()
            val range = timings.slots.getOrNull(period - 1)?.range()
            if (sessions.isEmpty()) {
                FreeCard(period, range) { onEdit(day, period) }
            } else {
                val running = !nextWeek && day == now.dayOfWeek && period == currentPeriod
                sessions.forEach { session ->
                    SlotCard(
                        period = period,
                        session = session,
                        range = range,
                        running = running,
                        onShow = { onShow(sessions) },
                        onEdit = { onEdit(day, period) },
                    )
                }
            }
        }
        HelpLink(onHelp)
        FloatingBarSpacer()
    }
}

/** A dashed outline over the card in [color] (edited, or a quiz or exam note); nothing when [color] is null. */
private fun Modifier.dashedBorder(color: Color?): Modifier =
    if (color == null) {
        this
    } else {
        drawWithContent {
            drawContent()
            val stroke = 1.5.dp.toPx()
            val dash = DashLength.toPx()
            drawRoundRect(
                color = color,
                topLeft = Offset(stroke / 2, stroke / 2),
                size = Size(size.width - stroke, size.height - stroke),
                cornerRadius = CornerRadius(CardRadius.toPx()),
                style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash))),
            )
        }
    }

private fun String.mentionsAssessment(): Boolean =
    contains("quiz", ignoreCase = true) || contains("exam", ignoreCase = true)

@Composable
private fun SlotCard(
    period: Int,
    session: DisplaySlot,
    range: String?,
    running: Boolean,
    onShow: () -> Unit,
    onEdit: () -> Unit,
) {
    val c = GiuTheme.colors
    val kind = sessionKindOf(session.type.name)
    val note = session.note
    val dash =
        when {
            kind == SessionKind.Quiz || note?.mentionsAssessment() == true -> c.danger
            session.edited || note != null -> c.signalText
            else -> null
        }
    val p = session.portal
    val extras =
        listOfNotNull(note?.let { "Note: $it" }, "Every other week".takeIf { session.biweekly }).joinToString(" · ")
    GlassSurface(
        Modifier.fillMaxWidth().dashedBorder(dash),
        look = if (running) GlassDefaults.tinted(c.signal) else GlassDefaults.card(),
        onClick = onShow,
        onClickLabel = "Show details",
    ) {
        Column(Modifier.padding(top = 4.dp, bottom = 14.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Slot $period", style = MaterialTheme.typography.titleSmall, color = c.signalText)
                if (running) StatusPill("Now", Tone.Signal)
                Text(
                    range.orEmpty(),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = c.inkMuted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                )
                SessionKindTag(kind)
                EditButton(period, onEdit)
            }
            HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = c.glassBorder)
            Text(
                session.title,
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (extras.isNotEmpty()) {
                Text(
                    extras,
                    Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = c.inkMuted,
                    textAlign = TextAlign.Center,
                )
            }
            val group = p?.group.orEmpty()
            val code = p?.courseCode.orEmpty()
            if (group.isNotBlank() || code.isNotBlank() || session.location.isNotBlank()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
                    MetaText(group, TextAlign.Start, Modifier.weight(1f))
                    MetaText(code, TextAlign.Center, Modifier.weight(1f))
                    MetaText(session.location, TextAlign.End, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun MetaText(
    text: String,
    align: TextAlign,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        modifier,
        style = MaterialTheme.typography.bodySmall,
        color = GiuTheme.colors.inkMuted,
        textAlign = align,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** A 32dp circle with a pencil, outlined in marigold, inside a 48dp touch target. */
@Composable
private fun EditButton(
    period: Int,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(EditButtonTouch)
            .clickable(onClickLabel = "Edit", role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(EditButtonSize).border(1.dp, GiuTheme.colors.signalText, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.Edit,
                contentDescription = "Edit slot $period",
                tint = GiuTheme.colors.signalText,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun FreeCard(
    period: Int,
    range: String?,
    onClick: () -> Unit,
) {
    val c = GiuTheme.colors
    GlassSurface(
        Modifier.fillMaxWidth(),
        onClick = onClick,
        onClickLabel = "Add a class",
    ) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Slot $period", style = MaterialTheme.typography.titleSmall, color = c.signalText)
                Text(
                    range.orEmpty(),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = c.inkMuted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
                StatusPill("Free", Tone.Neutral)
            }
            Text(
                "Free",
                Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.titleMedium,
                color = c.inkFaint,
                textAlign = TextAlign.Center,
            )
        }
    }
}

// ---------------------------------------------------------------- Now card (week view)

private enum class NowState { Running, NextToday, Later }

private class NowInfo(
    val state: NowState,
    val slot: DisplaySlot,
    val time: SlotTime,
    val day: DayOfWeek,
)

private fun findNow(
    slots: List<DisplaySlot>,
    timings: SlotTimings,
    now: LocalDateTime,
    nextWeek: Boolean,
): NowInfo? {
    fun timed(day: DayOfWeek) =
        slots
            .filter { it.day == day }
            .mapNotNull { s -> timings.slots.getOrNull(s.slot - 1)?.let { s to it } }
            .sortedBy { it.second.start }
    val time = now.toLocalTime()
    // Next week's classes on today's weekday are a week away, not today's.
    val today = if (nextWeek) emptyList() else timed(now.dayOfWeek)
    today.firstOrNull { (_, t) -> ScheduleMath.isRunning(t, time) }?.let { (s, t) ->
        return NowInfo(NowState.Running, s, t, now.dayOfWeek)
    }
    today.firstOrNull { (_, t) -> t.start > time }?.let { (s, t) ->
        return NowInfo(NowState.NextToday, s, t, now.dayOfWeek)
    }
    for (offset in 1..DAYS_IN_WEEK) {
        val day = now.dayOfWeek.plus(offset.toLong())
        timed(day).firstOrNull()?.let { (s, t) -> return NowInfo(NowState.Later, s, t, day) }
    }
    return null
}

@Composable
private fun NowCard(
    slots: List<DisplaySlot>,
    timings: SlotTimings,
    now: LocalDateTime,
    nextWeek: Boolean,
    modifier: Modifier = Modifier,
) {
    val info = remember(slots, timings, now, nextWeek) { findNow(slots, timings, now, nextWeek) }
    BoardPanel(modifier) {
        if (info == null) {
            Text("No classes this week", style = MaterialTheme.typography.titleLarge)
            Text(
                "Nothing on your timetable has a time yet. Pull down to refresh.",
                style = MaterialTheme.typography.bodyMedium,
                color = GiuTheme.colors.inkMuted,
            )
            return@BoardPanel
        }
        val time = now.toLocalTime()
        when (info.state) {
            NowState.Running -> {
                StatusPill("Now, ends ${minutesLabel(Duration.between(time, info.time.end))}", Tone.Signal)
            }

            NowState.NextToday -> {
                val wait = Duration.between(time, info.time.start)
                if (wait.toMinutes() <= SOON_MINUTES) {
                    StatusPill("Starts ${minutesLabel(wait)}", Tone.Signal)
                } else {
                    BoardNote("Next, starts ${minutesLabel(wait)}")
                }
            }

            NowState.Later -> {
                BoardNote("No more classes today")
                val tomorrow = info.day == now.dayOfWeek.plus(1)
                val dayName = if (tomorrow) "Tomorrow" else info.day.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
                BoardNote("$dayName, ${info.time.start.format(CLOCK)}", Modifier.padding(top = 2.dp))
            }
        }
        Row(
            Modifier.padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                info.slot.slot.toString(),
                style = MaterialTheme.typography.displayLarge.tabular(),
                color = GiuTheme.colors.signalText,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(info.slot.title, style = MaterialTheme.typography.titleLarge)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SessionKindTag(sessionKindOf(info.slot.type.name))
                    if (info.slot.location.isNotBlank()) {
                        Text(
                            info.slot.location,
                            style = MaterialTheme.typography.bodyMedium,
                            color = GiuTheme.colors.inkMuted,
                        )
                    }
                }
                Text(
                    info.time.range(),
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    color = GiuTheme.colors.inkMuted,
                )
                info.slot.note?.let { BoardNote(it) }
            }
        }
    }
}

@Composable
private fun BoardNote(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        modifier,
        style = MaterialTheme.typography.labelMedium.tabular(),
        color = GiuTheme.colors.inkMuted,
    )
}

/** "in 40 min" or "in 1 h 20 min". */
private fun minutesLabel(d: Duration): String {
    val m = d.toMinutes().coerceAtLeast(0)
    return when {
        m < 1 -> "in under a minute"
        m < MINUTES_PER_HOUR -> "in $m min"
        m % MINUTES_PER_HOUR == 0L -> "in ${m / MINUTES_PER_HOUR} h"
        else -> "in ${m / MINUTES_PER_HOUR} h ${m % MINUTES_PER_HOUR} min"
    }
}

// ---------------------------------------------------------------- Week grid

@Composable
private fun WeekGrid(
    slots: List<DisplaySlot>,
    timings: SlotTimings,
    now: LocalDateTime,
    nextWeek: Boolean,
    onShow: (List<DisplaySlot>) -> Unit,
    onEditCell: (DayOfWeek, Int) -> Unit,
) {
    val fontScale = LocalDensity.current.fontScale.coerceIn(1f, MAX_FONT_SCALE)
    val rowHeight = CellHeight * fontScale
    val periods = periodCount(slots, timings)
    val days = ScheduleMath.WEEK + slots.map { it.day }.distinct().filter { it !in ScheduleMath.WEEK }
    val byCell = remember(slots) { slots.groupBy { it.day to it.slot } }
    val time = now.toLocalTime()
    val currentPeriod = timings.slots.indexOfFirst { ScheduleMath.isRunning(it, time) } + 1
    val compact = fontScale >= COMPACT_FONT_SCALE

    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        val cellWidth = ((maxWidth - DayColumnWidth - GridMargin * 2) / periods).coerceAtLeast(MIN_CELL_WIDTH)
        Column(Modifier.padding(horizontal = GridMargin)) {
            Row(Modifier.height(IntrinsicSize.Min)) {
                Box(Modifier.width(DayColumnWidth).fillMaxHeight())
                for (p in 1..periods) {
                    PeriodHeader(
                        p,
                        timings.slots.getOrNull(p - 1),
                        p == currentPeriod,
                        Modifier.width(cellWidth).fillMaxHeight(),
                    )
                }
            }
            days.forEach { day ->
                val today = day == now.dayOfWeek
                Row(Modifier.height(IntrinsicSize.Min)) {
                    DayLabel(
                        day,
                        isToday = today,
                        Modifier.width(DayColumnWidth).heightIn(min = rowHeight).fillMaxHeight(),
                    )
                    for (p in 1..periods) {
                        val sessions = byCell[day to p].orEmpty()
                        val running = !nextWeek && today && p == currentPeriod && sessions.isNotEmpty()
                        SessionCell(
                            day,
                            p,
                            sessions,
                            timings.slots.getOrNull(p - 1),
                            today,
                            running,
                            compact,
                            Modifier.width(cellWidth).heightIn(min = rowHeight).fillMaxHeight(),
                        ) { if (sessions.isEmpty()) onEditCell(day, p) else onShow(sessions) }
                    }
                }
            }
        }
    }
}

@Composable
private fun gridLine() = BorderStroke(0.5.dp, GiuTheme.colors.glassBorder)

@Composable
private fun DayLabel(
    day: DayOfWeek,
    isToday: Boolean,
    modifier: Modifier = Modifier,
) {
    val c = GiuTheme.colors
    val bg = if (isToday) c.signal.copy(alpha = KIND_TINT_ALPHA) else c.glassFill
    val fg = if (isToday) c.signalText else MaterialTheme.colorScheme.onSurface
    val name = day.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    Box(
        modifier
            .background(bg)
            .border(gridLine())
            .semantics { contentDescription = if (isToday) "$name, today" else name },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            day.getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
            style = if (isToday) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun PeriodHeader(
    period: Int,
    time: SlotTime?,
    current: Boolean,
    modifier: Modifier = Modifier,
) {
    val c = GiuTheme.colors
    val bg = if (current) c.signal.copy(alpha = KIND_TINT_ALPHA) else c.glassFill
    val fg = if (current) c.signalText else MaterialTheme.colorScheme.onSurface
    Column(
        modifier
            .background(bg)
            .border(gridLine())
            .padding(vertical = 6.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "Period $period" + (time?.let { ", ${it.rangeLong()}" } ?: "")
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(period.toString(), style = MaterialTheme.typography.titleLarge.tabular(), color = fg, maxLines = 1)
        if (time != null) {
            Text(
                time.start.format(CLOCK_SHORT),
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = fg,
                maxLines = 1,
            )
            Text(
                time.end.format(CLOCK_SHORT),
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = fg.copy(alpha = END_TIME_ALPHA),
                maxLines = 1,
            )
        }
    }
}

private fun SessionKind.badge(): String =
    when (this) {
        SessionKind.Lecture -> "L"
        SessionKind.Tutorial -> "T"
        SessionKind.Lab -> "Lab"
        SessionKind.Quiz -> "Q"
        SessionKind.Other -> "?"
    }

@Composable
private fun SessionCell(
    day: DayOfWeek,
    period: Int,
    sessions: List<DisplaySlot>,
    time: SlotTime?,
    today: Boolean,
    running: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = GiuTheme.colors
    val tint: Color = if (today) c.signal.copy(alpha = TODAY_TINT_ALPHA) else Color.Transparent
    val first = sessions.firstOrNull()
    if (first == null) {
        val free = day.getDisplayName(TextStyle.FULL, Locale.ENGLISH) + ", period $period, free"
        Box(
            modifier
                .background(c.glassFill)
                .background(tint)
                .border(gridLine())
                .clickable(onClickLabel = "Add a class", onClick = onClick)
                .clearAndSetSemantics { contentDescription = free },
        )
        return
    }
    val kind = sessionKindOf(first.type.name)
    val (accent, _) = kind.colors()
    val description =
        buildString {
            append(day.getDisplayName(TextStyle.FULL, Locale.ENGLISH)).append(", period ").append(period)
            time?.let { append(", ").append(it.rangeLong()) }
            append(". ").append(first.title).append(", ").append(kind.label)
            if (first.location.isNotBlank()) append(", room ").append(first.location)
            first.note?.let { append(". Note: ").append(it) }
            if (first.biweekly) append(". Every other week")
            if (running) append(". Happening now")
            if (sessions.size > 1) append(". ${sessions.size - 1} more in this slot")
        }
    val outline = if (running) Modifier.border(2.dp, c.signalText) else Modifier
    Column(
        modifier
            .background(c.glassFill)
            .background(accent.copy(alpha = KIND_TINT_ALPHA))
            .border(gridLine())
            .then(outline)
            .clickable(onClickLabel = "Show details", onClick = onClick)
            .clearAndSetSemantics { contentDescription = description }
            .padding(horizontal = 3.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Text(
            first.cellLabel(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = accent,
            textAlign = TextAlign.Center,
            maxLines = if (compact) 1 else 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (first.location.isNotBlank()) {
            Text(
                first.location + if (sessions.size > 1) " +${sessions.size - 1}" else "",
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            when {
                running -> "Now"
                first.note != null -> "Note"
                else -> kind.badge()
            },
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (running) c.signalText else accent,
            maxLines = 1,
        )
    }
}

@Composable
private fun SessionSheet(
    sessions: List<DisplaySlot>,
    timings: SlotTimings,
    onEdit: () -> Unit,
    onDismiss: () -> Unit,
) {
    GlassSheet(onDismissRequest = onDismiss, title = "Class details") {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            sessions.forEach { s ->
                val p = s.portal
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(s.title, style = MaterialTheme.typography.titleLarge)
                    SessionKindTag(sessionKindOf(s.type.name))
                    val time = timings.slots.getOrNull(s.slot - 1)
                    val whenText =
                        s.day.getDisplayName(TextStyle.FULL, Locale.ENGLISH) + ", period ${s.slot}" +
                            (time?.let { ", ${it.range()}" } ?: "")
                    DetailLine("When", whenText)
                    if (s.biweekly) DetailLine("Repeats", "Every other week")
                    if (s.location.isNotBlank()) DetailLine("Room", s.location)
                    s.note?.let { DetailLine("Note", it) }
                    if (p != null) {
                        if (p.group.isNotBlank()) DetailLine("Group", p.group)
                        if (p.staff.isNotBlank()) DetailLine("Staff", p.staff)
                        if (p.courseName.isNotBlank() &&
                            p.courseCode.isNotBlank()
                        ) {
                            DetailLine("Course code", p.courseCode)
                        }
                    }
                    if (s.edited) {
                        Text(
                            if (p == null) "Added by you on this phone" else "Edited on this phone",
                            style = MaterialTheme.typography.bodySmall,
                            color = GiuTheme.colors.inkMuted,
                        )
                    }
                }
            }
            PrimaryButton(
                text = "Edit",
                onClick = onEdit,
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Outlined.Edit,
            )
        }
    }
}

@Composable
private fun DetailLine(
    label: String,
    value: String,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            label,
            Modifier.width(88.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = GiuTheme.colors.inkMuted,
        )
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}
