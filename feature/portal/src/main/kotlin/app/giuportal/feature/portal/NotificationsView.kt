package app.giuportal.feature.portal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.giuportal.core.ui.GlassDialog
import app.giuportal.core.ui.ListGroup
import app.giuportal.core.ui.ListRow
import app.giuportal.core.ui.MutedText
import app.giuportal.core.ui.PrimaryButton
import app.giuportal.core.ui.SecondaryButton
import app.giuportal.core.ui.SelectionBar
import app.giuportal.core.ui.SwipeAction
import app.giuportal.core.ui.SwipeActionRow
import app.giuportal.core.ui.Tone
import app.giuportal.core.ui.rememberFeedback
import app.giuportal.core.ui.rememberHaptics
import app.giuportal.core.ui.swipeSemantics
import app.giuportal.core.ui.theme.GiuTheme
import app.giuportal.model.LocalMarks
import app.giuportal.model.PortalNotification
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DATE = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH)
private const val DOT_SIZE_DP = 8
private const val SELECTED_TINT = 0.14f
private val SELECTION_BAR_SPACE = 132.dp

/**
 * The portal's notifications with this phone's own marks on top: new ones carry a dot until read, a swipe left marks
 * one read, a swipe right hides it, and a long press starts selecting several for the bulk bar. Everything is local
 * (read and hidden are remembered in settings); nothing is ever deleted or changed on the portal, and each change
 * has an Undo. Hidden notifications live behind "Hidden" so they can always be brought back.
 */
