package app.giuportal.parser

import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.net.URI

/**
 * Everything read from a portal or CMS page is untrusted (a compromised server, or a classmate's text that ends up in a
 * course page). These helpers are the only way parsers turn markup into strings.
 */
object Untrusted {
    const val SHORT = 200
    const val MEDIUM = 500
    const val LONG = 20_000
    private const val MAX_URL = 2048

    private val ID = Regex("^[A-Za-z0-9_-]{1,40}$")

    /**
     * Keeps only letters, marks, numbers, punctuation, symbols and spaces (a category allowlist). That drops control
     * characters, bidi overrides (which can make "exe.pdf" display as "fdp.exe"), zero-width characters, private-use
     * and unassigned code points. Whitespace is collapsed and the result is capped at [max] characters.
     */
    fun text(
        raw: String?,
        max: Int = MEDIUM,
        keepNewlines: Boolean = false,
    ): String {
        if (raw.isNullOrEmpty()) return ""
        val out = StringBuilder(minOf(raw.length, max))
        var pendingSpace = false
        var pendingNewline = false
        var i = 0
        while (i < raw.length && out.length < max) {
            val cp = raw.codePointAt(i)
            i += Character.charCount(cp)
            when {
                cp == '\n'.code && keepNewlines -> {
                    pendingNewline = true
                }

                Character.isWhitespace(cp) || Character.isSpaceChar(cp) -> {
                    pendingSpace = true
                }

                isAllowed(cp) -> {
                    if (out.isNotEmpty()) {
                        if (pendingNewline) {
                            out.append('\n')
                        } else if (pendingSpace) {
                            out.append(' ')
                        }
                    }
                    pendingSpace = false
                    pendingNewline = false
                    out.appendCodePoint(cp)
                }
            }
        }
        return out.toString()
    }

    fun text(
        element: Element?,
        max: Int = MEDIUM,
    ): String = text(element?.text(), max)

    /** Text with paragraph structure: block elements and `<br>` become newlines. No markup survives. */
    fun blockText(
        element: Element?,
        max: Int = LONG,
    ): String {
        if (element == null) return ""
        val sb = StringBuilder()

        fun walk(node: Node) {
            when (node) {
                is TextNode -> {
                    sb.append(node.wholeText)
                }

                is Element -> {
                    val block = node.isBlock || node.normalName() == "br"
                    if (block) sb.append('\n')
                    node.childNodes().forEach(::walk)
                    if (block) sb.append('\n')
                }
            }
        }
        walk(element)
        return text(sb.toString(), max, keepNewlines = true)
    }

    /** An identifier used in URLs (course id, season id, content id). Anything unexpected becomes "". */
    fun id(raw: String?): String = raw?.trim()?.takeIf { ID.matches(it) } ?: ""

    /**
     * Resolves a link from a page. Returns an https URL without user-info or fragment, or null.
     * Plain-http links to [allowedHosts] are upgraded to https (we only ever talk to them over TLS); plain-http links
     * elsewhere are dropped. Links to other https hosts are kept: the UI opens them only after confirmation.
     */
    @Suppress("ReturnCount") // every early return rejects a link
    fun url(
        raw: String?,
        base: String,
        allowedHosts: Set<String>,
    ): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.length > MAX_URL) return null
        val resolved =
            try {
                URI(base).resolve(URI(encodeStray(trimmed.replace(" ", "%20"))))
            } catch (_: Exception) {
                return null
            }
        val scheme = resolved.scheme?.lowercase() ?: return null
        val host = resolved.host?.lowercase() ?: return null
        val https =
            when (scheme) {
                "https" -> true
                "http" -> if (host in allowedHosts) false else return null
                else -> return null // javascript:, file:, data:, content:, intent: ...
            }
        if (!HOST.matches(host)) return null
        val port = if (https && resolved.port != -1 && resolved.port != 443) ":${resolved.port}" else ""
        val path = resolved.rawPath?.ifEmpty { "/" } ?: "/"
        val query = resolved.rawQuery?.let { "?$it" }.orEmpty()
        return "https://$host$port$path$query"
    }

    /**
     * Percent-encodes what browsers accept in a path or query but [URI] refuses ("Lec[1].pdf", "50%.pdf"). Never touches
     * the authority, and a backslash stays refused: browsers read it as "/", so it could disguise the host.
     */
    private fun encodeStray(link: String): String {
        val authority = AUTHORITY.find(link)?.value.orEmpty()
        return authority + link.substring(authority.length).replace(STRAY) { "%%%02X".format(it.value.single().code) }
    }

    private val AUTHORITY = Regex("""^(?:[A-Za-z][A-Za-z0-9+.\-]*:)?//[^/?#]*""")
    private val STRAY = Regex("""[\[\]|{}^]|%(?![0-9A-Fa-f]{2})""")

    private val HOST = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)*$")

    private fun isAllowed(cp: Int): Boolean =
        when (Character.getType(cp).toByte()) {
            Character.UPPERCASE_LETTER, Character.LOWERCASE_LETTER, Character.TITLECASE_LETTER,
            Character.MODIFIER_LETTER, Character.OTHER_LETTER,
            Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.COMBINING_SPACING_MARK,
            Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER,
            Character.CONNECTOR_PUNCTUATION, Character.DASH_PUNCTUATION, Character.START_PUNCTUATION,
            Character.END_PUNCTUATION, Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION,
            Character.OTHER_PUNCTUATION,
            Character.MATH_SYMBOL, Character.CURRENCY_SYMBOL, Character.MODIFIER_SYMBOL, Character.OTHER_SYMBOL,
            -> true

            else -> false
        }
}
