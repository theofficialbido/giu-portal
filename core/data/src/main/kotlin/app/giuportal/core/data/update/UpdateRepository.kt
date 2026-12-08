package app.giuportal.core.data.update

import android.content.Context
import app.giuportal.core.data.session.Session
import app.giuportal.core.data.settings.SettingsRepository
import app.giuportal.core.data.settings.UpdatePrefs
import app.giuportal.network.BlockedRequestException
import app.giuportal.network.ResponseTooLargeException
import app.giuportal.network.UpdateFetcher
import app.giuportal.network.UpdateHttpException
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrl
import okio.buffer
import okio.sink
import java.io.File
import java.io.IOException
import java.time.Duration
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLException

/** The answer to "is there a newer version?". */
sealed interface CheckResult {
    data object UpToDate : CheckResult

    data class Available(
        val release: ReleaseInfo,
    ) : CheckResult

    data class Failed(
        val message: String,
    ) : CheckResult
}

/** Where an update is between "Update" and Android's install screen. */
sealed interface InstallState {
    data object Idle : InstallState

    /** [progress] 0..1. */
    data class Downloading(
        val progress: Float,
    ) : InstallState

    data object Verifying : InstallState

    /** Android's "Install unknown apps" is off for this app; Settings has to be opened first. */
    data object NeedsPermission : InstallState

    data object Installing : InstallState

    data class Failed(
        val message: String,
    ) : InstallState
}

data class UpdateStatus(
    val checking: Boolean = false,
    /** This process's latest check, for the result line in Settings. */
    val lastResult: CheckResult? = null,
    val install: InstallState = InstallState.Idle,
    /** The release being downloaded or installed. */
    val installing: ReleaseInfo? = null,
)

/**
 * Checks GitHub Releases for a newer version and installs it on request. Only the updater's own client is used
 * ([UpdateClient]), the answer is parsed as untrusted, and an APK is installed only after [ApkVerifier] accepted it.
 * Nothing is sent but the request itself: no account, device or usage data.
 */
