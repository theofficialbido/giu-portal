package app.giuportal.core.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.giuportal.core.ui.theme.GiuTheme
import app.giuportal.model.ListOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// Shared gesture pieces: swipe actions on a row, drag-to-reorder for a LazyColumn, and the selection bar.
// Screens own the data and the Undo; these only carry the touch behaviour, the haptics and the glass look.

// ---------------------------------------------------------------- Swipe actions

/**
 * One swipe direction: the coloured background shows [icon] and [label] while the row is pulled, and [onTriggered]
 * runs when the swipe passes the threshold. [removesRow] is true when the row leaves the list afterwards (hide);
 * false when it stays (mark read), so it springs back.
 */
@Stable
class SwipeAction(
    val label: String,
    val icon: ImageVector,
    val color: Color,
    val removesRow: Boolean,
    val onTriggered: () -> Unit,
)

private const val SWIPE_BG_ALPHA = 0.22f

/**
 * Wraps a row so it can be swiped right ([start]) and/or left ([end]). Mirrors the Budget app's review cards: a
 * tinted background with an icon and a word, a confirm haptic on trigger. While pulled, the row gets a solid backing
 * so the glass behind it does not show through its text. Pair it with the same actions in `customActions` so the
 * swipe is never the only way (see [swipeSemantics]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeActionRow(
    modifier: Modifier = Modifier,
    start: SwipeAction? = null,
    end: SwipeAction? = null,
    enabled: Boolean = true,
    shape: Shape = RectangleShape,
    content: @Composable () -> Unit,
) {
    val haptics = rememberHaptics()
    val startNow by rememberUpdatedState(start)
    val endNow by rememberUpdatedState(end)
    val state =
        rememberSwipeToDismissBoxState(
            confirmValueChange = { value ->
                val action =
                    when (value) {
                        SwipeToDismissBoxValue.StartToEnd -> startNow
                        SwipeToDismissBoxValue.EndToStart -> endNow
                        SwipeToDismissBoxValue.Settled -> null
                    }
                if (action == null) {
                    false
                } else {
                    haptics.confirm()
                    action.onTriggered()
                    action.removesRow
                }
            },
        )
    val swiping = state.dismissDirection != SwipeToDismissBoxValue.Settled
    SwipeToDismissBox(
        state = state,
        modifier = modifier.clip(shape),
        enableDismissFromStartToEnd = enabled && start != null,
        enableDismissFromEndToStart = enabled && end != null,
        backgroundContent = {
            val action =
                when (state.dismissDirection) {
                    SwipeToDismissBoxValue.StartToEnd -> start
                    SwipeToDismissBoxValue.EndToStart -> end
                    SwipeToDismissBoxValue.Settled -> null
                }
            if (action != null) {
                SwipeBackground(action, atStart = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd)
            }
        },
    ) {
        Box(Modifier.then(if (swiping) Modifier.background(GiuTheme.colors.glassChromeSolid) else Modifier)) {
            content()
        }
    }
}

@Composable
private fun SwipeBackground(
    action: SwipeAction,
    atStart: Boolean,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(action.color.copy(alpha = SWIPE_BG_ALPHA))
            .padding(horizontal = 20.dp),
        contentAlignment = if (atStart) Alignment.CenterStart else Alignment.CenterEnd,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (atStart) Icon(action.icon, null, tint = action.color)
            Text(action.label, style = MaterialTheme.typography.labelLarge, color = action.color)
            if (!atStart) Icon(action.icon, null, tint = action.color)
        }
    }
}

/** TalkBack actions for the same things the swipes do, plus any [extra] (Select, Move up). */
fun Modifier.swipeSemantics(
    start: SwipeAction?,
    end: SwipeAction?,
    extra: List<CustomAccessibilityAction> = emptyList(),
): Modifier =
    semantics {
        customActions =
            buildList {
                start?.let { a ->
                    add(
                        CustomAccessibilityAction(a.label) {
                            a.onTriggered()
                            true
                        },
                    )
                }
                end?.let { a ->
                    add(
                        CustomAccessibilityAction(a.label) {
                            a.onTriggered()
                            true
                        },
                    )
                }
                addAll(extra)
            }
    }

