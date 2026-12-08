package app.giuportal.core.data.update

/**
 * Version names compared numerically, part by part: `1.9` < `1.10`, `1.22` < `1.23`, and `1.0.0` == `1.0` (missing
 * parts count as 0). A leading `v` (release tags) and any suffix after `-`, `+` or a space (`1.1.0-debug`) are ignored.
 * A part that isn't a number counts by its leading digits (`2rc1` as 2), or as 0.
 */
object AppVersion {
    private const val MAX_PARTS = 6
    private val LEADING_DIGITS = Regex("""^\d{1,9}""")

    fun parts(version: String): List<Int> =
        version
            .trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
            .substringBefore(' ')
            .split('.')
            .take(MAX_PARTS)
            .map { part -> LEADING_DIGITS.find(part)?.value?.toInt() ?: 0 }
            .dropLastWhile { it == 0 }

    /** Negative, zero or positive as [a] is older than, the same as, or newer than [b]. */
    fun compare(
        a: String,
        b: String,
    ): Int {
        val x = parts(a)
        val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val diff = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return 0
    }

    fun isNewer(
        candidate: String,
        current: String,
    ): Boolean = compare(candidate, current) > 0

    /** A version name with something to compare: at least one non-zero number. */
    fun isValid(version: String): Boolean = parts(version).isNotEmpty()
}
