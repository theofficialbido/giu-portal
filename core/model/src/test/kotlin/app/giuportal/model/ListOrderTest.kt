package app.giuportal.model

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class ListOrderTest {
    private val items = listOf("A", "B", "C", "D")

    private fun ordered(order: List<String>) = ListOrder.ordered(items, order) { it }

    @Test
    fun `no saved order keeps the given order`() {
        assertThat(ordered(emptyList())).isEqualTo(items)
    }

    @Test
    fun `saved order wins`() {
        assertThat(ordered(listOf("C", "A", "D", "B"))).containsExactly("C", "A", "D", "B").inOrder()
    }

    @Test
    fun `new items go to the end in their given order`() {
        assertThat(ordered(listOf("C", "A"))).containsExactly("C", "A", "B", "D").inOrder()
    }

    @Test
    fun `vanished items in the saved order are ignored`() {
        assertThat(ordered(listOf("Z", "D", "Y", "B"))).containsExactly("D", "B", "A", "C").inOrder()
    }

    @Test
    fun `duplicate keys in the saved order use the first place`() {
        assertThat(ordered(listOf("B", "A", "B"))).containsExactly("B", "A", "C", "D").inOrder()
    }

    @Test
    fun `items sharing a key are all kept together`() {
        val dupes = listOf("A", "B", "A2", "C")
        val out = ListOrder.ordered(dupes, listOf("C", "A")) { it.take(1) }
        assertThat(out).containsExactly("C", "A", "A2", "B").inOrder()
    }

    @Test
    fun `an empty list stays empty`() {
        assertThat(ListOrder.ordered(emptyList<String>(), listOf("A")) { it }).isEmpty()
    }

    @Test
    fun `move shifts and clamps`() {
        assertThat(ListOrder.move(listOf("a", "b", "c"), 0, 1)).containsExactly("b", "a", "c").inOrder()
        assertThat(ListOrder.move(listOf("a", "b", "c"), 2, -5)).containsExactly("c", "a", "b").inOrder()
        assertThat(ListOrder.move(listOf("a", "b", "c"), 0, 99)).containsExactly("b", "c", "a").inOrder()
    }

    @Test
    fun `move with a bad index or the same place changes nothing`() {
        val l = listOf("a", "b", "c")
        assertThat(ListOrder.move(l, 7, 0)).isEqualTo(l)
        assertThat(ListOrder.move(l, -1, 0)).isEqualTo(l)
        assertThat(ListOrder.move(l, 1, 1)).isEqualTo(l)
    }
}
