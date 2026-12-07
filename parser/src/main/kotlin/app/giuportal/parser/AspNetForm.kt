package app.giuportal.parser

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/**
 * The state of an ASP.NET WebForms page, needed to post back (switching semesters, paging). Field order is kept,
 * because some pages validate __EVENTVALIDATION against it.
 */
class AspNetForm(
    /** Absolute https URL to post to, on the same host as the page. */
    val action: String,
    val fields: List<Pair<String, String>>,
    /** `<select>` name → (value, label) options, for the UI to offer e.g. a semester picker. */
    val selects: Map<String, List<Pair<String, String>>>,
) {
    /** Fields for a postback triggered by [eventTarget] (a control's UniqueID), with [overrides] applied. */
    fun postBack(
        eventTarget: String,
        eventArgument: String = "",
        overrides: Map<String, String> = emptyMap(),
    ): List<Pair<String, String>> {
        val base =
            fields
                .filterNot { it.first == "__EVENTTARGET" || it.first == "__EVENTARGUMENT" }
                .map { (k, v) -> k to (overrides[k] ?: v) }
        val extra = overrides.filterKeys { key -> base.none { it.first == key } }.toList()
        return listOf("__EVENTTARGET" to eventTarget, "__EVENTARGUMENT" to eventArgument) + base + extra
    }

    companion object {
        private val POSTBACK = Regex("""__doPostBack\(\s*'([^']{0,200})'\s*,\s*'([^']{0,200})'\s*\)""")

        fun parse(doc: Document): AspNetForm? {
            val form = doc.selectFirst("form:has(input[name=__VIEWSTATE])") ?: return null
            val page = doc.location()
            val action = Untrusted.url(form.attr("action").ifEmpty { page }, page, Hosts.ALLOWED) ?: return null
            if (hostOf(action) != hostOf(page)) return null

            val fields = mutableListOf<Pair<String, String>>()
            val selects = mutableMapOf<String, List<Pair<String, String>>>()
            for (el in form.select("input[name], select[name], textarea[name]")) {
                val name = el.attr("name")
                when (el.normalName()) {
                    "input" -> {
                        inputValue(el)?.let { fields += name to it }
                    }

                    "select" -> {
                        val options = el.select("option")
                        selects[name] = options.map { it.attr("value") to Untrusted.text(it, Untrusted.SHORT) }
                        val selected = options.firstOrNull { it.hasAttr("selected") } ?: options.firstOrNull()
                        selected?.let { fields += name to it.attr("value") }
                    }

                    "textarea" -> {
                        fields += name to el.wholeText()
                    }
                }
            }
            return AspNetForm(action, fields, selects)
        }

        /** Every `__doPostBack('target','arg')` on the page: used to map a page's flows. */
        fun postBackTargets(doc: Document): List<Pair<String, String>> =
            doc
                .select("[href*=__doPostBack], [onclick*=__doPostBack], [onchange*=__doPostBack]")
                .flatMap { el ->
                    val js = el.attr("href") + " " + el.attr("onclick") + " " + el.attr("onchange")
                    POSTBACK.findAll(js).map { it.groupValues[1] to it.groupValues[2] }.toList()
                }.distinct()

        private fun inputValue(el: Element): String? =
            when (el.attr("type").lowercase()) {
                "submit", "button", "image", "reset", "file" -> null

                // only the clicked button is sent
                "checkbox", "radio" -> if (el.hasAttr("checked")) el.attr("value").ifEmpty { "on" } else null

                else -> el.attr("value")
            }

        private fun hostOf(url: String) = java.net.URI(url).host
    }
}
