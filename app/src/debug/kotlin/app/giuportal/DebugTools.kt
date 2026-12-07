package app.giuportal

import android.app.Application
import timber.log.Timber

/**
 * Debug builds only: Timber logging. The release variant of this object plants no tree, so Timber calls (core:data
 * still ships Timber) log nothing there.
 */
object DebugTools {
    fun install(
        @Suppress("UNUSED_PARAMETER") app: Application,
    ) {
        Timber.plant(Timber.DebugTree())
    }
}
