package app.giuportal.notify

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MergeAlertsTest {
    @Test
    fun `an unseen alert keeps its updates under the new ones`() {
        assertThat(mergeAlerts(listOf("Exam"), listOf("Grade"), 1)).isEqualTo(Alert(listOf("Exam", "Grade"), 2))
        assertThat(mergeAlerts(listOf("Exam"), emptyList(), 0)).isEqualTo(Alert(listOf("Exam"), 1))
    }

    @Test
    fun `updates that don't fit are still counted`() {
        val alert = mergeAlerts(listOf("a", "b"), listOf("c", "d", "e", "f", "g", "h"), 9)
        assertThat(alert.lines).containsExactly("a", "b", "c", "d", "e", "f").inOrder()
        assertThat(alert.count).isEqualTo(11)
    }
}
