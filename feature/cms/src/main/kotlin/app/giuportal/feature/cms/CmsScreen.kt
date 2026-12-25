package app.giuportal.feature.cms

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.TextSnippet
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.PlaylistAddCheck
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.giuportal.core.data.db.DownloadEntity
import app.giuportal.core.ui.ALLOWED_HOSTS
import app.giuportal.core.ui.DetailTopBar
import app.giuportal.core.ui.EmptyState
import app.giuportal.core.ui.ExternalLinkDialog
import app.giuportal.core.ui.GlassIconButton
import app.giuportal.core.ui.GlassSurface
import app.giuportal.core.ui.ListReorder
import app.giuportal.core.ui.LoadingRows
import app.giuportal.core.ui.LocalFloatingBarPadding
import app.giuportal.core.ui.LocalShowErrors
import app.giuportal.core.ui.RefreshableContent
import app.giuportal.core.ui.ReorderControls
import app.giuportal.core.ui.ScreenHeader
import app.giuportal.core.ui.SectionHeader
import app.giuportal.core.ui.StatusPill
import app.giuportal.core.ui.SwipeAction
import app.giuportal.core.ui.SwipeActionRow
import app.giuportal.core.ui.Tone
import app.giuportal.core.ui.hostOf
import app.giuportal.core.ui.openCustomTab
import app.giuportal.core.ui.relativeTime
import app.giuportal.core.ui.rememberHaptics
import app.giuportal.core.ui.reorderGestures
import app.giuportal.core.ui.reorderItem
import app.giuportal.core.ui.swipeSemantics
import app.giuportal.core.ui.theme.GiuTheme
import app.giuportal.model.CmsCourse
import app.giuportal.model.CmsItem
import app.giuportal.model.CmsItemKind
import app.giuportal.model.ListOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.IOException

private const val LONG_DESCRIPTION = 200
private const val BYTES_PER_KB = 1_000L
private const val BYTES_PER_MB = 1_000_000L
private const val TINT_ALPHA = 0.12f
private val CARD_GAP = 12.dp

