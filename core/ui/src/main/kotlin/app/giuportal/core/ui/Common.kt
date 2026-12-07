package app.giuportal.core.ui

import android.content.ActivityNotFoundException
import android.content.Context
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import app.giuportal.core.ui.theme.GiuTheme
import kotlinx.coroutines.delay
import java.net.URI
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

val ALLOWED_HOSTS = setOf("portal.giu-uni.de", "cms.giu-uni.de")

/**
 * Opens [url] in Chrome Custom Tabs: the browser, not this app, handles any sign-in there. https only.
 * False when nothing was opened (not an https link, or the phone has no browser), so callers can say so.
 */
fun openCustomTab(
    context: Context,
    url: String,
): Boolean {
    if (!url.startsWith("https://", ignoreCase = true)) return false
    return try {
        CustomTabsIntent
            .Builder()
            .setShowTitle(true)
            .build()
            .launchUrl(context, url.toUri())
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

fun hostOf(url: String): String =
    runCatching { URI(url).host }.getOrNull()
        // URI.host is null for names it cannot parse as a server (an underscore, say): show what the link says.
        ?: url
            .substringAfter("://")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringAfterLast('@')

/**
 * Links that leave GIU's two hosts are only opened after the user sees where they go.
 * Shown when [url] is non-null.
 */
@Composable
fun ExternalLinkDialog(
    url: String?,
    onDismiss: () -> Unit,
    onOpen: (String) -> Unit,
) {
    if (url == null) return
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text("Open external link?") },
        text = { Text("This link leaves GIU and opens ${hostOf(url)} in your browser:\n\n${url.take(200)}") },
        confirmButton = {
            PrimaryButton("Open", onClick = {
                onOpen(url)
                onDismiss()
            })
        },
        dismissButton = { SecondaryButton("Cancel", onClick = onDismiss) },
    )
}

fun relativeTime(
    then: Instant?,
    now: Instant = Instant.now(),
): String {
    if (then == null) return "never"
    val d = Duration.between(then, now)
    return when {
        d.toMinutes() < 1 -> "just now"
        d.toMinutes() < 60 -> "${d.toMinutes()} min ago"
        d.toHours() < 24 -> "${d.toHours()} h ago"
        else -> "${d.toDays()} d ago"
    }
}

/** "Updated 5 min ago" (or the error, in danger colour) with a small refresh button, or a spinner while syncing. */
@Composable
fun SyncBar(
    updated: Instant?,
    running: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        UpdatedLine(updated, error, Modifier.weight(1f))
        if (running) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            }
        } else {
            IconButton(onClick = onRefresh) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Refresh", modifier = Modifier.size(20.dp))
            }
        }
    }
}

private const val MINUTE_MS = 60_000L

/** The current time, refreshed on every wall-clock minute, so relative labels ("5 min ago") keep advancing. */
@Composable
fun rememberMinuteTick(): Instant {
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(MINUTE_MS - System.currentTimeMillis() % MINUTE_MS)
            now = Instant.now()
        }
    }
    return now
}

/** One muted line, "Updated 5 min ago", or [error] in danger colour. For screens that use pull-to-refresh. */
@Composable
fun UpdatedLine(
    updated: Instant?,
    error: String?,
    modifier: Modifier = Modifier,
) {
    val shown = if (LocalShowErrors.current) error else null
    val now = rememberMinuteTick()
    Text(
        shown ?: "Updated ${relativeTime(updated, now)}",
        modifier,
        style = MaterialTheme.typography.bodySmall,
        color = if (shown != null) GiuTheme.colors.danger else GiuTheme.colors.inkMuted,
    )
}

/** Plain muted body text. */
@Composable
fun MutedText(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = GiuTheme.colors.inkMuted)
}

private val DayFormat = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

/** "Today", "Tomorrow", "In 3 days" (up to 6 days out), otherwise "Tue 21 Oct". */
fun relativeDay(
    date: LocalDate,
    today: LocalDate = LocalDate.now(),
): String {
    val days = ChronoUnit.DAYS.between(today, date)
    return when {
        days == 0L -> "Today"
        days == 1L -> "Tomorrow"
        days in 2..6 -> "In $days days"
        else -> date.format(DayFormat)
    }
}

/** "in 12 min" or "in 1 h 20 min"; "now" when [to] is not after [from]. */
fun untilLabel(
    from: LocalTime,
    to: LocalTime,
): String {
    // Whole minutes on both sides: the clock reads a few milliseconds past the minute, which would otherwise make every
    // gap one minute short, and show "now" for a whole minute before a class starts.
    val minutes = Duration.between(from.truncatedTo(ChronoUnit.MINUTES), to.truncatedTo(ChronoUnit.MINUTES)).toMinutes()
    return when {
        minutes <= 0 -> "now"
        minutes < 60 -> "in $minutes min"
        minutes % 60 == 0L -> "in ${minutes / 60} h"
        else -> "in ${minutes / 60} h ${minutes % 60} min"
    }
}
