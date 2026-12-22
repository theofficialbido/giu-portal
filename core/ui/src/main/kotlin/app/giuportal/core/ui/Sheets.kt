package app.giuportal.core.ui

import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import app.giuportal.core.ui.theme.GiuTheme
import kotlinx.coroutines.launch

private val SheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
private val DialogShape = RoundedCornerShape(28.dp)
private val BehindBlur = 28.dp

private tailrec fun View.dialogWindow(): Window? {
    if (this is DialogWindowProvider) return window
    val parent = parent as? View ?: return null
    return parent.dialogWindow()
}

/**
 * Frosts the app behind the sheet or dialog this is called in (Android 12+ cross-window blur, when the device and
 * battery saver allow it). Elsewhere the scrim alone separates the layers.
 */
@Composable
private fun BlurBehindWindow() {
    if (!GlassBlurSupported) return
    val view = LocalView.current
    val radius = with(LocalDensity.current) { BehindBlur.roundToPx() }
    DisposableEffect(view) {
        val window = view.dialogWindow()
        if (window != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.apply { blurBehindRadius = radius }
        }
        onDispose { }
    }
}

/** Sheet and dialog tint: lighter where the app behind is frosted, denser where it can't be. */
@Composable
private fun overlayFill() =
    if (GlassBlurSupported) {
        GiuTheme.colors.glassChrome.copy(alpha = OVERLAY_BLURRED)
    } else {
        GiuTheme.colors.glassChromeSolid
    }

private const val OVERLAY_BLURRED = 0.86f

/**
 * Bottom sheet in glass: rounded top, grab handle, the app frosted behind it, and with [title] a centred heading and
 * a round close button. Drag down, tap outside or press close to dismiss.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    skipPartiallyExpanded: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = skipPartiallyExpanded)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = SheetShape,
        containerColor = overlayFill(),
        contentColor = MaterialTheme.colorScheme.onSurface,
        scrimColor = MaterialTheme.colorScheme.scrim,
        tonalElevation = 0.dp,
        dragHandle = { GrabHandle() },
    ) {
        BlurBehindWindow()
        CompositionLocalProvider(LocalGlassBackdrop provides null) {
            if (title != null) {
                SheetTitle(title) {
                    scope.launch { sheetState.hide() }.invokeOnCompletion { onDismissRequest() }
                }
            }
            content()
        }
    }
}

@Composable
private fun GrabHandle() {
    Box(
        Modifier
            .padding(top = 10.dp, bottom = 6.dp)
            .width(40.dp)
            .height(4.dp)
            .clip(CircleShape)
            .background(GiuTheme.colors.inkFaint),
    )
}

@Composable
private fun SheetTitle(
    title: String,
    onClose: () -> Unit,
) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            color = GiuTheme.colors.signalText,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 56.dp)
                    .semantics { heading() },
        )
        GlassIconButton(
            Icons.Rounded.Close,
            contentDescription = "Close",
            onClick = onClose,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}

/**
 * Dialog in glass with [androidx.compose.material3.AlertDialog]'s slots, so call sites swap one for the other.
 * Title centred, body in muted text, buttons right-aligned; the app is frosted behind it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) {
    BasicAlertDialog(onDismissRequest = onDismissRequest, modifier = modifier) {
        BlurBehindWindow()
        CompositionLocalProvider(LocalGlassBackdrop provides null) {
            Column(
                Modifier
                    .widthIn(max = 420.dp)
                    .glass(DialogShape, GlassDefaults.chrome().copy(fill = overlayFill(), blur = 0.dp))
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                icon?.let { Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) { it() } }
                title?.let {
                    ProvideTextStyle(MaterialTheme.typography.headlineSmall.copy(textAlign = TextAlign.Center)) {
                        Box(Modifier.semantics { heading() }) { it() }
                    }
                }
                text?.let {
                    ProvideTextStyle(MaterialTheme.typography.bodyMedium.copy(color = GiuTheme.colors.inkMuted)) {
                        // Scrolls so a long text or large font can't push the buttons off the screen.
                        Box(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())) {
                            it()
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    dismissButton?.invoke()
                    confirmButton()
                }
            }
        }
    }
}
