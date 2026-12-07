package app.giuportal.feature.portal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CalendarViewWeek
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.SwipeDown
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.giuportal.core.ui.GlassFieldShape
import app.giuportal.core.ui.GlassSheet
import app.giuportal.core.ui.MutedText
import app.giuportal.core.ui.PillChip
import app.giuportal.core.ui.PrimaryButton
import app.giuportal.core.ui.SecondaryButton
import app.giuportal.core.ui.TonalButton
import app.giuportal.core.ui.glassSwitchColors
import app.giuportal.core.ui.glassTextFieldColors
import app.giuportal.core.ui.theme.GiuTheme
import app.giuportal.model.ScheduleEdit
import app.giuportal.model.ScheduleMath
import app.giuportal.model.ScheduleSlot
import app.giuportal.model.SlotType
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private const val MAX_TITLE = 60
private const val MAX_ROOM = 30
private const val MAX_NOTE = 60

/** One grid cell to edit: the portal's classes there (maybe none) and the user's edit (maybe none). */
internal data class CellTarget(
    val day: DayOfWeek,
    val slot: Int,
    val portal: List<ScheduleSlot>,
    val edit: ScheduleEdit?,
)

private val TYPES = listOf(SlotType.LECTURE, SlotType.TUTORIAL, SlotType.LAB, SlotType.QUIZ, SlotType.OTHER)

private fun SlotType.label() =
    when (this) {
        SlotType.LECTURE -> "Lecture"
        SlotType.TUTORIAL -> "Tutorial"
        SlotType.LAB -> "Lab"
        SlotType.PROJECT -> "Project"
        SlotType.QUIZ -> "Quizzes"
        SlotType.OTHER -> "Other"
    }

internal fun ScheduleSlot.portalTitle(): String = courseName.ifBlank { courseCode }

