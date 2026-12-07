package app.giuportal.core.data

import app.giuportal.network.GiuHosts
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/** CMS pages, loaded straight from the phone. */
object CmsEndpoints {
    private const val BASE = "https://${GiuHosts.CMS}/apps/student"

    val HOME: HttpUrl = "$BASE/HomePageStn.aspx".toHttpUrl()
    val ALL_COURSES: HttpUrl = "$BASE/ViewAllCourseStn.aspx".toHttpUrl()
    val NOTIFICATIONS: HttpUrl = "$BASE/AllNotification.aspx".toHttpUrl()

    fun course(
        id: String,
        seasonId: String,
    ): HttpUrl =
        "$BASE/CourseViewStn.aspx"
            .toHttpUrl()
            .newBuilder()
            .addQueryParameter("id", id)
            .addQueryParameter("sid", seasonId)
            .build()
}

/**
 * Portal pages. Only the entry point is fixed
 * (`/GIUb/Default.aspx`); every other path is discovered from the portal menu after sign-in.
 */
object PortalEndpoints {
    val DEFAULT: HttpUrl = "https://${GiuHosts.PORTAL}/GIUb/Default.aspx".toHttpUrl()
}
