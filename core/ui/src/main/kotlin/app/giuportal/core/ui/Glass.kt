package app.giuportal.core.ui

import android.graphics.BlurMaskFilter
import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toIntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import app.giuportal.core.ui.theme.GiuTheme
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Real backdrop blur needs RenderEffect (Android 12). Below that, glass is a denser tint without blur. */
val GlassBlurSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * What floating glass blurs: the screen content, recorded each frame by [glassSource]. Glass that blurs must sit
 * outside the recorded subtree (the tab bar over the pager, not a card inside it), or it would draw itself.
 */
@Stable
class GlassBackdrop internal constructor(
    internal val layer: GraphicsLayer,
) {
    internal var origin: Offset = Offset.Zero
}

/** Provided by the app shell around the content [glassSource] records. Null in previews, sheets and dialogs. */
val LocalGlassBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }

@Composable
fun rememberGlassBackdrop(): GlassBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { GlassBackdrop(layer) }
}

/** Records this subtree into [backdrop] (and draws it as usual) so glass floating above it can blur it. */
fun Modifier.glassSource(backdrop: GlassBackdrop): Modifier =
    onGloballyPositioned { backdrop.origin = it.positionInWindow() }
        .drawWithContent {
            backdrop.layer.record { this@drawWithContent.drawContent() }
            drawLayer(backdrop.layer)
        }

/** How one piece of glass looks: tint, hairline border, top rim light, soft shadow and how much it blurs. */
@Immutable
data class GlassLook(
    val fill: Color,
    val border: Color,
    val highlight: Color,
    val shadow: Color = Color.Transparent,
    val elevation: Dp = 0.dp,
    val blur: Dp = 0.dp,
)

object GlassDefaults {
    val BlurRadius = 24.dp

    /** Cards and groups in the scrolling content: a translucent tint over the ambient glow. */
    @Composable
    fun card(): GlassLook {
        val c = GiuTheme.colors
        return GlassLook(
            fill = c.glassFill,
            border = c.glassBorder,
            highlight = c.glassHighlight,
            shadow = if (GiuTheme.isDark) Color.Transparent else c.glassShadow,
            elevation = if (GiuTheme.isDark) 0.dp else 6.dp,
        )
    }

    /** Floating chrome (tab bar, toasts): blurs whatever scrolls underneath and casts a soft shadow. */
    @Composable
    fun chrome(): GlassLook {
        val c = GiuTheme.colors
        return GlassLook(
            fill = if (GlassBlurSupported) c.glassChrome else c.glassChromeSolid,
            border = c.glassBorder,
            highlight = c.glassHighlight,
            shadow = c.glassShadow,
            elevation = 18.dp,
            blur = BlurRadius,
        )
    }

    /** Round buttons and other small raised pieces inside the content. */
    @Composable
    fun button(): GlassLook =
        card().copy(
            fill = GiuTheme.colors.glassFill,
            shadow = GiuTheme.colors.glassShadow,
            elevation = 8.dp,
        )

    /** A tinted panel ("Grade summary", an accepted match): [accent] at low alpha with an accent border. */
    @Composable
    fun tinted(accent: Color): GlassLook =
        card().copy(
            fill = accent.copy(alpha = if (GiuTheme.isDark) TINT_DARK else TINT_LIGHT),
            border = accent.copy(alpha = BORDER_ALPHA),
        )

    private const val TINT_DARK = 0.12f
    private const val TINT_LIGHT = 0.10f
    private const val BORDER_ALPHA = 0.55f
}

/**
 * Draws [shape] as glass behind the content: soft shadow, blurred backdrop (when [GlassLook.blur] > 0, the device
 * supports it and a [LocalGlassBackdrop] is provided), tint, top rim light and hairline border. Does not clip.
 */
fun Modifier.glass(
    shape: Shape,
    look: GlassLook,
): Modifier = this then GlassElement(shape, look)

private data class GlassElement(
    val shape: Shape,
    val look: GlassLook,
) : ModifierNodeElement<GlassNode>() {
    override fun create() = GlassNode(shape, look)

    override fun update(node: GlassNode) {
        node.shape = shape
        node.look = look
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "glass"
        properties["shape"] = shape
        properties["look"] = look
    }
}

private const val SHADOW_DROP = 0.35f
private const val RIM_FADE = 0.45f

private class GlassNode(
    var shape: Shape,
    var look: GlassLook,
) : Modifier.Node(),
    DrawModifierNode,
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode {
    private var blurLayer: GraphicsLayer? = null

    /** The radius [blurLayer]'s render effect was built for, so the effect isn't rebuilt on every draw. */
    private var blurRadius = Float.NaN
    private var position = Offset.Unspecified
    private val shadowPaint = Paint().asFrameworkPaint().apply { isAntiAlias = true }
    private var shadowRadius = 0f
    private val path = Path()

    override fun onDetach() {
        blurLayer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        blurLayer = null
        blurRadius = Float.NaN
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val p = coordinates.positionInWindow()
        if (p != position) {
            position = p
            if (look.blur > 0.dp) invalidateDraw()
        }
    }

    override fun ContentDrawScope.draw() {
        val outline = shape.createOutline(size, layoutDirection, this)
        path.reset()
        path.addOutline(outline)
        if (look.elevation > 0.dp && look.shadow.alpha > 0f) drawShadow()
        drawBackdrop()
        drawOutline(outline, look.fill)
        // Light catches the top edge: a rim that fades out halfway down.
        drawOutline(
            outline,
            Brush.verticalGradient(0f to look.highlight, RIM_FADE to Color.Transparent),
            style = Stroke(1.5.dp.toPx()),
        )
        drawOutline(outline, look.border, style = Stroke(1.dp.toPx()))
        drawContent()
    }

    /** A soft shadow that is only drawn outside the shape, so it never greys out the translucent glass. */
    private fun DrawScope.drawShadow() {
        val radius = look.elevation.toPx()
        if (radius != shadowRadius) {
            shadowRadius = radius
            shadowPaint.maskFilter = BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL)
        }
        shadowPaint.color = look.shadow.toArgb()
        clipPath(path, ClipOp.Difference) {
            drawIntoCanvas { canvas ->
                canvas.save()
                canvas.translate(0f, radius * SHADOW_DROP)
                canvas.nativeCanvas.drawPath(path.asAndroidPath(), shadowPaint)
                canvas.restore()
            }
        }
    }

    private fun DrawScope.drawBackdrop() {
        if (look.blur <= 0.dp || !GlassBlurSupported || position == Offset.Unspecified) return
        val backdrop = currentValueOf(LocalGlassBackdrop) ?: return
        val layer = blurLayer ?: requireGraphicsContext().createGraphicsLayer().also { blurLayer = it }
        val radius = look.blur.toPx()
        if (radius != blurRadius) {
            blurRadius = radius
            layer.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
        }
        val shift = backdrop.origin - position
        layer.record(size.toIntSize()) {
            translate(shift.x, shift.y) { drawLayer(backdrop.layer) }
        }
        clipPath(path) { drawLayer(layer) }
    }
}

