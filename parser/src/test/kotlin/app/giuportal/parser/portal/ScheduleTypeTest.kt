package app.giuportal.parser.portal

import app.giuportal.model.SlotType
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class ScheduleTypeTest {
    @Test
    fun `reads the usual type words`() {
        assertThat(ScheduleParser.type("Lecture")).isEqualTo(SlotType.LECTURE)
        assertThat(ScheduleParser.type("Lect")).isEqualTo(SlotType.LECTURE)
        assertThat(ScheduleParser.type("CSEN 601 Tutorial T05")).isEqualTo(SlotType.TUTORIAL)
        assertThat(ScheduleParser.type("Tut")).isEqualTo(SlotType.TUTORIAL)
        assertThat(ScheduleParser.type("Physics Lab")).isEqualTo(SlotType.LAB)
        assertThat(ScheduleParser.type("Practical")).isEqualTo(SlotType.LAB)
        assertThat(ScheduleParser.type("Project")).isEqualTo(SlotType.PROJECT)
    }

    @Test
    fun `a word that merely contains a type word is not that type`() {
        assertThat(ScheduleParser.type("Electronics")).isEqualTo(SlotType.OTHER)
        assertThat(ScheduleParser.type("Electrical Engineering")).isEqualTo(SlotType.OTHER)
        assertThat(ScheduleParser.type("Institute Constitution")).isEqualTo(SlotType.OTHER)
        assertThat(ScheduleParser.type("Collaboration")).isEqualTo(SlotType.OTHER)
    }
}
