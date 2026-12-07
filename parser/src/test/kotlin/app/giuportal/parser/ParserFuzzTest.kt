package app.giuportal.parser

import app.giuportal.parser.cms.CmsCourseParser
import app.giuportal.parser.cms.CmsHomeParser
import app.giuportal.parser.cms.CmsSemestersParser
import com.code_intelligence.jazzer.api.FuzzedDataProvider
import com.code_intelligence.jazzer.junit.FuzzTest

/**
 * Crash resistance: whatever HTML arrives, parsers either return a value or throw [ParseException].
 *
 * Without JAZZER_FUZZ=1 these run as regression tests over the inputs in the ParserFuzzTestInputs resource directory.
 * To fuzz for real: `JAZZER_FUZZ=1 ./gradlew :parser:test --tests '*ParserFuzzTest.cmsCourse'`.
 */
class ParserFuzzTest {
    private val base = "https://cms.giu-uni.de/apps/student/CourseViewStn.aspx?id=1&sid=2"

    @FuzzTest(maxDuration = "60s")
    fun cmsCourse(data: FuzzedDataProvider) = survive { CmsCourseParser.parse(html(data), base) }

    @FuzzTest(maxDuration = "60s")
    fun cmsHome(data: FuzzedDataProvider) = survive { CmsHomeParser.parse(html(data), base) }

    @FuzzTest(maxDuration = "60s")
    fun cmsSemesters(data: FuzzedDataProvider) = survive { CmsSemestersParser.parse(html(data), base) }

    @FuzzTest(maxDuration = "60s")
    fun portalAll(data: FuzzedDataProvider) =
        survive {
            val html = html(data)
            app.giuportal.parser.portal.PortalMenuParser
                .parse(html, base)
            app.giuportal.parser.portal.ScheduleParser
                .parse(html, base)
            app.giuportal.parser.portal.ExamsParser
                .parse(html, base)
            app.giuportal.parser.portal.GradesParser
                .parse(html, base)
            app.giuportal.parser.portal.AttendanceParser
                .parse(html, base)
            app.giuportal.parser.portal.TranscriptParser
                .parse(html, base)
            app.giuportal.parser.portal.FinancialsParser
                .parse(html, base)
            app.giuportal.parser.portal.EvaluationParser
                .parse(html, base)
            app.giuportal.parser.portal.NotificationsParser
                .parse(html, base)
        }

    @FuzzTest(maxDuration = "60s")
    fun aspNetForm(data: FuzzedDataProvider) = survive { AspNetForm.parse(Pages.parse(html(data), base)) }

    @FuzzTest(maxDuration = "60s")
    fun untrustedUrl(data: FuzzedDataProvider) =
        survive {
            val url = Untrusted.url(data.consumeRemainingAsString(), base, Hosts.ALLOWED)
            check(url == null || url.startsWith("https://")) { "non-https URL escaped: $url" }
        }

    /** Wraps fuzz bytes in the skeleton the parsers look for, so the fuzzer reaches the interesting code quickly. */
    private fun html(data: FuzzedDataProvider): String {
        val body = data.consumeRemainingAsString()
        return """<html><body><span id="${Ids.FULL_NAME}">x</span>
            <div class="weeksdata"><h2 class="text-big">W</h2><div class="card mb-4">$body</div></div>
            <table id="${Ids.COURSES}"><tr><td>h</td></tr>$body</table></body></html>"""
    }

    private fun survive(block: () -> Any?) {
        try {
            block()
        } catch (_: ParseException) {
            // the only acceptable failure
        }
    }
}