@Singleton
class UpdateRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val config: UpdateConfig,
        @UpdateClient private val fetcher: UpdateFetcher,
        private val settings: SettingsRepository,
        private val session: Session,
        private val verifier: ApkVerifier,
        private val installer: UpdateInstaller,
        private val notifier: UpdateNotifier,
        private val scheduler: UpdateScheduler,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val checkLock = Mutex()
        private val state = MutableStateFlow(UpdateStatus())
        private var installJob: Job? = null

        @Volatile private var pendingApk: File? = null

        /** Versions the user answered "Later" for, until the app restarts. */
        private val snoozed = MutableStateFlow<Set<String>>(emptySet())

        val status: StateFlow<UpdateStatus> = state.asStateFlow()

        val prefs: Flow<UpdatePrefs> = settings.settings.map { it.updates }.distinctUntilChanged()

        /** This build's version, as shown in Settings. */
        val currentVersion: String get() = config.versionName

        /**
         * The release to offer in the in-app prompt: newer than this app, not skipped, not put off with "Later" in this
         * run, and never in the demo (which makes no network calls).
         */
        val prompt: Flow<ReleaseInfo?> =
            combine(prefs, snoozed, session.demo) { p, later, demo ->
                p.available?.takeIf {
                    !demo && AppVersion.isNewer(it.version, config.versionName) && it.version != p.skippedVersion &&
                        it.version !in later
                }
            }.distinctUntilChanged()

        /** Starts or stops the daily background check to match the setting. Called at app start. */
        suspend fun start() {
            scheduler.apply(
                settings.settings
                    .first()
                    .updates.autoCheck,
            )
        }

        suspend fun setAutoCheck(enabled: Boolean) {
            settings.update { it.copy(updates = it.updates.copy(autoCheck = enabled)) }
            scheduler.apply(enabled)
        }

        /** Settings, "Check now", and the background worker. */
        suspend fun check(manual: Boolean): CheckResult =
            checkLock.withLock {
                if (session.demo.value) {
                    return@withLock CheckResult
                        .Failed("Update checks are off in the demo, which works offline.")
                        .also { r -> state.update { it.copy(lastResult = r) } }
                }
                state.update { it.copy(checking = true) }
                val result =
                    try {
                        val release =
                            GitHubReleaseParser.parse(
                                fetcher.getText(config.latestReleaseUrl, GITHUB_JSON, MAX_JSON_BYTES),
                            )
                        val newer = AppVersion.isNewer(release.version, config.versionName)
                        settings.update { s ->
                            s.copy(
                                updates =
                                    s.updates.copy(
                                        lastChecked = System.currentTimeMillis(),
                                        available = release.takeIf { newer },
                                        // Asking again by hand means "show it to me", even a version skipped before.
                                        skippedVersion =
                                            if (manual &&
                                                s.updates.skippedVersion == release.version
                                            ) {
                                                ""
                                            } else {
                                                s.updates.skippedVersion
                                            },
                                    ),
                            )
                        }
                        if (newer) CheckResult.Available(release) else CheckResult.UpToDate
                    } catch (e: CancellationException) {
                        state.update { it.copy(checking = false) }
                        throw e
                    } catch (e: Exception) {
                        CheckResult.Failed(describe(e))
                    }
                if (manual && result is CheckResult.Available) snoozed.update { it - result.release.version }
                state.update { it.copy(checking = false, lastResult = result) }
                result
            }

        /**
         * The daily check: silent, at most once in 24 hours (a manual check counts), and only while automatic checks
         * are on. A newer version posts one notification per version.
         */
        suspend fun backgroundCheck() {
            val before = settings.settings.first().updates
            if (!before.autoCheck || session.demo.value) return
            if (System.currentTimeMillis() - before.lastChecked < MIN_INTERVAL.toMillis()) return
            val result = check(manual = false) as? CheckResult.Available ?: return
            val version = result.release.version
            val now = settings.settings.first().updates
            if (version == now.skippedVersion || version == now.notifiedVersion) return
            notifier.updateAvailable(result.release)
            settings.update { it.copy(updates = it.updates.copy(notifiedVersion = version)) }
        }

        /** "Later": no prompt for this version until the app starts again. */
        fun later(release: ReleaseInfo) = snoozed.update { it + release.version }

        /** "Skip this version": remembered; a later version is offered again. */
        fun skip(release: ReleaseInfo) =
            scope.launch {
                settings.update { it.copy(updates = it.updates.copy(skippedVersion = release.version)) }
            }

        /** "Update": download, verify, then hand to Android's installer (asking for the install permission first). */
        fun startUpdate(release: ReleaseInfo) {
            if (session.demo.value || installJob?.isActive == true) return
            state.update { it.copy(install = InstallState.Downloading(0f), installing = release) }
            installJob = scope.launch { runUpdate(release) }
        }

        /** Back from Android's "Install unknown apps" page: install if it was allowed. */
        fun continueAfterPermission() {
            val apk = pendingApk ?: return
            if (state.value.install != InstallState.NeedsPermission || !installer.canInstall()) return
            installJob = scope.launch { install(apk) }
        }

        fun permissionIntent() = installer.permissionIntent()

        /** Stops a download, or closes a failure or permission message. */
        fun cancel() {
            installJob?.cancel()
            installJob = null
            pendingApk = null
            updatesDir().deleteRecursively()
            state.update { it.copy(install = InstallState.Idle, installing = null) }
        }

        /** From the installer's status receiver; [error] null means it went through (the app is replaced). */
        fun installFinished(error: String?) {
            state.update {
                if (error == null) {
                    it.copy(install = InstallState.Idle, installing = null)
                } else {
                    it.copy(install = InstallState.Failed(error))
                }
            }
        }

        private suspend fun runUpdate(release: ReleaseInfo) {
            val failure =
                try {
                    val apk = download(release)
                    state.update { it.copy(install = InstallState.Verifying) }
                    when (val verdict = verifier.verify(apk)) {
                        is ApkVerdict.Refused -> {
                            apk.delete()
                            verdict.reason
                        }

                        is ApkVerdict.Accepted -> {
                            pendingApk = apk
                            if (installer.canInstall()) {
                                install(apk)
                            } else {
                                state.update { it.copy(install = InstallState.NeedsPermission) }
                            }
                            null
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    describe(e)
                }
            if (failure != null) state.update { it.copy(install = InstallState.Failed(failure)) }
        }

        private suspend fun download(release: ReleaseInfo): File {
            val dir = updatesDir().apply { deleteRecursively() }
            check(dir.mkdirs() || dir.isDirectory) { "Couldn't make room for the download" }
            val apk = File(dir, "update.apk")
            var shown = -1
            apk.sink().buffer().use { sink ->
                fetcher.download(release.apkUrl.toHttpUrl(), release.apkSize, sink) { got, _ ->
                    val percent = (got * PERCENT / release.apkSize).toInt()
                    if (percent != shown) {
                        shown = percent
                        state.update { it.copy(install = InstallState.Downloading(percent / PERCENT.toFloat())) }
                    }
                }
            }
            if (apk.length() != release.apkSize) {
                apk.delete()
                throw IOException("The download was incomplete (${apk.length()} of ${release.apkSize} bytes)")
            }
            return apk
        }

        private suspend fun install(apk: File) {
            state.update { it.copy(install = InstallState.Installing) }
            try {
                installer.install(apk)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state.update { it.copy(install = InstallState.Failed("Couldn't start the install: ${describe(e)}")) }
            }
        }

        private fun updatesDir() = File(context.cacheDir, "updates")

        private fun describe(e: Exception): String =
            when (e) {
                is UpdateHttpException -> {
                    when (e.code) {
                        HTTP_FORBIDDEN, HTTP_TOO_MANY -> "GitHub is limiting requests right now. Try again later."
                        HTTP_NOT_FOUND -> "No published release found for ${config.repo}."
                        else -> "GitHub answered HTTP ${e.code}."
                    }
                }

                is ReleaseFormatException -> {
                    e.message.orEmpty()
                }

                is BlockedRequestException -> {
                    "Blocked for safety: ${e.message}"
                }

                is ResponseTooLargeException -> {
                    "The download was larger than the release said."
                }

                is SSLException -> {
                    "Couldn't verify GitHub's certificate. Someone may be intercepting this network."
                }

                is IOException -> {
                    "Couldn't reach GitHub. Check your connection."
                }

                else -> {
                    "Something went wrong (${e::class.java.simpleName})."
                }
            }

        private companion object {
            const val GITHUB_JSON = "application/vnd.github+json"
            const val MAX_JSON_BYTES = 1024L * 1024
            const val PERCENT = 100
            const val HTTP_FORBIDDEN = 403
            const val HTTP_NOT_FOUND = 404
            const val HTTP_TOO_MANY = 429
            val MIN_INTERVAL: Duration = Duration.ofHours(24)
        }
    }
