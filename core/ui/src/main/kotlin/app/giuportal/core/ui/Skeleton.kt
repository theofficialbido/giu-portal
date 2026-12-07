package app.giuportal.core.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.giuportal.core.ui.theme.GiuTheme

private const val PULSE_MS = 900
private const val PULSE_LOW = 0.45f

/**
 * Opacity for loading placeholders: a slow pulse between 45% and 100%, or a constant 100% under reduced motion.
 * One transition per call site, so a whole skeleton pulses together.
 */
@Composable
fun rememberSkeletonAlpha(): () -> Float {
    if (rememberReducedMotion()) return { 1f }
    val pulse by rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = 1f,
        targetValue = PULSE_LOW,
        animationSpec = infiniteRepeatable(tween(PULSE_MS, easing = LinearEasing), RepeatMode.Reverse),
        label = "skeleton-alpha",
    )
    return { pulse }
}

/** One grey bar or block of a skeleton. [alpha] comes from [rememberSkeletonAlpha]. */
@Composable
fun SkeletonBlock(
    alpha: () -> Float,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.extraSmall,
) {
    val tone = GiuTheme.colors.glassBorder
    Box(modifier.graphicsLayer { this.alpha = alpha() }.clip(shape).background(tone))
}

/** Placeholder rows in a [ListGroup] while the first load is in flight. Read out once as "Loading". */
@Composable
fun LoadingRows(count: Int = 4) {
    val alpha = rememberSkeletonAlpha()
    ListGroup(Modifier.semantics(mergeDescendants = true) { contentDescription = "Loading" }) {
        repeat(count) { i ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SkeletonBlock(alpha, Modifier.size(32.dp), CircleShape)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SkeletonBlock(alpha, Modifier.width(barWidth(i, 160.dp)).height(14.dp))
                    SkeletonBlock(alpha, Modifier.width(barWidth(i, 100.dp)).height(10.dp))
                }
            }
        }
    }
}

/**
 * Placeholder cards shaped like [SectionCard]s (title line, two detail lines, a pill), for screens whose content is
 * standalone cards. Fills the space it is given; read out once as "Loading".
 */
@Composable
fun SkeletonCards(
    modifier: Modifier = Modifier,
    count: Int = 3,
) {
    val alpha = rememberSkeletonAlpha()
    Column(
        modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .semantics(mergeDescendants = true) { contentDescription = "Loading" },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        repeat(count) { i ->
            Box(Modifier.fillMaxWidth().glass(MaterialTheme.shapes.medium, GlassDefaults.card())) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SkeletonBlock(alpha, Modifier.weight(1f).padding(end = 48.dp).height(18.dp))
                        SkeletonBlock(alpha, Modifier.width(64.dp).height(24.dp), CircleShape)
                    }
                    SkeletonBlock(alpha, Modifier.width(barWidth(i, 180.dp)).height(12.dp))
                    SkeletonBlock(alpha, Modifier.width(barWidth(i + 1, 120.dp)).height(12.dp))
                }
            }
        }
    }
}

/** Slightly different bar lengths per row, so the skeleton doesn't look like a stamped pattern. */
private fun barWidth(
    index: Int,
    base: Dp,
): Dp = base - 24.dp * (index % 3)
