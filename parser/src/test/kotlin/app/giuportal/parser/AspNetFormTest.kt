package app.giuportal.parser

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class AspNetFormTest {
    private val html =
        """
        <html><body>
        <form method="post" action="./Schedule.aspx" id="aspnetForm">
          <input type="hidden" name="__EVENTTARGET" value="">
          <input type="hidden" name="__EVENTARGUMENT" value="">
          <input type="hidden" name="__VIEWSTATE" value="vs==">
          <input type="hidden" name="__VIEWSTATEGENERATOR" value="ABCD1234">
          <input type="hidden" name="__EVENTVALIDATION" value="ev==">
          <select name="ctl00${'$'}season" onchange="javascript:setTimeout('__doPostBack(\'ctl00${'$'}season\',\'\')', 0)">
            <option value="64">Fall 2024</option>
            <option value="65" selected="selected">Spring 2025</option>
          </select>
          <input type="checkbox" name="remember" checked>
          <input type="submit" name="go" value="Go">
          <a href="javascript:__doPostBack('ctl00${'$'}grid','Page${'$'}2')">2</a>
        </form>
        </body></html>
        """.trimIndent()

    private val doc = Pages.parse(html, "https://portal.giu-uni.de/GIUb/Student/Schedule.aspx")

    @Test
    fun `collects hidden fields and selection in order, without buttons`() {
        val form = AspNetForm.parse(doc)!!
        assertThat(form.action).isEqualTo("https://portal.giu-uni.de/GIUb/Student/Schedule.aspx")
        assertThat(form.fields.map { it.first })
            .containsExactly(
                "__EVENTTARGET",
                "__EVENTARGUMENT",
                "__VIEWSTATE",
                "__VIEWSTATEGENERATOR",
                "__EVENTVALIDATION",
                "ctl00\$season",
                "remember",
            ).inOrder()
        assertThat(form.selects["ctl00\$season"]).containsExactly("64" to "Fall 2024", "65" to "Spring 2025").inOrder()
    }

    @Test
    fun `postBack sets the event target and applies overrides`() {
        val fields = AspNetForm.parse(doc)!!.postBack("ctl00\$season", overrides = mapOf("ctl00\$season" to "64"))
        assertThat(fields.first()).isEqualTo("__EVENTTARGET" to "ctl00\$season")
        assertThat(fields).contains("ctl00\$season" to "64")
        assertThat(fields).contains("__VIEWSTATE" to "vs==")
    }

    @Test
    fun `postBack targets are listed`() {
        assertThat(AspNetForm.postBackTargets(doc)).contains("ctl00\$grid" to "Page\$2")
    }

    @Test
    fun `a form posting to another host is ignored`() {
        val evil = html.replace("./Schedule.aspx", "https://evil.example.com/collect")
        assertThat(AspNetForm.parse(Pages.parse(evil, "https://portal.giu-uni.de/GIUb/x.aspx"))).isNull()
    }
}
