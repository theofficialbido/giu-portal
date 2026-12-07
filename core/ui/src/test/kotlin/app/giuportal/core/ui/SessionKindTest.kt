package app.giuportal.core.ui

import app.giuportal.model.SlotType
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SessionKindTest {
    @Test
    fun `every slot type maps to its kind`() {
        val kinds = SlotType.entries.associateWith { sessionKindOf(it.name) }
        assertThat(kinds)
            .containsExactly(
                SlotType.LECTURE,
                SessionKind.Lecture,
                SlotType.TUTORIAL,
                SessionKind.Tutorial,
                SlotType.LAB,
                SessionKind.Lab,
                SlotType.PROJECT,
                SessionKind.Other,
                SlotType.QUIZ,
                SessionKind.Quiz,
                SlotType.OTHER,
                SessionKind.Other,
            )
    }
}
