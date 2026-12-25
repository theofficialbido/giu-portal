package app.giuportal.model

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * A local override of one schedule cell (day + period). Never leaves the phone.
 *
 * On a portal slot it can rename it, change the room or type, add a [note] ("Quiz 2") or hide it. On an empty cell
 * it adds a class of its own ([label] required). [biweeklyFrom] makes the cell happen only every other week, counted
 * from the week containing that date.
 */
@Serializable
data class ScheduleEdit(
    val day: DayOfWeek,
    val slot: Int,
    /** Replaces the course label when not null. */
    val label: String? = null,
    val location: String? = null,
    /** Hides the portal's slot (e.g. a lecture you don't attend). */
    val hidden: Boolean = false,
    /** Overrides the session type (for added slots, what it is). */
    val type: SlotType? = null,
    /** Short reminder shown with the slot, such as "Quiz 2". */
    val note: String? = null,
    @Serializable(LocalDateSerializer::class) val biweeklyFrom: LocalDate? = null,
)

/** What a cell shows after local edits are applied. */
data class DisplaySlot(
    val day: DayOfWeek,
    val slot: Int,
    val title: String,
    /** Room and group joined with " · " (what the widget and Home show). */
    val subtitle: String,
    val type: SlotType,
    val edited: Boolean,
    val location: String = "",
    val note: String? = null,
    /** True when the cell only happens every other week. */
    val biweekly: Boolean = false,
    /** For an every-other-week cell, a date in a week when it happens (see [ScheduleMath.onWeek]). */
    val biweeklyFrom: LocalDate? = null,
    /** The portal's own slot, or null for a class the user added. */
    val portal: ScheduleSlot? = null,
)

object ScheduleMath {
    /** GIU's teaching week. Friday is off. */
    val WEEK =
        listOf(
            DayOfWeek.SATURDAY,
            DayOfWeek.SUNDAY,
            DayOfWeek.MONDAY,
            DayOfWeek.TUESDAY,
            DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY,
        )

    /**
     * The week as the user sees it: portal slots with their edits applied, plus the classes the user added.
     * With [weekOf], every-other-week cells that don't happen in that week are left out; without it they all show.
     */
    fun apply(
        slots: List<ScheduleSlot>,
        edits: List<ScheduleEdit>,
        weekOf: LocalDate? = null,
    ): List<DisplaySlot> {
        val byCell = edits.associateBy { it.day to it.slot }

        fun happens(edit: ScheduleEdit?): Boolean {
            val from = edit?.biweeklyFrom ?: return true
            return weekOf == null || onWeek(from, weekOf)
        }
        val fromPortal =
            slots.mapNotNull { s ->
                val edit = byCell[s.day to s.slot]
                if (edit?.hidden == true || !happens(edit)) return@mapNotNull null
                val location = edit?.location ?: s.location
                DisplaySlot(
                    day = s.day,
                    slot = s.slot,
                    title = edit?.label ?: s.courseName.ifEmpty { s.courseCode },
                    subtitle = listOf(location, s.group).filter { it.isNotBlank() }.joinToString(" · "),
                    type = edit?.type ?: s.type,
                    edited = edit != null,
                    location = location,
                    note = edit?.note,
                    biweekly = edit?.biweeklyFrom != null,
                    biweeklyFrom = edit?.biweeklyFrom,
                    portal = s,
                )
            }
        val portalCells = slots.map { it.day to it.slot }.toSet()
        val added =
            edits
                .filter { (it.day to it.slot) !in portalCells && !it.hidden && it.label != null && happens(it) }
                .map {
                    DisplaySlot(
                        day = it.day,
                        slot = it.slot,
                        title = it.label.orEmpty(),
                        subtitle = it.location.orEmpty(),
                        type = it.type ?: SlotType.OTHER,
                        edited = true,
                        location = it.location.orEmpty(),
                        note = it.note,
                        biweekly = it.biweeklyFrom != null,
                        biweeklyFrom = it.biweeklyFrom,
                    )
                }
        return (fromPortal + added).sortedWith(compareBy({ WEEK.indexOf(it.day) }, { it.slot }))
    }

    /** The classes on [date] (that day's weekday, in that date's teaching week). */
    fun onDate(
        slots: List<ScheduleSlot>,
        edits: List<ScheduleEdit>,
        date: LocalDate,
    ): List<DisplaySlot> = apply(slots, edits, date).filter { it.day == date.dayOfWeek }

    /**
     * A date in the week the Schedule screen should show: [today], or once this week has no class left, the next day
     * that has one (looking two weeks ahead, so every-other-week classes are found).
     */
    fun shownDate(
        slots: List<ScheduleSlot>,
        edits: List<ScheduleEdit>,
        today: LocalDate,
    ): LocalDate {
        val next =
            (0L until 2L * DayOfWeek.entries.size)
                .map { today.plusDays(it) }
                .firstOrNull { onDate(slots, edits, it).isNotEmpty() }
        return next?.takeIf { weekStart(it) != weekStart(today) } ?: today
    }

    /** GIU weeks start on Saturday. */
    fun weekStart(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.SATURDAY))

    /** True when [date]'s week is an even number of weeks after [from]'s: an every-other-week cell happens then. */
    fun onWeek(
        from: LocalDate,
        date: LocalDate,
    ): Boolean = ChronoUnit.WEEKS.between(weekStart(from), weekStart(date)) % 2 == 0L

    /** The slot running now or the next one today; null if the day is over. */
    fun nextToday(
        slots: List<DisplaySlot>,
        timings: SlotTimings,
        now: LocalDateTime,
    ): Pair<DisplaySlot, SlotTime>? {
        val time = now.toLocalTime()
        return slots
            .filter { it.day == now.dayOfWeek }
            .mapNotNull { s -> timings.slots.getOrNull(s.slot - 1)?.let { s to it } }
            .sortedBy { it.second.start }
            .firstOrNull { (_, t) -> t.end > time }
    }

    fun isRunning(
        time: SlotTime,
        now: LocalTime,
    ) = now >= time.start && now < time.end
}

/** German scale used by GIU: 0.7 (best) to 5.0 (fail), weighted by credit hours. */
object Gpa {
    const val BEST = 0.7
    const val FAIL = 5.0

    data class Entry(
        val name: String,
        val hours: Double,
        val grade: Double,
    )

    fun compute(entries: List<Entry>): Double? {
        val valid = entries.filter { it.hours > 0 && it.grade in BEST..FAIL }
        val hours = valid.sumOf { it.hours }
        if (hours == 0.0) return null
        return valid.sumOf { it.hours * it.grade } / hours
    }
}
