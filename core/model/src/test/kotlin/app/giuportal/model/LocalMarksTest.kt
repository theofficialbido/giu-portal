package app.giuportal.model

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class LocalMarksTest {
    @Test
    fun `add appends new ids and keeps existing places`() {
        assertThat(LocalMarks.add(listOf("a", "b"), listOf("b", "c"))).containsExactly("a", "b", "c").inOrder()
    }

    @Test
    fun `add ignores blanks and repeats`() {
        assertThat(LocalMarks.add(emptyList(), listOf("", " ", "x", "x"))).containsExactly("x")
    }

    @Test
    fun `add with nothing new returns the same list`() {
        val marks = listOf("a")
        assertThat(LocalMarks.add(marks, listOf("a"))).isSameInstanceAs(marks)
    }

    @Test
    fun `add forgets the oldest past the cap`() {
        assertThat(LocalMarks.add(listOf("a", "b", "c"), listOf("d", "e"), cap = 4))
            .containsExactly("b", "c", "d", "e")
            .inOrder()
    }

    @Test
    fun `remove drops only the given ids`() {
        assertThat(LocalMarks.remove(listOf("a", "b", "c"), listOf("b", "zzz"))).containsExactly("a", "c").inOrder()
        assertThat(LocalMarks.remove(listOf("a"), emptyList())).containsExactly("a")
    }

    @Test
    fun `changed lists what a bulk mark would really change`() {
        assertThat(LocalMarks.changed(setOf("a"), listOf("a", "b", "b", ""))).containsExactly("b")
    }

    @Test
    fun `undo restores the previous marks`() {
        val before = listOf("a")
        val ids = LocalMarks.changed(before, listOf("a", "b", "c"))
        val after = LocalMarks.add(before, ids)
        assertThat(LocalMarks.remove(after, ids)).isEqualTo(before)
    }
}
