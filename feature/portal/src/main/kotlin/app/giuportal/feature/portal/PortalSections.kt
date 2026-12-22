package app.giuportal.feature.portal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.giuportal.core.ui.Banner
import app.giuportal.core.ui.GlassDefaults
import app.giuportal.core.ui.ListGroup
import app.giuportal.core.ui.ListRow
import app.giuportal.core.ui.LocalShowErrors
import app.giuportal.core.ui.MutedText
import app.giuportal.core.ui.PillChip
import app.giuportal.core.ui.PrimaryButton
import app.giuportal.core.ui.SecondaryButton
import app.giuportal.core.ui.SectionCard
import app.giuportal.core.ui.SecureScreen
import app.giuportal.core.ui.StatusPill
import app.giuportal.core.ui.Tone
import app.giuportal.core.ui.accent
import app.giuportal.core.ui.openCustomTab
import app.giuportal.core.ui.rememberFeedback
import app.giuportal.core.ui.theme.GiuTheme
import app.giuportal.core.ui.theme.Overline
import app.giuportal.core.ui.theme.tabular
import app.giuportal.model.Exam
import app.giuportal.model.FinancialItem
import app.giuportal.model.Gpa
import app.giuportal.model.MidtermResult
import app.giuportal.model.PortalNotification
import app.giuportal.model.PortalSection
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val DATE = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH)
private val WEEKDAY = DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH)
private val LONG_DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)
private val BADGE_MONTH = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
private val TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
private const val EXAM_SOON_DAYS = 3L
private const val PAST_ALPHA = 0.7f
private const val FACT_TINT = 0.14f

private fun title(
    code: String,
    name: String,
) = listOf(code, name).filter { it.isNotBlank() }.joinToString(" ")

/** A small uppercase section label, sitting above a group of cards. */
@Composable
private fun OverlineLabel(
    text: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text.uppercase(Locale.ENGLISH),
            Modifier.weight(1f).semantics { heading() },
            style = Overline,
            color = GiuTheme.colors.inkMuted,
        )
        action?.invoke()
    }
}

// ---------------------------------------------------------------- Exams

@Composable
internal fun ExamsView(
    vm: PortalViewModel,
    chrome: SectionChrome,
) {
    val cached = vm.exams.collectAsStateWithLifecycle().value
    val exams = cached?.value.orEmpty()
    val midterms =
        vm.midterms
            .collectAsStateWithLifecycle()
            .value
            ?.value
            .orEmpty()
    if (exams.isEmpty() && midterms.isEmpty()) return SectionEmpty(chrome, pending = cached == null)
    // Midterm percentages are grades: no screenshots then. Without them seats can still be screenshotted.
    if (midterms.isNotEmpty()) SecureScreen()
    val today = LocalDate.now()
    val (past, upcoming) =
        exams
            // Undated exams (the portal printed no date, or one the parser couldn't read) go last among upcoming.
            .sortedWith(
                compareBy<Exam, LocalDate?>(nullsLast()) { it.date }
                    .thenBy(nullsLast()) { it.start }
                    .thenBy { it.courseCode },
            ).partition { it.date?.isBefore(today) == true }
    var showPast by rememberSaveable { mutableStateOf(false) }
    SectionList(chrome) {
        items(upcoming.size, key = { "up-$it" }) { i ->
            ExamCard(upcoming[i], today, past = false)
        }
        if (midterms.isNotEmpty()) {
            item(key = "midterms") { MidtermResults(midterms) }
        }
        if (past.isNotEmpty()) {
            item(key = "past-header") {
                OverlineLabel("Past", action = {
                    PillChip(
                        label = if (showPast) "Hide ${past.size}" else "Show ${past.size}",
                        selected = showPast,
                        onClick = { showPast = !showPast },
                        role = Role.Button,
                    )
                })
            }
            if (showPast) {
                items(past.size, key = { "past-$it" }) { i ->
                    ExamCard(past.reversed()[i], today, past = true)
                }
            }
        }
    }
}

