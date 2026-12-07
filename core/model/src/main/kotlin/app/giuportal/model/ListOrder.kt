package app.giuportal.model

/**
 * The user's own order for a list the portal gives us (their courses), kept as a list of keys. Pure, so the rules for
 * new and vanished items are tested rather than trusted.
 */
object ListOrder {
    /**
     * [items] arranged by the saved [order]. Items whose key is not in [order] (new courses) go to the end in their
     * given order; keys in [order] that no longer exist are ignored; nothing is ever dropped or duplicated, even if
     * two items share a key (they stay together, in their given order).
     */
    fun <T> ordered(
        items: List<T>,
        order: List<String>,
        key: (T) -> String,
    ): List<T> {
        if (order.isEmpty()) return items
        val rank = HashMap<String, Int>()
        order.forEachIndexed { i, k -> rank.putIfAbsent(k, i) }
        // sortedBy is stable, so unranked items keep their given order after the ranked ones.
        return items.sortedBy { rank[key(it)] ?: Int.MAX_VALUE }
    }

    /** [list] with the item at [from] moved to [to] (clamped to the list). Out-of-range [from] changes nothing. */
    fun <T> move(
        list: List<T>,
        from: Int,
        to: Int,
    ): List<T> {
        if (from !in list.indices) return list
        val target = to.coerceIn(0, list.lastIndex)
        if (target == from) return list
        val m = list.toMutableList()
        m.add(target, m.removeAt(from))
        return m
    }
}