@Composable
internal fun NotificationsView(
    vm: PortalViewModel,
    chrome: SectionChrome,
) {
    val cached = vm.notifications.collectAsStateWithLifecycle().value
    val all = cached?.value.orEmpty()
    val marks by vm.notificationMarks.collectAsStateWithLifecycle()
    if (all.isEmpty()) return SectionEmpty(chrome, pending = cached == null)

    val feedback = rememberFeedback()
    val haptics = rememberHaptics()
    var hiddenMode by rememberSaveable { mutableStateOf(false) }
    var selectedIds by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var confirmHide by remember { mutableStateOf<List<String>?>(null) }

    val hiddenCount = all.count { it.id in marks.hidden }
    // Nothing hidden means nothing to look at in Hidden mode.
    val inHidden = hiddenMode && hiddenCount > 0
    // Leave the mode too, or hiding something later would jump straight into the hidden view.
    LaunchedEffect(hiddenCount == 0) { if (hiddenCount == 0) hiddenMode = false }
    val shown = all.visibleFor(marks, hiddenOnly = inHidden)
    val unread = shown.filter { it.isUnread(marks) }
    // A selected row that was hidden, restored or removed by a refresh leaves the selection.
    val selected = selectedIds.filter { id -> shown.any { it.id == id } }
    val selecting = selected.isNotEmpty()
    BackHandler(enabled = selecting) { selectedIds = emptyList() }

    fun markRead(ids: List<String>) {
        val changed = LocalMarks.changed(marks.read, ids)
        if (changed.isEmpty()) return
        vm.markRead(changed)
        val text = if (changed.size == 1) "Marked as read" else "${changed.size} marked as read"
        feedback.show(text, Tone.Success, "Undo") { vm.markUnread(changed) }
    }

    fun hide(ids: List<String>) {
        val changed = LocalMarks.changed(marks.hidden, ids)
        if (changed.isEmpty()) return
        vm.hide(changed)
        val text = if (changed.size == 1) "Notification hidden" else "${changed.size} notifications hidden"
        feedback.show(text, Tone.Success, "Undo") { vm.unhide(changed) }
    }

    fun restore(ids: List<String>) {
        val changed = ids.filter { it in marks.hidden }
        if (changed.isEmpty()) return
        vm.unhide(changed)
        val text = if (changed.size == 1) "Notification restored" else "${changed.size} notifications restored"
        feedback.show(text, Tone.Success, "Undo") { vm.hide(changed) }
    }

    Box(Modifier.fillMaxSize()) {
        SectionList(chrome, extraBottom = if (selecting) SELECTION_BAR_SPACE else 0.dp) {
            item(key = "summary") {
                NotificationSummary(
                    unreadCount = unread.size,
                    hiddenCount = hiddenCount,
                    inHidden = inHidden,
                    onMarkAllRead = { markRead(unread.map { it.id }) },
                    onToggleHidden = {
                        selectedIds = emptyList()
                        hiddenMode = !inHidden
                    },
                )
            }
            item(key = "list") {
                if (shown.isEmpty()) {
                    MutedText("Nothing here.")
                } else {
                    ListGroup {
                        shown.forEach { n ->
                            key(n.id) {
                                NotificationRow(
                                    n = n,
                                    unread = n.isUnread(marks),
                                    hidden = inHidden,
                                    selecting = selecting,
                                    isSelected = n.id in selected,
                                    onToggleSelect = {
                                        selectedIds = if (n.id in selected) selected - n.id else selected + n.id
                                    },
                                    onStartSelect = {
                                        haptics.longPress()
                                        selectedIds = listOf(n.id)
                                    },
                                    onOpened = { if (n.isUnread(marks)) vm.markRead(listOf(n.id)) },
                                    onMarkRead = { markRead(listOf(n.id)) },
                                    onHide = { hide(listOf(n.id)) },
                                    onRestore = { restore(listOf(n.id)) },
                                )
                            }
                        }
                    }
                }
            }
        }
        if (selecting) {
            SelectionBar(
                count = selected.size,
                onClear = { selectedIds = emptyList() },
                modifier = Modifier.align(Alignment.BottomCenter),
                onSelectAll = if (selected.size < shown.size) ({ selectedIds = shown.map { it.id } }) else null,
            ) {
                if (inHidden) {
                    PrimaryButton(
                        "Restore",
                        {
                            restore(selected)
                            selectedIds = emptyList()
                        },
                        Modifier.weight(1f),
                        icon = Icons.Outlined.Restore,
                    )
                } else {
                    val anyUnread = shown.any { it.id in selected && it.isUnread(marks) }
                    PrimaryButton(
                        "Mark read",
                        {
                            markRead(selected)
                            selectedIds = emptyList()
                        },
                        Modifier.weight(1f),
                        enabled = anyUnread,
                        icon = Icons.Outlined.DoneAll,
                    )
                    SecondaryButton(
                        "Hide",
                        { confirmHide = selected },
                        Modifier.weight(1f),
                        icon = Icons.Outlined.VisibilityOff,
                    )
                }
            }
        }
    }

    confirmHide?.let { ids ->
        GlassDialog(
            onDismissRequest = { confirmHide = null },
            title = { Text(if (ids.size == 1) "Hide this notification?" else "Hide ${ids.size} notifications?") },
            text = {
                Text(
                    "They only disappear from this list on your phone. The portal keeps them, and you can bring " +
                        "them back from Hidden.",
                )
            },
            confirmButton = {
                TextButton(
                    colors = accentTextButtonColors(),
                    onClick = {
                        hide(ids)
                        selectedIds = emptyList()
                        confirmHide = null
                    },
                ) { Text("Hide") }
            },
            dismissButton = {
                TextButton(onClick = { confirmHide = null }, colors = accentTextButtonColors()) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun NotificationSummary(
    unreadCount: Int,
    hiddenCount: Int,
    inHidden: Boolean,
    onMarkAllRead: () -> Unit,
    onToggleHidden: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            when {
                inHidden -> "Hidden on this phone"
                unreadCount > 0 -> "$unreadCount new"
                else -> "All caught up"
            },
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        if (!inHidden && unreadCount > 0) {
            TextButton(onClick = onMarkAllRead, colors = accentTextButtonColors()) { Text("Mark all read") }
        }
        if (inHidden) {
            TextButton(onClick = onToggleHidden, colors = accentTextButtonColors()) { Text("Back to list") }
        } else if (hiddenCount > 0) {
            TextButton(onClick = onToggleHidden, colors = accentTextButtonColors()) { Text("Hidden ($hiddenCount)") }
        }
    }
}

@Suppress("LongParameterList", "LongMethod")
@Composable
private fun NotificationRow(
    n: PortalNotification,
    unread: Boolean,
    hidden: Boolean,
    selecting: Boolean,
    isSelected: Boolean,
    onToggleSelect: () -> Unit,
    onStartSelect: () -> Unit,
    onOpened: () -> Unit,
    onMarkRead: () -> Unit,
    onHide: () -> Unit,
    onRestore: () -> Unit,
) {
    var open by rememberSaveable(n.id) { mutableStateOf(false) }
    val meta = listOfNotNull(n.sender.ifBlank { null }, n.date?.format(DATE)).joinToString("\n")
    val expandable = n.body.isNotBlank()
    val colors = GiuTheme.colors

    val markRead =
        if (unread && !hidden) {
            SwipeAction(
                "Mark read",
                Icons.Outlined.DoneAll,
                colors.success,
                removesRow = false,
                onTriggered = onMarkRead,
            )
        } else {
            null
        }
    val hide =
        if (hidden) {
            null
        } else {
            SwipeAction("Hide", Icons.Outlined.VisibilityOff, colors.info, removesRow = true, onTriggered = onHide)
        }
    val restore =
        if (hidden) {
            SwipeAction("Restore", Icons.Outlined.Restore, colors.success, removesRow = true, onTriggered = onRestore)
        } else {
            null
        }
    val startAction = markRead ?: restore

    SwipeActionRow(start = hide, end = startAction, enabled = !selecting) {
        ListRow(
            headline = n.title,
            modifier =
                Modifier
                    .then(
                        if (isSelected) {
                            Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = SELECTED_TINT))
                        } else {
                            Modifier
                        },
                    ).swipeSemantics(
                        startAction,
                        hide,
                        extra =
                            listOf(
                                CustomAccessibilityAction("Select") {
                                    onStartSelect()
                                    true
                                },
                            ),
                    ).semantics {
                        if (unread) stateDescription = "New"
                        if (selecting) selected = isSelected
                    },
            supporting =
                listOf(meta, n.body.takeIf { open && expandable }.orEmpty())
                    .filter { it.isNotBlank() }
                    .joinToString("\n\n")
                    .ifBlank { null },
            leading = {
                if (selecting) {
                    Icon(
                        if (isSelected) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                        if (isSelected) "Selected" else "Not selected",
                        tint = if (isSelected) MaterialTheme.colorScheme.primary else colors.inkMuted,
                        modifier = Modifier.size(24.dp),
                    )
                } else {
                    // New messages get a dot; read ones keep an empty slot so titles line up.
                    Box(
                        Modifier
                            .size(DOT_SIZE_DP.dp)
                            .then(
                                if (unread) {
                                    Modifier.background(
                                        MaterialTheme.colorScheme.primary,
                                        CircleShape,
                                    )
                                } else {
                                    Modifier
                                },
                            ),
                    )
                }
            },
            trailing = {
                if (expandable && !selecting) {
                    Icon(
                        if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (open) "Collapse" else "Expand",
                        tint = colors.inkMuted,
                    )
                }
            },
            onClick =
                when {
                    selecting -> onToggleSelect

                    expandable -> (
                        {
                            open = !open
                            if (open) onOpened()
                        }
                    )

                    else -> null
                },
            onLongClick = if (selecting) null else onStartSelect,
        )
    }
}

/** Text buttons in the accent's readable shade: the accent itself is too pale as text in light mode. */
@Composable
private fun accentTextButtonColors(): ButtonColors =
    ButtonDefaults.textButtonColors(contentColor = GiuTheme.colors.signalText)