private const val PRESSED_SCALE = 0.97f

/**
 * A glass panel. With [onClick] it presses in slightly (a critically damped spring, none under reduced motion) and
 * gives a light haptic tick on long-press.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
    look: GlassLook = GlassDefaults.card(),
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    role: Role? = null,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    val clickable = onClick != null || onLongClick != null
    val interaction = remember { MutableInteractionSource() }
    val haptics = rememberHaptics()
    Box(
        modifier
            .then(if (clickable) Modifier.pressScale(interaction) else Modifier)
            .glass(shape, look)
            .then(
                if (clickable) {
                    Modifier.combinedClickable(
                        interactionSource = interaction,
                        indication = null,
                        onClickLabel = onClickLabel,
                        role = role,
                        onLongClick =
                            onLongClick?.let {
                                {
                                    haptics.longPress()
                                    it()
                                }
                            },
                        onClick = onClick ?: {},
                    )
                } else {
                    Modifier
                },
            ),
        contentAlignment = contentAlignment,
        content = content,
    )
}

/** Shrinks the element a touch while [interaction] is pressed: the "floaty" press feel. */
@Composable
fun Modifier.pressScale(interaction: MutableInteractionSource): Modifier {
    if (rememberReducedMotion()) return this
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) PRESSED_SCALE else 1f,
        spring(dampingRatio = 1f, stiffness = 900f),
        label = "press",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** A round header button: a 44dp glass circle (48dp touch target) with an icon in the accent colour. */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary,
    badge: Int? = null,
) {
    // The 48dp box takes the click (so the touch target really is 48dp) and merges the badge into the button's label.
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .size(48.dp)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            Modifier.size(44.dp).pressScale(interaction),
            shape = CircleShape,
            look = GlassDefaults.button(),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(22.dp))
        }
        if (badge != null && badge > 0) {
            CountBadge(badge, Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-2).dp))
        }
    }
}

/** Small red count bubble (unread notifications). */
@Composable
fun CountBadge(
    count: Int,
    modifier: Modifier = Modifier,
) {
    val fill = GiuTheme.colors.brandRed
    Box(
        modifier
            .size(if (count > 9) 22.dp else 18.dp)
            .drawBehind { drawCircle(fill) },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (count > 99) "99+" else count.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            maxLines = 1,
        )
    }
}

private const val GLOW_PERIOD_MS = 36_000f
private const val GLOW_FRAME_MS = 250L
private const val TWO_PI = 2 * PI

/**
 * The app's backdrop: a flat background with two large, faint glows (marigold top left, blue bottom right)
 * that drift slowly, so glass has something to refract. The drift ticks at 4 fps (it moves a few dp a second, and each
 * tick re-records the backdrop that every glass surface blurs, so fewer ticks is much cheaper),
 * pauses when the app is in the background, and stands still under reduced motion. [content] is laid out in a
 * full-size box of its own.
 */
@Composable
fun AmbientBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val base = MaterialTheme.colorScheme.background
    val warm = GiuTheme.colors.glowWarm
    val cool = GiuTheme.colors.glowCool
    val reduced = rememberReducedMotion()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    var phase by remember { mutableFloatStateOf(0f) }
    val moving = !reduced && lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(moving) {
        while (moving) {
            phase = (System.currentTimeMillis() % GLOW_PERIOD_MS.toLong()) / GLOW_PERIOD_MS
            delay(GLOW_FRAME_MS)
        }
    }
    Box(
        modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(base)
                val a = phase * TWO_PI
                val r = size.maxDimension * 0.55f
                val warmCenter =
                    Offset(
                        size.width * (0.15f + 0.08f * cos(a).toFloat()),
                        size.height * (0.12f + 0.05f * sin(a).toFloat()),
                    )
                val coolCenter =
                    Offset(
                        size.width * (0.9f - 0.08f * sin(a).toFloat()),
                        size.height * (0.85f + 0.05f * cos(a).toFloat()),
                    )
                drawCircle(Brush.radialGradient(listOf(warm, Color.Transparent), warmCenter, r), r, warmCenter)
                drawCircle(Brush.radialGradient(listOf(cool, Color.Transparent), coolCenter, r), r, coolCenter)
            },
    ) {
        // The content gets its own layer, so a glow tick only redraws the glows and reuses the content's recorded
        // drawing (cards, shadows, text) instead of running every draw call underneath again 4 times a second.
        Box(Modifier.fillMaxSize().graphicsLayer {}, content = content)
    }
}