@Composable
private fun ExamCard(
    exam: Exam,
    today: LocalDate,
    past: Boolean,
    modifier: Modifier = Modifier,
) {
    val date = exam.date
    // The raw text is the fallback for a date or time in a format the parser didn't recognise.
    val dateText = exam.dateText.ifBlank { null }?.takeIf { date == null }
    val time =
        exam.start?.let { s -> s.format(TIME) + (exam.end?.let { " – " + it.format(TIME) } ?: "") }
            ?: exam.timeText.ifBlank { null }
    SectionCard(if (past) modifier.alpha(PAST_ALPHA) else modifier) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(
                    title(exam.courseCode, exam.courseName),
                    style = MaterialTheme.typography.titleLarge,
                )
                if (exam.type.isNotBlank()) MutedText(exam.type)
            }
            if (date != null && !past) {
                val days = ChronoUnit.DAYS.between(today, date)
                StatusPill(countdown(days), if (days <= EXAM_SOON_DAYS) Tone.Signal else Tone.Neutral)
            }
        }
        if (date != null || dateText != null || time != null) ExamWhen(date, dateText, time)
        val hall = exam.hall.ifBlank { null }
        val seat = exam.seat.ifBlank { null }
        if (hall != null || seat != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                seat?.let { ExamFact("Seat", it, Tone.Signal, Modifier.weight(1f)) }
                hall?.let { ExamFact("Hall", it, Tone.Info, Modifier.weight(1f)) }
            }
        }
    }
}

/** The portal's "Mid-Term Results": one row per course with its percentage, apart from the coursework grades. */
@Composable
private fun MidtermResults(midterms: List<MidtermResult>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OverlineLabel("Midterm results")
        ListGroup {
            midterms.forEach { m ->
                ListRow(
                    headline = title(m.courseCode, m.courseName),
                    trailing = {
                        Text(
                            percentText(m.percentage),
                            style = MaterialTheme.typography.titleMedium.tabular(),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                )
            }
        }
    }
}

/** "82.5" → "82.5%"; text that isn't a number ("Absent") is shown as is. */
private fun percentText(value: String): String =
    if (value.replace(',', '.').toDoubleOrNull() != null) "$value%" else value

/** "Today", "Tomorrow", "In 12 days". */
private fun countdown(days: Long) =
    when (days) {
        0L -> "Today"
        1L -> "Tomorrow"
        else -> "In $days days"
    }

/** A calendar-style date badge ("TUE / 11 / NOV") beside the full weekday, date and time of the exam. */
@Composable
private fun ExamWhen(
    date: LocalDate?,
    dateText: String?,
    time: String?,
) {
    Row(
        Modifier.semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (date != null) {
            Column(
                Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(GiuTheme.colors.signalText.copy(alpha = FACT_TINT))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    date.format(BADGE_MONTH).uppercase(Locale.ENGLISH),
                    style = Overline,
                    color = GiuTheme.colors.signalText,
                )
                Text(
                    "${date.dayOfMonth}",
                    style = MaterialTheme.typography.headlineMedium.tabular(),
                    color = GiuTheme.colors.signalText,
                )
            }
        }
        Column {
            if (date != null) {
                Text(date.format(WEEKDAY), style = MaterialTheme.typography.titleMedium)
                Text(
                    date.format(LONG_DATE),
                    style = MaterialTheme.typography.bodyMedium,
                    color = GiuTheme.colors.inkMuted,
                )
            } else if (dateText != null) {
                Text(dateText, style = MaterialTheme.typography.titleMedium)
            }
            if (time != null) Text(time, style = MaterialTheme.typography.titleMedium.tabular())
        }
    }
}

/** A labelled tile ("SEAT" over "142") so the seat and hall read at a glance. */
@Composable
private fun ExamFact(
    label: String,
    value: String,
    tone: Tone,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(tone.accent().copy(alpha = FACT_TINT))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        Text(label.uppercase(Locale.ENGLISH), style = Overline, color = GiuTheme.colors.inkMuted)
        Text(
            value,
            style = MaterialTheme.typography.titleLarge.tabular(),
            color = tone.accent(),
        )
    }
}

// ---------------------------------------------------------------- Grades

