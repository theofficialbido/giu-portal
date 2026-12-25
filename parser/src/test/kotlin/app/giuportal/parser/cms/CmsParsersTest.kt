package app.giuportal.parser.cms

import app.giuportal.model.CmsItemKind
import app.giuportal.model.SeasonType
import app.giuportal.parser.Fixtures
import app.giuportal.parser.Pages
import app.giuportal.parser.SignedOutException
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class CmsParsersTest {
    private val base = "https://cms.giu-uni.de/apps/student/"

    @Test
    fun `semesters skip non-semester headers and keep table order`() {
        val semesters =
            CmsSemestersParser.parse(
                Fixtures.read("cms/synthetic/view_all_courses.html"),
                base + "ViewAllCourseStn",
            )

        assertThat(semesters.map { it.title }).containsExactly("Spring 2025", "Fall 2024").inOrder()
        assertThat(semesters[0].seasonId).isEqualTo("65")
        assertThat(semesters[0].seasonType).isEqualTo(SeasonType.SPRING)
        val lab = semesters[0].courses[0]
        assertThat(lab.code).isEqualTo("DMET602")
        assertThat(lab.name).isEqualTo("Network & Media lab")
        assertThat(lab.id).isEqualTo("403")
        assertThat(lab.seasonId).isEqualTo("65")
        assertThat(semesters[1].courses.map { it.code }).containsExactly("MATH501", "EVIL101").inOrder()
    }

    @Test
    fun `a semester without a table doesn't take the next one's courses`() {
        fun header(
            id: Int,
            title: String,
        ) = "<div class=\"menu-header-title\">Season : $id , Title: $title</div>"

        fun table(
            code: String,
            hidden: String,
        ) = "<table id=\"r1_GridView1_0\"><tr><th>#</th><th>Course</th></tr>" +
            "<tr><td>1</td><td>(|$code|) Name (1)</td>$hidden</tr></table>"
        val html =
            header(66, "Summer 2025") +
                header(65, "Spring 2025") + table("DMET602", "<td>403</td><td>65</td>") +
                header(64, "Fall 2024") + table("MATH501", "")
        val semesters = CmsSemestersParser.parse("<html><body>$html</body></html>", base)
        assertThat(semesters.map { s -> s.title to s.courses.map { it.code } })
            .containsExactly(
                "Summer 2025" to emptyList<String>(),
                "Spring 2025" to listOf("DMET602"),
                "Fall 2024" to listOf("MATH501"),
            ).inOrder()
    }

    @Test
    fun `hostile ids are dropped and bidi overrides stripped`() {
        val evil = CmsSemestersParser.parse(Fixtures.read("cms/synthetic/view_all_courses.html"), base)[1].courses[1]
        assertThat(evil.id).isEmpty()
        assertThat(evil.name).doesNotContain("‮")
        assertThat(evil.name).isEqualTo("Evil fdp.exe")
    }

    @Test
    fun `home lists active courses and unseen counts`() {
        val home = CmsHomeParser.parse(Fixtures.read("cms/synthetic/home.html"), base + "HomePageStn.aspx")

        assertThat(home.activeSeasonTitle).isEqualTo("Spring 2025")
        assertThat(home.courses.map { it.code }).containsExactly("DMET602", "CSEN601").inOrder()
        assertThat(home.courses[1].id).isEqualTo("377")
        assertThat(home.unseenCounts).containsExactly("DMET602", 3, "MATH501", 12)
    }

    @Test
    fun `course page items, links and seen flags`() {
        val page =
            CmsCourseParser.parse(
                Fixtures.read("cms/synthetic/course_view.html"),
                base + "CourseViewStn.aspx?id=403&sid=65",
            )

        assertThat(page.description).isEqualTo("Welcome to the course.\nLabs start in week 2.\nBring a laptop.")
        assertThat(page.weeks.map { it.title }).containsExactly("Week: 2025-02-01", "Week: 2025-02-08").inOrder()

        val (slides, rec, player, zoom) = page.weeks[0].items
        assertThat(slides.id).isEqualTo("123456")
        assertThat(slides.tag).isEqualTo("Lecture Slides")
        assertThat(slides.kind).isEqualTo(CmsItemKind.FILE)
        assertThat(slides.url).isEqualTo("https://cms.giu-uni.de/Uploads/Lecture1.pdf")
        assertThat(slides.seen).isTrue()

        assertThat(rec.kind).isEqualTo(CmsItemKind.VIDEO_FILE)
        assertThat(rec.url).isEqualTo("https://cms.giu-uni.de/Uploads/rec1.mp4")
        assertThat(rec.seen).isFalse()

        assertThat(player.kind).isEqualTo(CmsItemKind.VIDEO_PLAYER)
        assertThat(player.url).isEqualTo("https://cms.giu-uni.de/apps/student/CourseViewStn.aspx?id=403&sid=65")

        assertThat(zoom.kind).isEqualTo(CmsItemKind.LINK)
        assertThat(zoom.url).isEqualTo("https://zoom.example.com/rec/share/abc")
    }

    @Test
    fun `a non-breaking space before the tag does not hide it`() {
        val html =
            """
            <html><body>
            <div class="weeksdata"><h2 class="text-big">Week: 2025-02-01</h2>
              <div class="card mb-4"><div class="card-body">
                <div id="content500"><strong>Lecture 1 Recording</strong>&nbsp;(VoD)</div>
                <input type="button" class="vodbutton" value="Watch Video" data-url="https://cms.giu-uni.de/Uploads/r.mp4">
              </div></div>
            </div>
            </body></html>
            """.trimIndent()
        val item = CmsCourseParser.parse(html, base + "CourseViewStn.aspx?id=403&sid=65").weeks[0].items[0]
        assertThat(item.tag).isEqualTo("VoD")
        assertThat(item.kind).isEqualTo(CmsItemKind.VIDEO_FILE)
    }

    @Test
    fun `javascript links are dropped, http is upgraded, user-info is stripped`() {
        val page =
            CmsCourseParser.parse(
                Fixtures.read("cms/synthetic/course_view.html"),
                base + "CourseViewStn.aspx?id=403&sid=65",
            )
        val (assignment, solutions, leaked) = page.weeks[1].items

        assertThat(assignment.kind).isEqualTo(CmsItemKind.TEXT)
        assertThat(assignment.url).isNull()
        assertThat(solutions.url).isEqualTo("https://cms.giu-uni.de/Uploads/sol1.pdf")
        assertThat(leaked.url).isEqualTo("https://cms.giu-uni.de/Uploads/x.pdf")
    }

    @Test
    fun `pages are told from a maintenance notice`() {
        fun doc(name: String) = Pages.parse(Fixtures.read("cms/synthetic/$name.html"), base)
        val maintenance = Pages.parse("<html><body><h1>Under maintenance</h1></body></html>", base)
        assertThat(CmsHomeParser.recognises(doc("home"))).isTrue()
        assertThat(CmsSemestersParser.recognises(doc("view_all_courses"))).isTrue()
        assertThat(CmsCourseParser.recognises(doc("course_view"))).isTrue()
        assertThat(CmsHomeParser.recognises(maintenance)).isFalse()
        assertThat(CmsSemestersParser.recognises(maintenance)).isFalse()
        assertThat(CmsCourseParser.recognises(maintenance)).isFalse()
    }

    @Test
    fun `sign-in page is reported as signed out`() {
        val html = "<html><head><title>GIU - Please sign in again</title></head><body></body></html>"
        assertThrows<SignedOutException> { CmsHomeParser.parse(html, base) }
    }

    @Test
    fun `course label without code keeps the name`() {
        assertThat(splitCourseLabel("Elective Seminar (12)")).isEqualTo("" to "Elective Seminar")
    }
}