@Composable
fun CmsScreen(
    modifier: Modifier = Modifier,
    /** False while the pager has this tab built but off screen, or the menu covers it: Back isn't ours then. */
    active: Boolean = true,
    viewModel: CmsViewModel = hiltViewModel(),
) {
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val viewer by viewModel.viewer.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val showErrors = LocalShowErrors.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(message) {
        val m = message ?: return@LaunchedEffect
        if (!showErrors && m.isError) {
            viewModel.clearMessage()
            return@LaunchedEffect
        }
        val result =
            snackbar.showSnackbar(
                m.text,
                actionLabel = if (m.retry != null) m.actionLabel else null,
                duration = if (m.retry != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
        viewModel.clearMessage()
        if (result == SnackbarResult.ActionPerformed) m.retry?.invoke()
    }

    // Each level keeps its scroll position and what was expanded while another covers it.
    val screens = rememberSaveableStateHolder()

    Box(modifier.fillMaxSize()) {
        val v = viewer
        val course = selected
        when {
            v != null -> {
                BackHandler(enabled = active) { viewModel.view(null) }
                ViewerScreen(v, viewModel, onClose = { viewModel.view(null) })
            }

            course != null -> {
                BackHandler(enabled = active) { viewModel.close() }
                screens.SaveableStateProvider("course-${course.seasonId}-${course.id}") {
                    CourseScreen(course, viewModel, scope, onView = viewModel::view)
                }
            }

            else -> {
                screens.SaveableStateProvider("list") { CourseList(viewModel) }
            }
        }
        SnackbarHost(
            snackbar,
            Modifier.align(Alignment.BottomCenter).padding(bottom = LocalFloatingBarPadding.current).padding(16.dp),
        )
    }
}

@Composable
private fun CourseList(vm: CmsViewModel) {
    val home by vm.home.collectAsStateWithLifecycle()
    val semesters by vm.semesters.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val refreshError by vm.refreshError.collectAsStateWithLifecycle()
    val listChecked by vm.listChecked.collectAsStateWithLifecycle()
    val counts = home?.value?.unseenCounts.orEmpty()
    val active = home?.value?.courses.orEmpty()
    val updated = home?.fetchedAt ?: semesters?.fetchedAt
    val older = semesters?.value.orEmpty().filter { s -> active.none { it.seasonId == s.seasonId } }
    var expanded by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val order by vm.courseOrder.collectAsStateWithLifecycle()
    val ordered = ListOrder.ordered(active, order, ::courseKey)
    var reorderMode by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val reorder = remember(listState) { ListReorder(listState, scope, haptics, { "c-$it" }, vm::setCourseOrder) }
    val keys = ordered.map(::courseKey)
    // Dragging needs one lazy key per course; two courses sharing a code simply can't be reordered.
    val canReorder = keys.size > 1 && keys.distinct().size == keys.size
    LaunchedEffect(keys) { reorder.sync(keys) }
    val byKey = ordered.associateBy(::courseKey)
    val shownKeys = if (canReorder) reorder.keys.ifEmpty { keys } else keys
    if (!canReorder && reorderMode) reorderMode = false

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Courses", subtitle = updated?.let { "Updated ${relativeTime(it)}" })
        RefreshableContent(busy, vm::refreshList, Modifier.fillMaxSize(), error = refreshError) {
            when {
                // Only while something can still arrive: a failed first load must end in the Refresh button below.
                active.isEmpty() && older.isEmpty() && semesters == null && home == null && (!listChecked || busy) -> {
                    LoadingRows()
                }

                active.isEmpty() && older.isEmpty() -> {
                    EmptyState(
                        Icons.Outlined.School,
                        "Your courses appear after the first sync",
                        "They load from cms.giu-uni.de.",
                        actionLabel = "Refresh now",
                        onAction = vm::refreshList,
                    )
                }

                else -> {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        state = listState,
                        contentPadding =
                            PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp + LocalFloatingBarPadding.current),
                    ) {
                        if (active.isNotEmpty()) {
                            item(key = "active-header") {
                                SectionHeader(
                                    home?.value?.activeSeasonTitle?.ifBlank { null } ?: "This semester",
                                    action =
                                        if (canReorder) {
                                            { ReorderToggle(reorderMode) { reorderMode = !reorderMode } }
                                        } else {
                                            null
                                        },
                                )
                            }
                            if (canReorder) {
                                items(shownKeys, key = { "c-$it" }) { k ->
                                    val course = byKey[k] ?: return@items
                                    CourseCard(
                                        course,
                                        counts[course.code] ?: 0,
                                        Modifier.padding(top = CARD_GAP).then(reorderItem(reorder, k)),
                                        reorder = reorder,
                                        reorderKey = k,
                                        reorderMode = reorderMode,
                                        onOpen = { if (!reorderMode && !reorder.justDropped()) vm.open(course) },
                                    )
                                }
                            } else {
                                itemsIndexed(shownKeys, key = { i, k -> "c-$k-$i" }) { _, k ->
                                    val course = byKey[k] ?: return@itemsIndexed
                                    CourseCard(
                                        course,
                                        counts[course.code] ?: 0,
                                        Modifier.padding(top = CARD_GAP),
                                        onOpen = { vm.open(course) },
                                    )
                                }
                            }
                        }
                        older.forEach { s ->
                            val open = s.seasonId in expanded
                            item(key = "s-${s.seasonId}") {
                                SemesterHeader(s.title, s.courses.size, open) {
                                    expanded = if (open) expanded - s.seasonId else expanded + s.seasonId
                                }
                                if (open) CourseGroup(s.courses, counts, vm::open)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SemesterHeader(
    title: String,
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val label = if (count == 1) "1 course" else "$count courses"
    Row(
        Modifier
            .padding(top = 16.dp)
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .semantics(mergeDescendants = true) {
                contentDescription = "$title, $label, ${if (expanded) "expanded" else "collapsed"}"
            }.heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(label, style = MaterialTheme.typography.bodyMedium, color = GiuTheme.colors.inkMuted)
        }
        Icon(
            if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            contentDescription = null,
            tint = GiuTheme.colors.inkMuted,
        )
    }
}

@Composable
private fun CourseGroup(
    courses: List<CmsCourse>,
    counts: Map<String, Int>,
    onOpen: (CmsCourse) -> Unit,
) {
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(CARD_GAP)) {
        courses.forEach { course -> CourseCard(course, counts[course.code] ?: 0, onOpen = { onOpen(course) }) }
    }
}

@Composable
private fun CourseCard(
    course: CmsCourse,
    unseen: Int,
    modifier: Modifier = Modifier,
    reorder: ListReorder? = null,
    reorderKey: String = "",
    reorderMode: Boolean = false,
    onOpen: () -> Unit,
) {
    val openable = course.id.isNotEmpty()
    GlassSurface(
        modifier =
            modifier
                .fillMaxWidth()
                .then(if (openable) Modifier else Modifier.alpha(0.6f))
                .then(if (reorder != null) Modifier.reorderGestures(reorder, reorderKey) else Modifier),
        onClick = if (openable) onOpen else null,
        role = Role.Button,
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(
                start = 16.dp,
                top = 12.dp,
                bottom = 12.dp,
                end =
                    if (reorder !=
                        null
                    ) {
                        4.dp
                    } else {
                        16.dp
                    },
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(course.name, style = MaterialTheme.typography.titleMedium)
                if (course.code.isNotBlank()) {
                    Text(course.code, style = MaterialTheme.typography.bodySmall, color = GiuTheme.colors.inkMuted)
                }
            }
            if (unseen > 0) StatusPill("$unseen new", Tone.Info)
            if (reorder != null) {
                ReorderControls(reorder, reorderKey, course.name, showArrows = reorderMode)
            } else if (openable) {
                Icon(Icons.Outlined.ChevronRight, null, tint = GiuTheme.colors.inkMuted)
            }
        }
    }
}

/** "Reorder" / "Done" switch above the course list: arrows instead of drag handles, for precise moves. */
@Composable
private fun ReorderToggle(
    on: Boolean,
    onToggle: () -> Unit,
) {
    val colors = ButtonDefaults.textButtonColors(contentColor = GiuTheme.colors.signalText)
    TextButton(onClick = onToggle, colors = colors) {
        Icon(if (on) Icons.Outlined.Check else Icons.Outlined.SwapVert, null, Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text(if (on) "Done" else "Reorder")
    }
}

@Composable
private fun CourseScreen(
    course: CmsCourse,
    vm: CmsViewModel,
    /** Outlives this screen: it leaves composition while a viewer is open, and a download can finish meanwhile. */
    scope: CoroutineScope,
    onView: (Viewer) -> Unit,
) {
    val content by vm.content.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val refreshError by vm.refreshError.collectAsStateWithLifecycle()
    val opened by vm.opened.collectAsStateWithLifecycle()
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val downloading by vm.downloading.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var external by remember { mutableStateOf<String?>(null) }

    fun openDownloaded(
        entity: DownloadEntity,
        title: String,
    ) {
        if (entity.mimeType == "application/pdf") {
            onView(Viewer.Pdf(entity, title))
            return
        }
        // Other types go to another app through FileProvider with a one-off read grant.
        scope.launch {
            try {
                val copy = vm.shareCopy(entity)
                val uri = FileProvider.getUriForFile(context, context.packageName + ".files", copy)
                val intent =
                    Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, entity.mimeType)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(Intent.createChooser(intent, title))
            } catch (_: ActivityNotFoundException) {
                vm.showMessage("No app on this phone can open this file type.")
            } catch (_: IOException) {
                // The file is gone or unreadable, or the copy for the other app could not be made.
                vm.showMessage("Couldn't open this file. Try downloading it again.")
            } catch (_: IllegalArgumentException) {
                vm.showMessage("Couldn't open this file. Try downloading it again.")
            } catch (_: SecurityException) {
                vm.showMessage("Couldn't open this file. Try downloading it again.")
            }
        }
    }

    fun act(item: CmsItem) {
        val url = item.url ?: return
        when (item.kind) {
            CmsItemKind.FILE -> {
                val done = downloads[item.id]
                if (done != null) {
                    openDownloaded(done, item.title)
                } else {
                    vm.download(item) {
                        // A slow download can finish after the user left this course: don't open a viewer over it.
                        if (vm.selected.value?.id == course.id) openDownloaded(it, item.title)
                    }
                }
            }

            CmsItemKind.VIDEO_FILE -> {
                vm.markOpened(item)
                if (hostOf(url) in ALLOWED_HOSTS) onView(Viewer.Video(url, item.title)) else external = url
            }

            CmsItemKind.VIDEO_PLAYER, CmsItemKind.LINK -> {
                vm.markOpened(item)
                if (hostOf(url) in ALLOWED_HOSTS) openCustomTab(context, url) else external = url
            }

            CmsItemKind.TEXT -> {} // title only, nothing to open
        }
    }

    val c = content?.value
    // Remembered: this screen recomposes whenever a download starts or ends, and a course can list hundreds of items.
    val unseenItems =
        remember(c, opened) {
            c
                ?.weeks
                .orEmpty()
                .flatMap { it.items }
                .filter { !(it.seen || it.id in opened) }
        }
    val weeks = remember(c) { c?.weeks.orEmpty().filter { it.items.isNotEmpty() } }

    Column(Modifier.fillMaxSize()) {
        DetailTopBar(course.name, onBack = vm::close) {
            if (unseenItems.isNotEmpty()) {
                GlassIconButton(
                    Icons.Outlined.PlaylistAddCheck,
                    "Mark all as seen",
                    onClick = { vm.markAllSeen(unseenItems) },
                )
            }
        }
        RefreshableContent(busy, vm::refreshCourse, Modifier.fillMaxSize(), error = refreshError) {
            when {
                c == null && busy -> {
                    LoadingRows()
                }

                c == null -> {
                    EmptyState(
                        Icons.Outlined.School,
                        "Nothing loaded yet",
                        "Materials for this course haven't been fetched.",
                        actionLabel = "Refresh now",
                        onAction = vm::refreshCourse,
                    )
                }

                c.weeks.all { it.items.isEmpty() } && c.description.isBlank() -> {
                    EmptyState(
                        Icons.Outlined.School,
                        "No materials posted yet",
                        "New slides and links show up here after a refresh.",
                        actionLabel = "Refresh now",
                        onAction = vm::refreshCourse,
                    )
                }

                else -> {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding =
                            PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp + LocalFloatingBarPadding.current),
                    ) {
                        content?.fetchedAt?.let { item { UpdatedCaption(it) } }
                        if (c.description.isNotBlank()) item { AboutRow(c.description) }
                        weeks.forEach { week ->
                            item(key = "w-${week.title}-${week.items.first().id}") {
                                CardWithHeading(week.title, Modifier.padding(top = CARD_GAP)) {
                                    week.items.forEach { item ->
                                        ItemRow(
                                            item = item,
                                            seen = item.seen || item.id in opened,
                                            downloaded = downloads[item.id],
                                            downloading = item.id in downloading,
                                            onClick = { act(item) },
                                            onDownload = { vm.download(item) },
                                            onDelete = { downloads[item.id]?.let(vm::delete) },
                                            onMarkSeen = { vm.markSeenWithUndo(item) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    ExternalLinkDialog(external, onDismiss = { external = null }, onOpen = { openCustomTab(context, it) })
}

@Composable
private fun UpdatedCaption(updated: java.time.Instant) {
    Text(
        "Updated ${relativeTime(updated)}",
        style = MaterialTheme.typography.bodySmall,
        color = GiuTheme.colors.inkMuted,
        modifier = Modifier.padding(top = 4.dp),
    )
}

/** A glass card with a `titleMedium` heading and a hairline divider under it; [content] stacks below. */
@Composable
private fun CardWithHeading(
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassSurface(modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                trailing()
            }
            HorizontalDivider(color = GiuTheme.colors.glassBorder)
            Column(
                Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
    }
}

/** Collapsible course description in an "Announcements:" card; starts collapsed when it is long. */
@Composable
private fun AboutRow(description: String) {
    var open by rememberSaveable(description) { mutableStateOf(description.length <= LONG_DESCRIPTION) }
    CardWithHeading(
        "Announcements:",
        Modifier.padding(top = CARD_GAP),
        trailing = {
            Icon(
                if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (open) "Collapse" else "Expand",
                tint = GiuTheme.colors.inkMuted,
            )
        },
        onClick = { open = !open },
    ) {
        if (open) {
            Text(
                description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
    }
}

/** One material: marigold-tinted row with a 3dp left bar, a type icon, the title and a red dot while it's new. */
@Composable
private fun ItemRow(
    item: CmsItem,
    seen: Boolean,
    downloaded: DownloadEntity?,
    downloading: Boolean,
    onClick: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
    onMarkSeen: () -> Unit,
) {
    val supporting =
        listOfNotNull(
            if (!seen) "New" else null,
            item.tag.ifBlank { null } ?: kindLabel(item.kind),
            downloaded?.let { "Downloaded, ${formatSize(it.size)}" },
        ).joinToString(", ")
    val colors = GiuTheme.colors
    val markSeen =
        if (seen) {
            null
        } else {
            SwipeAction(
                "Mark seen",
                Icons.Outlined.Visibility,
                colors.success,
                removesRow = false,
                onTriggered = onMarkSeen,
            )
        }
    SwipeActionRow(end = markSeen, shape = MaterialTheme.shapes.small) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .clip(MaterialTheme.shapes.small)
                .background(colors.signal.copy(alpha = TINT_ALPHA)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(colors.signal))
            Row(
                Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
                    .then(if (item.kind != CmsItemKind.TEXT) Modifier.clickable(onClick = onClick) else Modifier)
                    .swipeSemantics(markSeen, null)
                    .semantics(mergeDescendants = true) {}
                    .padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(kindIcon(item.kind), null, tint = if (seen) colors.inkMuted else colors.signalText)
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = MaterialTheme.typography.bodyMedium, color = colors.signalText)
                    Text(supporting, style = MaterialTheme.typography.bodySmall, color = colors.inkMuted)
                }
                if (!seen) Box(Modifier.size(8.dp).background(colors.danger, CircleShape))
            }
            ItemTrailing(item, downloaded, downloading, onClick, onDownload, onDelete)
        }
    }
}

@Composable
private fun ItemTrailing(
    item: CmsItem,
    downloaded: DownloadEntity?,
    downloading: Boolean,
    onOpen: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
) {
    when {
        downloading -> {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                // The download API reports no progress, so this stays indeterminate.
                CircularProgressIndicator(
                    Modifier.size(24.dp).semantics { contentDescription = "Downloading ${item.title}" },
                    strokeWidth = 2.dp,
                )
            }
        }

        downloaded != null -> {
            var menu by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Outlined.MoreVert, "Downloaded, more actions for ${item.title}")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Open") }, onClick = {
                        menu = false
                        onOpen()
                    })
                    DropdownMenuItem(text = { Text("Delete download") }, onClick = {
                        menu = false
                        onDelete()
                    })
                }
            }
        }

        item.kind == CmsItemKind.FILE -> {
            IconButton(onClick = onDownload) { Icon(Icons.Outlined.Download, "Download ${item.title}") }
        }

        item.kind != CmsItemKind.TEXT -> {
            Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, tint = GiuTheme.colors.inkMuted)
        }
    }
}

private fun kindIcon(kind: CmsItemKind) =
    when (kind) {
        CmsItemKind.FILE -> Icons.Outlined.Description
        CmsItemKind.VIDEO_FILE, CmsItemKind.VIDEO_PLAYER -> Icons.Outlined.OndemandVideo
        CmsItemKind.LINK -> Icons.Outlined.Link
        CmsItemKind.TEXT -> Icons.AutoMirrored.Outlined.TextSnippet
    }

private fun kindLabel(kind: CmsItemKind) =
    when (kind) {
        CmsItemKind.FILE -> "File"
        CmsItemKind.VIDEO_FILE, CmsItemKind.VIDEO_PLAYER -> "Video"
        CmsItemKind.LINK -> "Link"
        CmsItemKind.TEXT -> "Note"
    }

private fun formatSize(bytes: Long): String =
    when {
        bytes >= BYTES_PER_MB -> String.format(java.util.Locale.ROOT, "%.1f MB", bytes / BYTES_PER_MB.toDouble())
        bytes >= BYTES_PER_KB -> "${bytes / BYTES_PER_KB} KB"
        else -> "$bytes B"
    }

@Composable
private fun ViewerScreen(
    viewer: Viewer,
    vm: CmsViewModel,
    onClose: () -> Unit,
) {
    val title =
        when (viewer) {
            is Viewer.Pdf -> viewer.title
            is Viewer.Video -> viewer.title
        }
    // The floating tab bar stays up over this screen: keep the last page and the video controls above it.
    Column(Modifier.fillMaxSize().padding(bottom = LocalFloatingBarPadding.current)) {
        DetailTopBar(title, onBack = onClose)
        when (viewer) {
            is Viewer.Pdf -> PdfViewer(vm.file(viewer.entity))
            is Viewer.Video -> VideoPlayer(viewer.url, vm.httpClient)
        }
    }
}