@Composable
internal fun GradesView(
    vm: PortalViewModel,
    chrome: SectionChrome,
) {
    val cached = vm.grades.collectAsStateWithLifecycle().value
    val courses = cached?.value.orEmpty()
    if (courses.isEmpty()) return SectionEmpty(chrome, pending = cached == null)
    SectionList(chrome) {
        itemsIndexed(courses, key = { i, c -> "$i-${c.courseCode}-${c.courseName}" }) { _, c ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OverlineLabel(title(c.courseCode, c.courseName))
                ListGroup {
                    if (c.items.isEmpty()) ListRow("No graded items yet")
                    c.items.forEach { item ->
                        val pending = item.score.isBlank()
                        ListRow(
                            headline = item.name,
                            trailing = {
                                Row(verticalAlignment = Alignment.Bottom) {
                                    Text(
                                        item.score.ifBlank { "Pending" },
                                        style = MaterialTheme.typography.titleMedium.tabular(),
                                        color =
                                            if (pending) {
                                                GiuTheme.colors.signalText
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                    )
                                    if (item.outOf.isNotBlank()) {
                                        Text(
                                            " / ${item.outOf}",
                                            style = MaterialTheme.typography.bodyMedium.tabular(),
                                            color = GiuTheme.colors.inkMuted,
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Transcript

@Composable
internal fun TranscriptView(
    vm: PortalViewModel,
    chrome: SectionChrome,
) {
    val t =
        vm.transcript
            .collectAsStateWithLifecycle()
            .value
            ?.value
    if (t == null || t.semesters.isEmpty()) return SectionEmpty(chrome, pending = t == null)
    SectionList(chrome) {
        if (t.cumulativeGpa.isNotBlank()) {
            item(key = "gpa") { SummaryCard("Cumulative GPA", t.cumulativeGpa) }
        }
        itemsIndexed(t.semesters, key = { i, s -> "$i-${s.title}" }) { _, s ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OverlineLabel(s.title, action = {
                    if (s.semesterGpa.isNotBlank()) {
                        Text(
                            "GPA ${s.semesterGpa}",
                            style = MaterialTheme.typography.titleMedium.tabular(),
                            color = GiuTheme.colors.signalText,
                        )
                    }
                })
                ListGroup {
                    s.courses.forEach { c ->
                        val numeric = c.numericGrade.replace(',', '.').toDoubleOrNull()
                        val failed = numeric != null && numeric >= Gpa.FAIL
                        val supporting =
                            listOfNotNull(
                                c.code.ifBlank { null },
                                c.creditHours.ifBlank { null }?.let { "$it credit hours" },
                                c.grade.ifBlank { null }.takeIf { c.numericGrade.isNotBlank() },
                            ).joinToString(", ").ifBlank { null }
                        ListRow(
                            headline = c.name.ifBlank { c.code },
                            supporting = supporting,
                            trailing = {
                                Column(
                                    horizontalAlignment = Alignment.End,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        c.numericGrade.ifBlank { c.grade }.ifBlank { "–" },
                                        style = MaterialTheme.typography.titleMedium.tabular(),
                                        color =
                                            when {
                                                numeric == null -> MaterialTheme.colorScheme.onSurface
                                                failed -> GiuTheme.colors.danger
                                                else -> GiuTheme.colors.success
                                            },
                                    )
                                    if (numeric != null) {
                                        StatusPill(
                                            if (failed) "Failed" else "Passed",
                                            if (failed) Tone.Danger else Tone.Success,
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

/** The "Grade Summary": a marigold-tinted glass card with a centred title and one big figure. */
@Composable
private fun SummaryCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    SectionCard(modifier, look = GlassDefaults.tinted(GiuTheme.colors.signal)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.titleMedium, color = GiuTheme.colors.signalText)
            Text(
                value,
                style = MaterialTheme.typography.displaySmall.tabular(),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Opens a portal page in the browser, and says so when it can't (no link found, offline, no browser). */
@Composable
private fun rememberPageOpener(
    vm: PortalViewModel,
    section: PortalSection,
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val feedback = rememberFeedback()
    val showErrors = LocalShowErrors.current
    return {
        scope.launch {
            val opened = vm.sectionUrl(section)?.let { openCustomTab(context, it) } == true
            if (!opened && showErrors) {
                feedback.show("Couldn't open the portal page. Check your connection.", Tone.Danger)
            }
        }
    }
}

// ---------------------------------------------------------------- Financials

@Composable
internal fun FinancialsView(
    vm: PortalViewModel,
    chrome: SectionChrome,
) {
    val f =
        vm.financials
            .collectAsStateWithLifecycle()
            .value
            ?.value
    if (f == null || (f.items.isEmpty() && f.balance.isBlank())) return SectionEmpty(chrome, pending = f == null)
    val openPaymentPage = rememberPageOpener(vm, PortalSection.FINANCIALS)
    val today = LocalDate.now()
    SectionList(chrome) {
        if (f.items.any { it.amount.isBlank() }) {
            item(key = "orders") {
                Banner(
                    "The portal lists payment orders to print, not a balance. The app never pays or submits anything.",
                    Tone.Info,
                    actionLabel = "Open payment page",
                    onAction = openPaymentPage,
                )
            }
        }
        if (f.balance.isNotBlank()) {
            item(key = "balance") { SummaryCard("Balance", f.balance) }
        }
        if (f.items.isNotEmpty()) {
            item(key = "items") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OverlineLabel("Payments")
                    ListGroup { f.items.forEach { FinancialRow(it, today) } }
                }
            }
        }
    }
}

private val PAID_WORD = Regex("""\bpaid\b""")
private val NOT_SETTLED_WORD = Regex("""\b(?:not|yet|partial\w*|pending|outstanding|remaining)\b""")

/** True only for a settled payment: "Paid", "Fully paid". Not "Unpaid", "Not yet paid" or "Partially paid". */
internal fun isPaid(status: String): Boolean {
    val lower = status.lowercase()
    return PAID_WORD.containsMatchIn(lower) && !NOT_SETTLED_WORD.containsMatchIn(lower)
}

@Composable
private fun FinancialRow(
    item: FinancialItem,
    today: LocalDate,
) {
    val status = item.status.trim()
    val lower = status.lowercase()
    val paid = isPaid(status)

    // After the paid case, anything still saying "paid" ("Not yet paid", "Partially paid") is not settled.
    val tone =
        when {
            status.isBlank() -> null
            paid -> Tone.Success
            item.dueDate?.isBefore(today) == true || lower.contains("overdue") -> Tone.Danger
            lower.contains("due") || lower.contains("paid") -> Tone.Signal
            else -> Tone.Neutral
        }
    val amountColor =
        when (tone) {
            Tone.Success -> GiuTheme.colors.success
            Tone.Danger -> GiuTheme.colors.danger
            Tone.Signal -> GiuTheme.colors.signalText
            else -> MaterialTheme.colorScheme.onSurface
        }
    ListRow(
        headline = item.description,
        supporting = item.dueDate?.let { "Due ${it.format(DATE)}" },
        trailing = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (item.amount.isNotBlank()) {
                    Text(
                        item.amount,
                        style = MaterialTheme.typography.titleMedium.tabular(),
                        color = amountColor,
                        textAlign = TextAlign.End,
                    )
                }
                if (tone != null) StatusPill(status, tone)
            }
        },
    )
}

// ---------------------------------------------------------------- Evaluate

@Composable
internal fun EvaluateView(
    vm: PortalViewModel,
    chrome: SectionChrome,
) {
    val cached = vm.evaluations.collectAsStateWithLifecycle().value
    val targets = cached?.value.orEmpty()
    val openPage = rememberPageOpener(vm, PortalSection.EVALUATE)
    if (targets.isEmpty()) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { SectionEmpty(chrome, pending = cached == null) }
            SecondaryButton("Open evaluation page", openPage, Modifier.padding(16.dp).fillMaxWidth())
        }
        return
    }
    SectionList(chrome) {
        item(key = "note") {
            MutedText(
                "Evaluation forms are filled in and submitted by you, in your browser. The app never submits anything for you.",
            )
        }
        item(key = "targets") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OverlineLabel("To evaluate")
                ListGroup {
                    targets.forEach { t ->
                        ListRow(
                            headline = t.courseName.ifBlank { t.staffName },
                            supporting = t.staffName.takeIf { t.courseName.isNotBlank() && it.isNotBlank() },
                        )
                    }
                }
            }
        }
        item(key = "open") {
            PrimaryButton("Open evaluation page", openPage, Modifier.fillMaxWidth())
        }
    }
}
