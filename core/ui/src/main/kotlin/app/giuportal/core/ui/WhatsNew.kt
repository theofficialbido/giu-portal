package app.giuportal.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.giuportal.core.ui.theme.GiuTheme

/**
 * What changed in this version, shown once after an update (and from Settings, About). Bump [VERSION] and replace
 * [ITEMS] when a release adds something the user should know about; leave it alone for fixes.
 */
object WhatsNew {
    const val VERSION = 3

    class Item(
        val icon: ImageVector,
        val title: String,
        val body: String,
    )

    val ITEMS =
        listOf(
            Item(
                Icons.Outlined.SystemUpdate,
                "Updates inside the app",
                "GIU Portal checks GitHub for a new version once a day and offers it with its release notes. Before " +
                    "Android installs it, the app checks it is signed by the same developer. Settings, Updates.",
            ),
            Item(
                Icons.Outlined.Explore,
                "A demo to look around",
                "\"Explore the demo\" on the sign-in screen opens the app with a made-up student's data, offline.",
            ),
        )
}

@Composable
fun WhatsNewSheet(onDismiss: () -> Unit) {
    GlassSheet(onDismissRequest = onDismiss, title = "What's new") {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            WhatsNew.ITEMS.forEach { item ->
                Row(
                    Modifier.semantics(mergeDescendants = true) {},
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        item.icon,
                        contentDescription = null,
                        tint = GiuTheme.colors.signalText,
                        modifier = Modifier.size(24.dp),
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(item.title, style = MaterialTheme.typography.titleMedium)
                        Text(item.body, style = MaterialTheme.typography.bodyMedium, color = GiuTheme.colors.inkMuted)
                    }
                }
            }
            PrimaryButton("Got it", onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        }
    }
}
