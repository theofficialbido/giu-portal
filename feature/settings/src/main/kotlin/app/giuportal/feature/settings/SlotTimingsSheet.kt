package app.giuportal.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.TimePickerLayoutType
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.giuportal.core.ui.GlassDialog
import app.giuportal.core.ui.GlassSheet
import app.giuportal.core.ui.MutedText
import app.giuportal.core.ui.PrimaryButton
import app.giuportal.core.ui.SecondaryButton
import app.giuportal.core.ui.theme.GiuTheme
import app.giuportal.core.ui.theme.tabular
import app.giuportal.model.SlotTime
import app.giuportal.model.SlotTimings
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val CLOCK = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

// The app only uses the first SlotTimings.MAX_SLOT periods; more rows would be saved and then silently dropped.
private const val MAX_PERIODS = SlotTimings.MAX_SLOT
private const val DEFAULT_LENGTH_MIN = 90L
private const val DEFAULT_BREAK_MIN = 15L

private enum class Edge { START, END }

private val SlotListSaver =
    listSaver<SnapshotStateList<SlotTime>, Int>(
        save = { list -> list.flatMap { listOf(it.start.toSecondOfDay(), it.end.toSecondOfDay()) } },
        restore = { seconds ->
            seconds
                .chunked(2) { (start, end) ->
                    SlotTime(LocalTime.ofSecondOfDay(start.toLong()), LocalTime.ofSecondOfDay(end.toLong()))
                }.toMutableStateList()
        },
    )

/**
 * Sets each period's start and end (for Ramadan or a moved period). Saving switches the app to these times until
 * "Use the portal's times" is chosen; reminders, the board and the widget follow them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SlotTimingsSheet(
    current: SlotTimings,
    custom: Boolean,
    onSave: (SlotTimings) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    // Saved, so turning the phone keeps the edits that haven't been saved yet.
    val slots = rememberSaveable(saver = SlotListSaver) { current.slots.toMutableStateList() }
    var picking by rememberSaveable { mutableStateOf<Pair<Int, Edge>?>(null) }
    val problems = slots.mapIndexedNotNull { i, s -> if (s.end <= s.start) i else null }.toSet()

    GlassSheet(onDismissRequest = onDismiss, title = "Slot timings") {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MutedText(
                if (custom) {
                    "You're using custom times. Syncs won't change them."
                } else {
                    "These are the portal's times. Change any of them, for example during Ramadan."
                },
            )
            slots.forEachIndexed { i, s ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "${i + 1}",
                        style = MaterialTheme.typography.titleLarge.tabular(),
                        modifier = Modifier.width(28.dp),
                    )
                    TimeButton(s.start, "Slot ${i + 1} starts") { picking = i to Edge.START }
                    Text("to", style = MaterialTheme.typography.bodyMedium, color = GiuTheme.colors.inkMuted)
                    TimeButton(s.end, "Slot ${i + 1} ends") { picking = i to Edge.END }
                }
                if (i in problems) {
                    Text(
                        "Slot ${i + 1} ends before it starts",
                        style = MaterialTheme.typography.bodySmall,
                        color = GiuTheme.colors.danger,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(
                    text = "Add a slot",
                    enabled = slots.size < MAX_PERIODS,
                    onClick = {
                        val start = slots.lastOrNull()?.end?.plusMinutes(DEFAULT_BREAK_MIN) ?: LocalTime.of(8, 30)
                        slots.add(SlotTime(start, start.plusMinutes(DEFAULT_LENGTH_MIN)))
                    },
                )
                SecondaryButton(
                    text = "Remove the last",
                    enabled = slots.size > 1,
                    onClick = { slots.removeAt(slots.lastIndex) },
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                if (custom) {
                    SecondaryButton(text = "Use the portal's times", onClick = onReset)
                }
                PrimaryButton(
                    text = "Save",
                    enabled = problems.isEmpty(),
                    onClick = { onSave(SlotTimings(slots.toList())) },
                )
            }
        }
    }

    picking?.let { (index, edge) ->
        val initial = slots[index].let { if (edge == Edge.START) it.start else it.end }
        TimeDialog(initial, onDismiss = { picking = null }) { picked ->
            val s = slots[index]
            slots[index] = if (edge == Edge.START) s.copy(start = picked) else s.copy(end = picked)
            picking = null
        }
    }
}

@Composable
private fun TimeButton(
    time: LocalTime,
    description: String,
    onClick: () -> Unit,
) {
    val label = "$description at ${time.format(CLOCK)}"
    SecondaryButton(
        text = time.format(CLOCK),
        onClick = onClick,
        modifier = Modifier.semantics { contentDescription = label },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(
    initial: LocalTime,
    onDismiss: () -> Unit,
    onPick: (LocalTime) -> Unit,
) {
    val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour = false)
    GlassDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            PrimaryButton(text = "OK", onClick = { onPick(LocalTime.of(state.hour, state.minute)) })
        },
        dismissButton = { SecondaryButton(text = "Cancel", onClick = onDismiss) },
        // The side-by-side landscape layout is wider than the dialog and gets clipped.
        text = { TimePicker(state, colors = glassTimePickerColors(), layoutType = TimePickerLayoutType.Vertical) },
    )
}

/** Marigold for the selector and selected states, glass or surface colours elsewhere. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun glassTimePickerColors() =
    MaterialTheme.colorScheme.let { scheme ->
        TimePickerDefaults.colors(
            clockDialColor = GiuTheme.colors.glassFill,
            selectorColor = scheme.primary,
            clockDialSelectedContentColor = scheme.onPrimary,
            clockDialUnselectedContentColor = scheme.onSurface,
            periodSelectorSelectedContainerColor = scheme.primary,
            periodSelectorSelectedContentColor = scheme.onPrimary,
            periodSelectorUnselectedContainerColor = GiuTheme.colors.glassFill,
            timeSelectorSelectedContainerColor = scheme.primary,
            timeSelectorSelectedContentColor = scheme.onPrimary,
            timeSelectorUnselectedContainerColor = GiuTheme.colors.glassFill,
        )
    }
