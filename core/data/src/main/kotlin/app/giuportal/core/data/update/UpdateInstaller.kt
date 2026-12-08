package app.giuportal.core.data.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.IntentCompat
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Hands a verified APK to Android's PackageInstaller (session API). Android shows its own confirmation, re-checks the
 * signature itself, and replaces the app; this app never installs anything silently.
 */
@Singleton
class UpdateInstaller
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        /** "Install unknown apps" allowed for this app (Android 8+ asks per app). */
        fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

        /** Opens this app's "Install unknown apps" page in Android's settings. */
        fun permissionIntent(): Intent =
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        suspend fun install(apk: File) =
            withContext(Dispatchers.IO) {
                val installer = context.packageManager.packageInstaller
                val params =
                    PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                        setAppPackageName(context.packageName)
                        setSize(apk.length())
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
                        }
                    }
                val id = installer.createSession(params)
                try {
                    installer.openSession(id).use { session ->
                        session.openWrite("base.apk", 0, apk.length()).use { out ->
                            apk.inputStream().use { it.copyTo(out) }
                            session.fsync(out)
                        }
                        session.commit(statusReceiver(id).intentSender)
                    }
                } catch (e: Exception) {
                    runCatching { installer.abandonSession(id) }
                    throw e
                }
            }

        /**
         * Explicit (this app's own, unexported receiver) and mutable, because the installer fills in the status
         * extras. Nothing else can address the receiver.
         */
        private fun statusReceiver(sessionId: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                sessionId,
                Intent(context, UpdateInstallReceiver::class.java).setAction(ACTION_STATUS),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )

        companion object {
            const val ACTION_STATUS = "app.giuportal.action.UPDATE_INSTALL_STATUS"
        }
    }

/**
 * Receives the install session's status. Not exported: only the PendingIntent above reaches it. When Android needs the
 * user to confirm, it hands back its own confirmation screen, which is started here.
 */
@AndroidEntryPoint
class UpdateInstallReceiver : BroadcastReceiver() {
    @Inject lateinit var updates: UpdateRepository

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != UpdateInstaller.ACTION_STATUS) return
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (confirm == null) {
                    updates.installFinished("Android didn't show its install screen.")
                } else {
                    context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                updates.installFinished(null)
            }

            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                updates.installFinished("The update was cancelled.")
            }

            else -> {
                val detail = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)?.take(MAX_MESSAGE)
                updates.installFinished(
                    "Android couldn't install the update${detail?.let { ": $it" } ?: " ($status)"}.",
                )
            }
        }
    }

    private companion object {
        const val MAX_MESSAGE = 120
    }
}
