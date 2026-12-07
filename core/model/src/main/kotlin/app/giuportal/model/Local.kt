package app.giuportal.model

import kotlinx.serialization.Serializable
import java.time.LocalTime

/** Start/end of each numbered period. Default = GIU's timetable header; synced and editable. */
@Serializable
data class SlotTimings(
    val slots: List<SlotTime>,
) {
    /** Only the first [MAX_SLOT] periods are used: the portal still lists later ones, but they are not shown. */
    fun capped(): SlotTimings = if (slots.size > MAX_SLOT) SlotTimings(slots.take(MAX_SLOT)) else this

    companion object {
        const val MAX_SLOT = 5

        val Default =
            SlotTimings(
                listOf(
                    SlotTime(LocalTime.of(8, 30), LocalTime.of(10, 0)),
                    SlotTime(LocalTime.of(10, 15), LocalTime.of(11, 45)),
                    SlotTime(LocalTime.of(12, 0), LocalTime.of(13, 30)),
                    SlotTime(LocalTime.of(13, 45), LocalTime.of(15, 15)),
                    SlotTime(LocalTime.of(15, 45), LocalTime.of(17, 15)),
                ),
            )
    }
}

@Serializable
data class SlotTime(
    @Serializable(LocalTimeSerializer::class) val start: LocalTime,
    @Serializable(LocalTimeSerializer::class) val end: LocalTime,
)

/** Sections of the portal, each synced and cached separately. */
@Serializable
enum class PortalSection { SCHEDULE, EXAMS, GRADES, ATTENDANCE, TRANSCRIPT, FINANCIALS, EVALUATE, NOTIFICATIONS }
