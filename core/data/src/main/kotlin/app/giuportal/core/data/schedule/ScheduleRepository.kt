package app.giuportal.core.data.schedule

import app.giuportal.core.data.db.ScheduleEditEntity
import app.giuportal.core.data.portal.PortalRepository
import app.giuportal.core.data.session.Session
import app.giuportal.model.DisplaySlot
import app.giuportal.model.ScheduleEdit
import app.giuportal.model.ScheduleMath
import app.giuportal.model.ScheduleSlot
import app.giuportal.model.SlotTimings
import app.giuportal.model.SlotType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** The portal's timetable plus the user's local edits, both from the encrypted database. */
data class ScheduleData(
    val slots: List<ScheduleSlot> = emptyList(),
    val edits: List<ScheduleEdit> = emptyList(),
    val fetchedAt: Instant? = null,
)

/** Longest title, room or note an edit may store. */
private const val MAX_FIELD = 80

/**
 * The portal schedule with the user's local edits applied. Edits never leave the phone and are never sent to GIU;
 * the portal's own data stays untouched underneath, so removing an edit restores the original.
 */
@Singleton
class ScheduleRepository
    @Inject
    constructor(
        private val portal: PortalRepository,
        private val session: Session,
    ) {
        @OptIn(ExperimentalCoroutinesApi::class)
        fun edits(): Flow<List<ScheduleEdit>> =
            session.databaseFlow.flatMapLatest { db ->
                db?.scheduleEdits()?.observe()?.map { rows -> rows.mapNotNull { it.toModel() } } ?: flowOf(emptyList())
            }

        fun data(): Flow<ScheduleData> =
            combine(portal.schedule(), edits()) { cached, edits ->
                ScheduleData(
                    cached?.value.orEmpty().filter { it.slot <= SlotTimings.MAX_SLOT },
                    edits.filter { it.slot <= SlotTimings.MAX_SLOT },
                    cached?.fetchedAt,
                )
            }

        /** The week containing [weekOf], as shown: edits applied, off-week every-other-week cells left out. */
        fun display(weekOf: LocalDate = LocalDate.now()): Flow<List<DisplaySlot>> =
            data().map { ScheduleMath.apply(it.slots, it.edits, weekOf) }

        /** Every cell with its edits, every-other-week ones included (marked), for a reader that decides per day. */
        fun displayAll(): Flow<List<DisplaySlot>> = data().map { ScheduleMath.apply(it.slots, it.edits) }

        suspend fun save(edit: ScheduleEdit) {
            session.requireDatabase().scheduleEdits().put(edit.toEntity())
        }

        /** Removes the edit on a cell: a portal slot goes back to what the portal says; an added class is deleted. */
        suspend fun remove(
            day: DayOfWeek,
            slot: Int,
        ) {
            session.requireDatabase().scheduleEdits().delete(day.name, slot)
        }
    }

private fun String?.clean(): String? = this?.trim()?.take(MAX_FIELD)?.ifBlank { null }

internal fun ScheduleEdit.toEntity() =
    ScheduleEditEntity(
        day = day.name,
        slot = slot,
        label = label.clean(),
        location = location.clean(),
        hidden = hidden,
        type = type?.name,
        note = note.clean(),
        biweeklyFrom = biweeklyFrom?.toString(),
    )

/** Null for a row this version can't read (an unknown day name), so one bad row can't break the schedule. */
internal fun ScheduleEditEntity.toModel(): ScheduleEdit? {
    val dayOfWeek = runCatching { DayOfWeek.valueOf(day) }.getOrNull() ?: return null
    return ScheduleEdit(
        day = dayOfWeek,
        slot = slot,
        label = label,
        location = location,
        hidden = hidden,
        type = type?.let { t -> SlotType.entries.firstOrNull { it.name == t } },
        note = note,
        biweeklyFrom = biweeklyFrom?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
    )
}
