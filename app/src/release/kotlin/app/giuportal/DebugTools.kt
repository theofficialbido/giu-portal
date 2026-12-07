package app.giuportal

import android.app.Application

/** Release: no logging, no debug tooling. */
object DebugTools {
    fun install(
        @Suppress("UNUSED_PARAMETER") app: Application,
    ) = Unit
}
