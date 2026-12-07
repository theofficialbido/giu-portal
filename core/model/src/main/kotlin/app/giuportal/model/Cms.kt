package app.giuportal.model

import kotlinx.serialization.Serializable

/** One row of ViewAllCourseStn: a semester ("season") and its courses. */
@Serializable
data class CmsSemester(
    val seasonId: String,
    val seasonType: SeasonType,
    val title: String,
    val courses: List<CmsCourse>,
)

@Serializable
enum class SeasonType { FALL, WINTER, SPRING, SUMMER, UNKNOWN }

/** A course as CMS lists it. [id] and [seasonId] are the `id`/`sid` query parameters of CourseViewStn.aspx. */
@Serializable
data class CmsCourse(
    val code: String,
    val name: String,
    val id: String,
    val seasonId: String,
)

/** HomePageStn: the active season's courses plus the "unseen items" count per course code. */
@Serializable
data class CmsHome(
    val activeSeasonTitle: String,
    val courses: List<CmsCourse>,
    val unseenCounts: Map<String, Int>,
)

/** CourseViewStn: the description and the weekly items. */
@Serializable
data class CmsCourseContent(
    val description: String,
    val weeks: List<CmsWeek>,
)

@Serializable
data class CmsWeek(
    val title: String,
    val items: List<CmsItem>,
)

@Serializable
data class CmsItem(
    val id: String,
    val title: String,
    /** The label CMS shows in parentheses after the title, e.g. "Lecture Slides", "VoD", "Assignment". */
    val tag: String,
    val kind: CmsItemKind,
    /**
     * Absolute https URL without user-info, or null. Usually on cms.giu-uni.de; a link to any other host is opened only
     * in Custom Tabs, after the user confirms.
     */
    val url: String?,
    val seen: Boolean,
)

@Serializable
enum class CmsItemKind {
    /** `a[download]`: a file served by CMS. */
    FILE,

    /** A recording with a direct file URL (`input.vodbutton[data-url]`). */
    VIDEO_FILE,

    /** A recording only playable in CMS's embedded player (Dacast iframe). Opened in Custom Tabs. */
    VIDEO_PLAYER,

    /** A plain link inside the card. */
    LINK,

    /** Title only, nothing to open. */
    TEXT,
}
