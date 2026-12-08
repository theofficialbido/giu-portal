package app.giuportal.core.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.giuportal.core.ui.theme.GiuTheme

@Composable
private fun PreviewFrame(
    dark: Boolean,
    content: @Composable () -> Unit,
) {
    GiuTheme(darkTheme = dark) {
        AmbientBackground {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
        }
    }
}

@Composable
private fun Samples(dark: Boolean) =
    PreviewFrame(dark) {
        ScreenHeader("Schedule", subtitle = "Updated 5 min ago") {
            GlassIconButton(Icons.Rounded.Share, contentDescription = "Share", onClick = {})
        }
        BoardPanel {
            StatusPill("Now, ends in 40 min", Tone.Signal)
            Text("Slot 3", style = MaterialTheme.typography.titleLarge, color = GiuTheme.colors.boardAccent)
            Text("Networks Lab", style = MaterialTheme.typography.titleLarge)
        }
        SegmentedPills(listOf("Day", "Week"), selectedIndex = 0, onSelect = {})
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillChip("Monday", selected = false, onClick = {})
            PillChip("Tuesday", selected = true, onClick = {})
        }
        SectionHeader("Today")
        ListGroup {
            ListRow("Math III", supporting = "C3.101", trailing = { Text("8:15–9:45") }, onClick = {})
            ListRow("Physics", supporting = "C4.205", trailing = { StatusPill("Soon", Tone.Info) }, onClick = {})
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tone.entries.forEach { StatusPill(it.name, it) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SessionKind.entries.forEach { SessionKindTag(it) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RefreshPill(failed = false)
            RefreshPill(failed = true)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton("Download", onClick = {})
            SecondaryButton("Cancel", onClick = {})
            TonalButton("Close", onClick = {}, color = GiuTheme.colors.danger)
        }
        Banner("Couldn't reach the portal.", Tone.Danger, actionLabel = "Retry", onAction = {})
        Banner("Attendance is below 75%.", Tone.Signal)
    }

@Preview(name = "Light", showBackground = true, heightDp = 1100)
@Composable
private fun SamplesLight() = Samples(dark = false)

@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true, heightDp = 1100)
@Composable
private fun SamplesDark() = Samples(dark = true)

@Preview(name = "Empty light", showBackground = true)
@Composable
private fun EmptyLight() =
    PreviewFrame(false) {
        EmptyState(
            Icons.Outlined.EventBusy,
            "No exams yet",
            "Exams appear here once published.",
            actionLabel = "Refresh now",
            onAction = {},
        )
    }

@Preview(name = "Empty dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun EmptyDark() =
    PreviewFrame(true) {
        EmptyState(
            Icons.Outlined.EventBusy,
            "No exams yet",
            "Exams appear here once published.",
            actionLabel = "Refresh now",
            onAction = {},
        )
    }