/**
 * Edits one cell. On a portal class: rename, change room or type, add a note, make it every other week, or hide it.
 * On an empty cell: add a class of your own (a title is required). Everything stays on this phone.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun SlotEditSheet(
    target: CellTarget,
    timeLabel: String?,
    today: LocalDate,
    onSave: (ScheduleEdit) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val p = target.portal.firstOrNull()
    val e = target.edit
    var title by rememberSaveable { mutableStateOf(e?.label.orEmpty()) }
    var room by rememberSaveable { mutableStateOf(e?.location.orEmpty()) }
    var type by rememberSaveable { mutableStateOf(e?.type ?: p?.type ?: SlotType.OTHER) }
    var note by rememberSaveable { mutableStateOf(e?.note.orEmpty()) }
    var biweekly by rememberSaveable { mutableStateOf(e?.biweeklyFrom != null) }
    var thisWeek by rememberSaveable { mutableStateOf(e?.biweeklyFrom?.let { ScheduleMath.onWeek(it, today) } ?: true) }
    var hidden by rememberSaveable { mutableStateOf(e?.hidden == true) }
    val canSave = p != null || title.isNotBlank()

    fun build(): ScheduleEdit =
        ScheduleEdit(
            day = target.day,
            slot = target.slot,
            label = title.trim().ifBlank { null }?.takeIf { p == null || it != p.portalTitle() },
            location = room.trim().ifBlank { null }?.takeIf { p == null || it != p.location },
            hidden = p != null && hidden,
            type = type.takeIf { p == null || it != p.type },
            note = note.trim().ifBlank { null },
            biweeklyFrom = if (biweekly) ScheduleMath.weekStart(today).plusWeeks(if (thisWeek) 0 else 1) else null,
        )

    GlassSheet(
        onDismissRequest = onDismiss,
        title = if (p == null && e == null) "Add a class" else "Edit class",
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MutedText(
                listOfNotNull(
                    target.day.getDisplayName(TextStyle.FULL, Locale.ENGLISH),
                    "period ${target.slot}",
                    timeLabel,
                ).joinToString(", "),
            )

            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(MAX_TITLE) },
                label = { Text(if (p == null) "Title" else "Name") },
                placeholder = p?.let { { Text(it.portalTitle()) } },
                supportingText = {
                    Text(
                        if (p ==
                            null
                        ) {
                            "Required, for example Study group"
                        } else {
                            "Leave empty to keep the portal's name"
                        },
                    )
                },
                singleLine = true,
                shape = GlassFieldShape,
                colors = glassTextFieldColors(),
                keyboardOptions =
                    KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Next,
                    ),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = room,
                onValueChange = { room = it.take(MAX_ROOM) },
                label = { Text("Room") },
                placeholder = { Text(p?.location?.ifBlank { null } ?: "For example C7.303") },
                singleLine = true,
                shape = GlassFieldShape,
                colors = glassTextFieldColors(),
                keyboardOptions =
                    KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Next,
                    ),
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Type", style = MaterialTheme.typography.titleSmall)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                (TYPES + listOfNotNull(SlotType.PROJECT.takeIf { type == it })).forEach { t ->
                    PillChip(label = t.label(), selected = type == t, onClick = { type = t })
                }
            }
            OutlinedTextField(
                value = note,
                onValueChange = { note = it.take(MAX_NOTE) },
                label = { Text("Note") },
                placeholder = { Text("For example Quiz 2") },
                supportingText = { Text("Shown on the class and in its reminder") },
                singleLine = true,
                shape = GlassFieldShape,
                colors = glassTextFieldColors(),
                keyboardOptions =
                    KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done,
                    ),
                modifier = Modifier.fillMaxWidth(),
            )

            SwitchRow("Every other week", "Shows on alternate weeks only", biweekly) { biweekly = it }
            if (biweekly) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PillChip(label = "Starting this week", selected = thisWeek, onClick = { thisWeek = true })
                    PillChip(label = "Starting next week", selected = !thisWeek, onClick = { thisWeek = false })
                }
            }
            if (p != null) {
                SwitchRow(
                    "Hide this class",
                    "Kept out of the grid, Home, the widget and reminders. Tap its empty cell to bring it back.",
                    hidden,
                ) { hidden = it }
            }

            if (e != null) {
                TonalButton(
                    text = if (p == null) "Delete class" else "Reset to portal",
                    onClick = onRemove,
                    color = GiuTheme.colors.danger,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(top = if (e != null) 0.dp else 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SecondaryButton(text = "Cancel", onClick = onDismiss, modifier = Modifier.weight(1f))
                PrimaryButton(
                    text = "Save",
                    enabled = canSave,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val edit = build()
                        val unchanged =
                            edit.label == null && edit.location == null && !edit.hidden && edit.type == null &&
                                edit.note == null && edit.biweeklyFrom == null
                        when {
                            p != null && unchanged && e == null -> onDismiss()
                            p != null && unchanged -> onRemove()
                            else -> onSave(edit)
                        }
                    },
                )
            }
            MutedText("Edits stay on this phone. The portal and your GIU account are never changed.")
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    supporting: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(supporting, style = MaterialTheme.typography.bodyMedium, color = GiuTheme.colors.inkMuted)
        }
        Switch(checked = checked, onCheckedChange = null, colors = glassSwitchColors())
    }
}

/** One-time sheet the first time the timetable shows; the "How this works" link on the Schedule tab reopens it. */
@Composable
internal fun ScheduleGuideSheet(onDismiss: () -> Unit) {
    GlassSheet(onDismissRequest = onDismiss, title = "Your week at a glance") {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            GuideLine(Icons.Outlined.TouchApp, "Tap a class for its room, staff and group.")
            GuideLine(
                Icons.Outlined.Edit,
                "Tap the pencil on a class (or Edit in its sheet) to rename it, change the room, add a note like a " +
                    "quiz, make it every other week or hide it.",
            )
            GuideLine(Icons.Outlined.CalendarMonth, "Tap a free slot to add a class of your own.")
            GuideLine(Icons.Outlined.CalendarViewWeek, "Switch between one day at a time and the whole week grid.")
            GuideLine(Icons.Outlined.SwipeDown, "Pull down to refresh from the portal.")
            GuideLine(Icons.Outlined.IosShare, "Share sends a picture of your week.")
            PrimaryButton(text = "Got it", onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        }
    }
}

@Composable
private fun GuideLine(
    icon: ImageVector,
    text: String,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}