// ---------------------------------------------------------------- Drag to reorder

private const val EDGE_PX = 96f
private const val EDGE_SCROLL_PX = 28f
private const val JUST_DROPPED_MS = 500L
private const val LIFT_SCALE = 1.02f
private const val LIFT_SHADOW = 16f

/**
 * Drag-to-reorder state for keyed items in a [LazyListState]. [keys] is the order shown (it changes live while one
 * is dragged); [onDrop] gets the final order once, on drop or after an arrow tap. Items must use `itemKey(key)` as
 * their lazy key. The dragged item follows the finger through [delta], a pixel offset from where its slot is.
 */
@Stable
class ListReorder(
    private val list: LazyListState,
    private val scope: CoroutineScope,
    private val haptics: Haptics,
    private val itemKey: (String) -> Any,
    private val onDrop: (List<String>) -> Unit,
) {
    var keys by mutableStateOf<List<String>>(emptyList())
        private set
    var dragging by mutableStateOf<String?>(null)
        private set
    var delta by mutableFloatStateOf(0f)
        private set
    private var before: List<String> = emptyList()
    private var lastEndMs = 0L

    /** Follow the saved order; ignored mid-drag so the list doesn't jump under the finger. */
    fun sync(shown: List<String>) {
        if (dragging == null && keys != shown) keys = shown
    }

    /** True just after a drop, so lifting the finger is not also taken as a tap on the item. */
    fun justDropped() = System.currentTimeMillis() - lastEndMs < JUST_DROPPED_MS

    fun canMove(
        key: String,
        step: Int,
    ): Boolean = keys.indexOf(key).let { it >= 0 && it + step in keys.indices }

    /** Reorder mode and screen-reader action: one place up (-1) or down (+1). */
    fun moveBy(
        key: String,
        step: Int,
    ) {
        val from = keys.indexOf(key)
        if (from < 0 || !canMove(key, step) || dragging != null) return
        keys = ListOrder.move(keys, from, from + step)
        haptics.tick()
        onDrop(keys)
    }

    fun start(key: String) {
        before = keys
        dragging = key
        delta = 0f
        haptics.longPress()
    }

    fun drag(dy: Float) {
        val key = dragging ?: return
        delta += dy
        val shown = keys.map(itemKey).toSet()
        val info = list.layoutInfo
        val me = info.visibleItemsInfo.firstOrNull { it.key == itemKey(key) } ?: return
        val center = me.offset + me.size / 2f + delta
        val target =
            info.visibleItemsInfo.firstOrNull {
                it.key != me.key && it.key in shown && center >= it.offset && center <= it.offset + it.size
            }
        if (target != null) {
            val to = keys.indexOfFirst { itemKey(it) == target.key }
            val from = keys.indexOf(key)
            if (to >= 0 && from >= 0 && to != from) {
                keys = ListOrder.move(keys, from, to)
                // The slot moved by the neighbour's size: keep the item under the finger.
                delta -=
                    if (to > from) {
                        (target.offset + target.size - (me.offset + me.size)).toFloat()
                    } else {
                        (target.offset - me.offset).toFloat()
                    }
                haptics.tick()
            }
        }
        val step =
            when {
                center < info.viewportStartOffset + EDGE_PX -> -EDGE_SCROLL_PX
                center > info.viewportEndOffset - EDGE_PX -> EDGE_SCROLL_PX
                else -> 0f
            }
        if (step != 0f) scope.launch { delta += list.scrollBy(step) }
    }

    fun end() {
        if (dragging == null) return
        dragging = null
        delta = 0f
        lastEndMs = System.currentTimeMillis()
        haptics.confirm()
        if (keys != before) onDrop(keys)
    }
}

