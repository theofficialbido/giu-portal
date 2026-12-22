package app.giuportal.model

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.LocalDate

class ScheduleMathTest {
    private val math =
        ScheduleSlot(DayOfWeek.SUNDAY, 1, "MATH301", "Math III", SlotType.LECTURE, "H1", "Dr. A", "T12")
    private val lab =
        ScheduleSlot(DayOfWeek.MONDAY, 3, "CSEN602", "Networks", SlotType.LAB, "C3.101", "Eng. B", "P5")

    // Saturday 18 Oct 2025 starts a GIU week.
    private val week0 = LocalDate.of(2025, 10, 18)

    @Test
    fun `the schedule shows next week once this week's classes are over`() {
        val slots = listOf(math, lab) // Sunday and Monday
        val monday = week0.plusDays(2)
        assertThat(ScheduleMath.shownDate(slots, emptyList(), monday)).isEqualTo(monday)
        assertThat(ScheduleMath.shownDate(slots, emptyList(), monday.plusDays(1))).isEqualTo(week0.plusDays(8))
        assertThat(ScheduleMath.shownDate(emptyList(), emptyList(), monday)).isEqualTo(monday)
    }

    @Test
    fun `portal slots pass through unedited`() {
        val shown = ScheduleMath.apply(listOf(math), emptyList())
        assertThat(shown).hasSize(1)
        assertThat(shown[0].title).isEqualTo("Math III")
        assertThat(shown[0].subtitle).isEqualTo("H1 · T12")
        assertThat(shown[0].edited).isFalse()
        assertThat(shown[0].portal).isEqualTo(math)
    }

    @Test
    fun `an edit renames, moves rooms, retypes and adds a note`() {
        val edit =
            ScheduleEdit(
                DayOfWeek.SUNDAY,
                1,
                label = "Maths",
                location = "H2",
                type = SlotType.TUTORIAL,
                note = "Quiz 2",
            )
        val s = ScheduleMath.apply(listOf(math), listOf(edit)).single()
        assertThat(s.title).isEqualTo("Maths")
        assertThat(s.location).isEqualTo("H2")
        assertThat(s.subtitle).isEqualTo("H2 · T12")
        assertThat(s.type).isEqualTo(SlotType.TUTORIAL)
        assertThat(s.note).isEqualTo("Quiz 2")
        assertThat(s.edited).isTrue()
    }

    @Test
    fun `hidden slots disappear and added classes appear in week order`() {
        val hide = ScheduleEdit(DayOfWeek.SUNDAY, 1, hidden = true)
        val add =
            ScheduleEdit(DayOfWeek.SATURDAY, 2, label = "Study group", location = "Library", type = SlotType.OTHER)
        val shown = ScheduleMath.apply(listOf(math, lab), listOf(hide, add))
        assertThat(shown.map { it.title }).containsExactly("Study group", "Networks").inOrder()
        assertThat(shown[0].portal).isNull()
    }

    @Test
    fun `an added class needs a title`() {
        val blank = ScheduleEdit(DayOfWeek.SATURDAY, 2, location = "Library")
        assertThat(ScheduleMath.apply(emptyList(), listOf(blank))).isEmpty()
    }

    @Test
    fun `every-other-week cells show on alternate weeks only`() {
        val biweekly = ScheduleEdit(DayOfWeek.MONDAY, 3, biweeklyFrom = week0.plusDays(2))
        val slots = listOf(lab)
        assertThat(ScheduleMath.apply(slots, listOf(biweekly), week0)).hasSize(1)
        assertThat(ScheduleMath.apply(slots, listOf(biweekly), week0.plusWeeks(1))).isEmpty()
        assertThat(ScheduleMath.apply(slots, listOf(biweekly), week0.plusWeeks(2)).single().biweekly).isTrue()
        // A week before the anchor counts too.
        assertThat(ScheduleMath.apply(slots, listOf(biweekly), week0.minusWeeks(1))).isEmpty()
        // Without a week, everything shows.
        assertThat(ScheduleMath.apply(slots, listOf(biweekly))).hasSize(1)
    }

    @Test
    fun `an every-other-week cell carries its anchor date for readers that decide later`() {
        val from = week0.plusDays(2)
        val biweekly = ScheduleEdit(DayOfWeek.MONDAY, 3, biweeklyFrom = from)
        val shown = ScheduleMath.apply(listOf(lab), listOf(biweekly)).single()
        assertThat(shown.biweeklyFrom).isEqualTo(from)
        // The widget keeps one snapshot for many weeks and asks onWeek when it draws.
        assertThat(ScheduleMath.onWeek(from, week0)).isTrue()
        assertThat(ScheduleMath.onWeek(from, week0.plusWeeks(1))).isFalse()
        assertThat(ScheduleMath.onWeek(from, week0.plusWeeks(2))).isTrue()
    }

    @Test
    fun `weeks start on Saturday`() {
        val friday = week0.plusDays(6)
        assertThat(ScheduleMath.weekStart(friday)).isEqualTo(week0)
        assertThat(ScheduleMath.weekStart(friday.plusDays(1))).isEqualTo(week0.plusWeeks(1))
        assertThat(ScheduleMath.onWeek(week0, friday)).isTrue()
    }

    @Test
    fun `onDate keeps only that weekday`() {
        val monday = week0.plusDays(2)
        assertThat(ScheduleMath.onDate(listOf(math, lab), emptyList(), monday).map { it.title })
            .containsExactly("Networks")
    }
}
