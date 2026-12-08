package app.giuportal.model

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalTime

class ExamSerializationTest {
    @Test
    fun `an exam cached before the raw text fields still decodes`() {
        val old =
            """{"courseCode":"CSEN601","courseName":"Arch","type":"Final","date":"2026-11-28",""" +
                """"start":"09:00","end":null,"hall":"H1","seat":"5"}"""
        val exam = Json.decodeFromString(Exam.serializer(), old)
        assertThat(exam.date).isEqualTo(LocalDate.of(2026, 11, 28))
        assertThat(exam.start).isEqualTo(LocalTime.of(9, 0))
        assertThat(exam.dateText).isEmpty()
        assertThat(exam.timeText).isEmpty()
    }

    @Test
    fun `raw text fields round-trip`() {
        val exam = Exam("PHYS101", "Physics I", "Final", null, null, null, "", "", "Week 15 (TBA)", "Morning")
        assertThat(
            Json.decodeFromString(Exam.serializer(), Json.encodeToString(Exam.serializer(), exam)),
        ).isEqualTo(exam)
    }
}
