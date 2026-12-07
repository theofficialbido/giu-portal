package app.giuportal

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.giuportal.core.data.settings.ThemeMode
import app.giuportal.core.ui.LocalShowErrors
import app.giuportal.core.ui.theme.GiuTheme
import app.giuportal.core.ui.theme.rememberThemeSpec
import app.giuportal.model.theme.Themes
import dagger.hilt.android.AndroidEntryPoint

/** FragmentActivity (not ComponentActivity) because BiometricPrompt needs one. */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    private val mainViewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The recents screen shows a blank card instead of a screenshot of grades or the schedule.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(false)
        holdFirstDrawUntilSettingsLoad()
        setContent {
            val settings by mainViewModel.settings.collectAsStateWithLifecycle()
            // Derived, so changing an unrelated setting doesn't recompose the whole app from the root.
            val themeMode by remember { derivedStateOf { settings?.themeMode ?: ThemeMode.SYSTEM } }
            val showErrors by remember { derivedStateOf { settings?.showErrors ?: true } }
            val themePreset by remember { derivedStateOf { settings?.themePreset ?: Themes.DEFAULT } }
            val themeAccent by remember { derivedStateOf { settings?.themeAccent ?: Themes.DEFAULT_CUSTOM_ACCENT } }
            val wallpaperColors by remember { derivedStateOf { settings?.wallpaperColors ?: false } }
            val spec = rememberThemeSpec(themePreset, themeAccent, wallpaperColors)
            val dark =
                when (themeMode) {
                    ThemeMode.SYSTEM -> isSystemInDarkTheme()
                    ThemeMode.LIGHT -> false
                    ThemeMode.DARK -> true
                }
            // System bar icons follow the app theme, not the system one, when the user forces a mode.
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                )
                onDispose {}
            }
            GiuTheme(darkTheme = dark, spec = spec) {
                CompositionLocalProvider(LocalShowErrors provides showErrors) { AppRoot(onWiped = ::restart) }
            }
        }
    }

    /**
     * Until the settings have loaded the theme is unknown: a first frame in the default theme would flash light before
     * a forced dark theme (or the reverse). The window keeps showing its background instead, for at most
     * [FIRST_DRAW_TIMEOUT_MS], so a slow or failing read can never hold the screen blank.
     */
    private fun holdFirstDrawUntilSettingsLoad() {
        val deadline = SystemClock.uptimeMillis() + FIRST_DRAW_TIMEOUT_MS
        // Touching the view model here starts the settings read before the first composition.
        if (mainViewModel.settings.value != null) return
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    // A cancelled draw is retried on the next frame, so this is checked again until it passes.
                    val ready = mainViewModel.settings.value != null || SystemClock.uptimeMillis() >= deadline
                    if (ready) content.viewTreeObserver.removeOnPreDrawListener(this)
                    return ready
                }
            },
        )
    }

    /** After a wipe nothing in memory may survive, so the process is restarted from scratch. */
    private fun restart() {
        val intent =
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        startActivity(intent)
        finishAffinity()
        Runtime.getRuntime().exit(0)
    }

    private companion object {
        const val FIRST_DRAW_TIMEOUT_MS = 1_000L
    }
}
