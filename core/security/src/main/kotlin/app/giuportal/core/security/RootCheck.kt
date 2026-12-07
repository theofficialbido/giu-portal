package app.giuportal.core.security

import android.os.Build
import java.io.File

/**
 * Heuristics only, and only used to show a warning. Without Play Integrity (which needs a server) root can't be
 * detected reliably, and a determined attacker with root defeats any client-side check; see docs/threat-model.md.
 */
object RootCheck {
    private val SU_PATHS =
        listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/system/su",
            "/vendor/bin/su",
            "/su/bin/su",
            "/data/local/xbin/su",
            "/data/local/bin/su",
            "/data/adb/magisk",
            "/system/app/Superuser.apk",
        )

    fun indicators(): List<String> =
        buildList {
            if (Build.TAGS?.contains("test-keys") == true) add("Build signed with test keys")
            SU_PATHS.filter { File(it).exists() }.forEach { add("Found $it") }
            if (File("/system/bin/.ext").exists()) add("Found /system/bin/.ext")
        }

    fun looksRooted(): Boolean = indicators().isNotEmpty()
}
