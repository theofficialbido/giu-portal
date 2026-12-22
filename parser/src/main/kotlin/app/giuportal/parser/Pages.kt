package app.giuportal.parser

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.parser.Parser

/** The page wasn't what the parser expected (e.g. a sign-in page or an error page came back instead). */
open class ParseException(
    message: String,
) : Exception(message)

/** The server sent its "Please sign in again" page instead of content. */
class SignedOutException : ParseException("Signed out")

object Hosts {
    const val PORTAL = "portal.giu-uni.de"
    const val CMS = "cms.giu-uni.de"
    val ALLOWED = setOf(PORTAL, CMS)
}

object Pages {
    /** Hard cap before Jsoup sees anything; the network layer already caps the response, this is defense in depth. */
    const val MAX_HTML_CHARS = 4 * 1024 * 1024

    fun parse(
        html: String,
        baseUri: String,
    ): Document {
        if (html.length > MAX_HTML_CHARS) throw ParseException("Page too large")
        val parser = Parser.htmlParser().setTrackErrors(0)
        return Jsoup.parse(html, baseUri, parser)
    }

    /**
     * True for IIS's "GIU - Please sign in again" page and the CMS/OWA sign-in forms. A page that carries the logged-in
     * user's name label is signed in.
     */
    fun isSignedOut(doc: Document): Boolean {
        if (hasUser(doc)) return false
        val title = doc.title()
        return title.contains("sign in again", ignoreCase = true) ||
            doc.selectFirst("input[type=password]") != null
    }

    /**
     * True when the page carries the logged-in user's label. Signed-in markers seen on the portal and CMS pages: the CMS
     * shows the user name label and a hidden user id; the portal's EXTStudent pages show "user[id]" in the navbar via
     * lbl_login.
     */
    fun hasUser(doc: Document): Boolean =
        listOf(Ids.FULL_NAME, Ids.USER_NAME, Ids.USER_ID, Ids.LOGIN_LABEL, Ids.PORTAL_LOGIN)
            .any { doc.getElementById(it) != null }

    fun requireSignedIn(doc: Document) {
        if (isSignedOut(doc)) throw SignedOutException()
    }
}

/** ASP.NET control ids seen on CMS pages (as found on the CMS pages). */
object Ids {
    private const val PREFIX = "ContentPlaceHolderright_ContentPlaceHoldercontent_"
    const val FULL_NAME = "${PREFIX}LabelFullName"
    const val USER_NAME = "${PREFIX}Labelusername"
    const val USER_ID = "${PREFIX}HiddenFielduser"
    const val LOGIN_LABEL = "ContentPlaceHolderperson_lbl_login"

    /** The portal's (EXTStudent) navbar label with "user[id]". */
    const val PORTAL_LOGIN = "lbl_Account"
    const val COURSES = "${PREFIX}GridViewcourses"
    const val UNSEEN = "${PREFIX}GridViewunseen"
    const val ACTIVE_SEASON = "${PREFIX}Labelseasonactive"
    const val COURSE_DESCRIPTION = "${PREFIX}desc"
}
