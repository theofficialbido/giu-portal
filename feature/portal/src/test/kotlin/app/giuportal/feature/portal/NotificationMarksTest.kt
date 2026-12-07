package app.giuportal.feature.portal

import app.giuportal.model.PortalNotification
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate

class NotificationMarksTest {
    private val today = LocalDate.of(2026, 11, 30)

    private fun n(
        id: String,
        daysAgo: Long?,
    ) = PortalNotification(id, "t$id", "", daysAgo?.let { today.minusDays(it) }, "")

    private val list = listOf(n("new", 1), n("old", 30), n("undated", null), n("newer", 0))

    @Test
    fun `a recent notification is unread until marked read`() {
        assertThat(n("a", 2).isUnread(NotificationMarks(), today)).isTrue()
        assertThat(n("a", 2).isUnread(NotificationMarks(read = setOf("a")), today)).isFalse()
    }

    @Test
    fun `old and undated notifications are never new`() {
        assertThat(n("a", 30).isUnread(NotificationMarks(), today)).isFalse()
        assertThat(n("a", null).isUnread(NotificationMarks(), today)).isFalse()
    }

    @Test
    fun `visible list leaves out hidden ones and keeps order`() {
        val marks = NotificationMarks(hidden = setOf("old"))
        assertThat(
            list.visibleFor(marks, hiddenOnly = false).map {
                it.id
            },
        ).containsExactly("new", "undated", "newer").inOrder()
    }

    @Test
    fun `hidden list holds only hidden ones`() {
        val marks = NotificationMarks(hidden = setOf("old", "gone"))
        assertThat(list.visibleFor(marks, hiddenOnly = true).map { it.id }).containsExactly("old")
    }
}
