package app.giuportal.feature.cms

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.annotation.OptIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import app.giuportal.core.ui.EmptyState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File

private const val MAX_PAGE_WIDTH_PX = 1600

// A share of the app heap for rendered pages (an A4 page at full width is about 14 MB).
private const val CACHE_MEMORY_DIVISOR = 8

private const val A4_RATIO = 1.414f

/** The result of opening a PDF; [renderer] is null when it is damaged or password-protected. */
private class Opened(
    val renderer: PdfRenderer?,
)

/**
 * In-app PDF viewer on the platform PdfRenderer: no third-party PDF engine, no JavaScript, nothing leaves the app.
 * PdfRenderer allows one page open at a time, hence the mutex.
 */
@Composable
fun PdfViewer(
    file: File,
    modifier: Modifier = Modifier,
) {
    val lock = remember { Mutex() }
    // Opening parses the document: off the main thread so a large PDF doesn't freeze the screen.
    val opened by produceState<Opened?>(null, file) {
        val opening =
            withContext(Dispatchers.IO + NonCancellable) {
                var descriptor: ParcelFileDescriptor? = null
                runCatching {
                    descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                    PdfRenderer(checkNotNull(descriptor))
                }.onFailure {
                    // A password-protected or damaged PDF: the renderer never took the descriptor over, so close it here.
                    runCatching { descriptor?.close() }
                }.getOrNull()
            }
        if (isActive) value = Opened(opening) else runCatching { opening?.close() }
    }
    val renderer = opened?.renderer
    DisposableEffect(renderer) {
        onDispose {
            // Under the render lock and off the main thread: closing while a page is open or being drawn throws.
            renderer?.let { r ->
                CoroutineScope(Dispatchers.IO).launch { lock.withLock { runCatching { r.close() } } }
            }
        }
    }
    if (opened == null) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.semantics { contentDescription = "Opening the PDF" })
        }
        return
    }
    if (renderer == null) {
        EmptyState(
            Icons.Outlined.ErrorOutline,
            "This PDF can't be opened",
            "The file may be damaged or password-protected. Delete the download and download it again.",
            modifier,
        )
        return
    }
    BoxWithConstraints(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant)) {
        val widthPx = with(LocalDensity.current) { maxWidth.toPx() }.toInt().coerceAtMost(MAX_PAGE_WIDTH_PX)
        // Rendered pages by index, so scrolling back doesn't render them again; sized in bytes, not pages.
        val cache =
            remember(renderer, widthPx) {
                object : LruCache<Int, Bitmap>((Runtime.getRuntime().maxMemory() / CACHE_MEMORY_DIVISOR).toInt()) {
                    override fun sizeOf(
                        key: Int,
                        value: Bitmap,
                    ) = value.byteCount
                }
            }
        // Height over width of the pages rendered so far, so a page being rendered reserves its real height.
        val ratios = remember(renderer, widthPx) { mutableStateMapOf<Int, Float>() }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(renderer.pageCount) { index ->
                var bitmap by remember { mutableStateOf(cache[index]) }
                var failed by remember { mutableStateOf(false) }
                var attempt by remember { mutableIntStateOf(0) }
                LaunchedEffect(index, widthPx, attempt) {
                    if (bitmap != null) return@LaunchedEffect
                    failed = false
                    val rendered =
                        withContext(Dispatchers.IO) {
                            lock.withLock {
                                // The viewer may have been closed while this waited for the lock: leave the spinner.
                                runCatching {
                                    renderer.openPage(index).use { page ->
                                        val height =
                                            (widthPx.toFloat() * page.height / page.width).toInt().coerceAtLeast(1)
                                        Bitmap.createBitmap(widthPx, height, Bitmap.Config.ARGB_8888).also {
                                            it.eraseColor(Color.WHITE)
                                            page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                        }
                                    }
                                }.getOrNull()
                            }
                        }
                    if (rendered == null) {
                        failed = true
                    } else {
                        cache.put(index, rendered)
                        ratios[index] = rendered.height.toFloat() / rendered.width
                        bitmap = rendered
                    }
                }
                val b = bitmap
                if (b == null) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f / (ratios[index] ?: ratios.values.firstOrNull() ?: A4_RATIO))
                            .then(if (failed) Modifier.clickable { attempt++ } else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (failed) {
                            Text("Couldn't show page ${index + 1}. Tap to try again.")
                        } else {
                            val label = "Loading page ${index + 1}"
                            CircularProgressIndicator(Modifier.semantics { contentDescription = label })
                        }
                    }
                } else {
                    Image(
                        b.asImageBitmap(),
                        "Page ${index + 1}",
                        Modifier.fillMaxWidth(),
                        contentScale = ContentScale.FillWidth,
                    )
                }
            }
        }
    }
}

/**
 * Recordings that CMS serves as plain files, streamed with Media3 through the app's own OkHttp client, so NTLM, the
 * host allowlist, pinning and the redirect guard all apply to video too.
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoPlayer(
    url: String,
    client: OkHttpClient,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // Where playback was when the screen was last left, so turning the phone doesn't start the recording over.
    var position by rememberSaveable(url) { mutableLongStateOf(0L) }
    val player =
        remember(url) {
            ExoPlayer
                .Builder(context)
                .setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(client)))
                .build()
                .apply {
                    setMediaItem(MediaItem.fromUri(url), position)
                    prepare()
                    playWhenReady = true
                }
        }
    var failed by remember(url) { mutableStateOf(false) }
    var buffering by remember(url) { mutableStateOf(true) }
    // Audio would otherwise keep playing with the app in the background.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        player.pause()
        position = player.currentPosition
    }
    DisposableEffect(player) {
        val listener =
            object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    failed = true
                }

                override fun onPlaybackStateChanged(state: Int) {
                    buffering = state == Player.STATE_BUFFERING
                }
            }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    if (failed) {
        EmptyState(
            Icons.Outlined.ErrorOutline,
            "This video can't be played",
            "Check your connection and open it again. If it keeps failing, try signing in again from Settings.",
            modifier,
        )
        return
    }
    Box(modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
        AndroidView(
            factory = { PlayerView(it).apply { this.player = player } },
            modifier = Modifier.fillMaxSize(),
        )
        if (buffering) CircularProgressIndicator(Modifier.align(Alignment.Center))
    }
}
