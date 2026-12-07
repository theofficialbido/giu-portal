package app.giuportal.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.giuportal.core.ui.theme.GiuTheme
import java.util.Locale

/** What kind of teaching slot a session is; drives the schedule grid colour. */
enum class SessionKind(
    val label: String,
) {
    Lecture("Lecture"),
    Tutorial("Tutorial"),
    Lab("Lab"),
    Quiz("Quizzes"),
    Other("Other"),
}

/** Maps a free-text session type to a [SessionKind] (case-insensitive "lec", "tut", "lab"/"practical", "quiz"). */
fun sessionKindOf(raw: String): SessionKind {
    val s = raw.lowercase(Locale.ROOT)
    return when {
        "lec" in s -> SessionKind.Lecture
        "tut" in s -> SessionKind.Tutorial
        "lab" in s || "practical" in s -> SessionKind.Lab
        "quiz" in s -> SessionKind.Quiz
        else -> SessionKind.Other
    }
}

/** Container and on-container colours for [this] kind in the current theme. */
@Composable
fun SessionKind.colors(): Pair<Color, Color> {
    val c = GiuTheme.colors
    return when (this) {
        SessionKind.Lecture -> c.lecture to c.onLecture
        SessionKind.Tutorial -> c.tutorial to c.onTutorial
        SessionKind.Lab -> c.lab to c.onLab
        SessionKind.Quiz -> c.quiz to c.onQuiz
        SessionKind.Other -> c.other to c.onOther
    }
}

/** The type tag: the kind's colour as text on a faint tint of it, with the label so colour is never the only cue. */
@Composable
fun SessionKindTag(
    kind: SessionKind,
    modifier: Modifier = Modifier,
) {
    val (accent, _) = kind.colors()
    Box(
        modifier
            .heightIn(min = 22.dp)
            .clip(CircleShape)
            .background(accent.copy(alpha = 0.16f))
            .padding(horizontal = 10.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(kind.label, style = MaterialTheme.typography.labelMedium, color = accent)
    }
}