/** The dragged item lifts, scales and follows the finger; the others slide into place. Put it on the item's root. */
@OptIn(ExperimentalFoundationApi::class)
fun LazyItemScope.reorderItem(
    reorder: ListReorder,
    key: String,
): Modifier =
    if (reorder.dragging == key) {
        Modifier.zIndex(1f).graphicsLayer {
            translationY = reorder.delta
            scaleX = LIFT_SCALE
            scaleY = LIFT_SCALE
            shadowElevation = LIFT_SHADOW
        }
    } else {
        Modifier.animateItem()
    }

/**
 * Long-press anywhere on the item then drag, plus "Move up" / "Move down" for screen readers. Taps still reach the
 * item: only a long press followed by movement starts a drag.
 */
fun Modifier.reorderGestures(
    reorder: ListReorder,
    key: String,
): Modifier =
    this
        .pointerInput(reorder, key) {
            detectDragGesturesAfterLongPress(
                onDragStart = { reorder.start(key) },
                onDrag = { change, amount ->
                    change.consume()
                    reorder.drag(amount.y)
                },
                onDragEnd = { reorder.end() },
                onDragCancel = { reorder.end() },
            )
        }.semantics {
            customActions =
                buildList {
                    if (reorder.canMove(key, -1)) {
                        add(
                            CustomAccessibilityAction("Move up") {
                                reorder.moveBy(key, -1)
                                true
                            },
                        )
                    }
                    if (reorder.canMove(key, 1)) {
                        add(
                            CustomAccessibilityAction("Move down") {
                                reorder.moveBy(key, 1)
                                true
                            },
                        )
                    }
                }
        }

/**
 * Trailing control for a reorderable item: a drag handle normally, up/down arrows in Reorder mode (the precise,
 * one-hand-friendly way, and what keyboard and switch users get).
 */
@Composable
fun ReorderControls(
    reorder: ListReorder,
    key: String,
    name: String,
    showArrows: Boolean,
    modifier: Modifier = Modifier,
) {
    if (showArrows) {
        Row(modifier) {
            IconButton(onClick = { reorder.moveBy(key, -1) }, enabled = reorder.canMove(key, -1)) {
                Icon(Icons.Outlined.KeyboardArrowUp, "Move $name up")
            }
            IconButton(onClick = { reorder.moveBy(key, 1) }, enabled = reorder.canMove(key, 1)) {
                Icon(Icons.Outlined.KeyboardArrowDown, "Move $name down")
            }
        }
    } else {
        Box(
            modifier
                .size(48.dp)
                .pointerInput(reorder, key) {
                    detectDragGestures(
                        onDragStart = { reorder.start(key) },
                        onDrag = { change, amount ->
                            change.consume()
                            reorder.drag(amount.y)
                        },
                        onDragEnd = { reorder.end() },
                        onDragCancel = { reorder.end() },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.DragHandle,
                "Reorder $name: drag, or use the actions menu",
                tint = GiuTheme.colors.inkMuted,
            )
        }
    }
}

// ---------------------------------------------------------------- Selection bar

/**
 * Bottom bar while several rows are selected: count, Select all, close, and the bulk actions ([actions], usually
 * equal-weight buttons). Floating glass like the tab bar; clears the system navigation bar.
 */
@Composable
fun SelectionBar(
    count: Int,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    onSelectAll: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit,
) {
    GlassSurface(
        modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        look = GlassDefaults.chrome(),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClear) { Icon(Icons.Outlined.Close, "Clear selection") }
                Text(
                    "$count selected",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                if (onSelectAll != null) {
                    // The accent itself is too pale to read as text in light mode.
                    val colors = ButtonDefaults.textButtonColors(contentColor = GiuTheme.colors.signalText)
                    TextButton(onClick = onSelectAll, colors = colors) { Text("Select all") }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                content = actions,
            )
        }
    }
}
