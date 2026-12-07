package app.giuportal.model

/**
 * Local-only marks on things the portal owns (a notification is read, or hidden from the list). Stored as lists of
 * ids, oldest first, so the cap can forget the oldest marks. Nothing here talks to the portal.
 */
object LocalMarks {
    /** Marks kept per kind; more than any student has notifications, but bounded so the settings file can't grow forever. */
    const val MAX_MARKS = 500

    /** [marks] plus [ids] (already-present ids keep their place), trimmed to the newest [cap]. Blank ids are ignored. */
    fun add(
        marks: List<String>,
        ids: Collection<String>,
        cap: Int = MAX_MARKS,
    ): List<String> {
        val fresh = ids.filter { it.isNotBlank() }.distinct().filter { it !in marks }
        if (fresh.isEmpty()) return marks
        return (marks + fresh).takeLast(cap)
    }

    /** [marks] without [ids]. */
    fun remove(
        marks: List<String>,
        ids: Collection<String>,
    ): List<String> {
        if (ids.isEmpty()) return marks
        val gone = ids.toSet()
        return marks.filter { it !in gone }
    }

    /** The ids in [ids] that are not yet in [marks]: what a bulk "mark" would really change (and what Undo must undo). */
    fun changed(
        marks: Collection<String>,
        ids: Collection<String>,
    ): List<String> {
        val have = marks.toSet()
        return ids.filter { it.isNotBlank() && it !in have }.distinct()
    }
}
