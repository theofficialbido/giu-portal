package app.giuportal.core.data.sync

import app.giuportal.core.data.cms.CmsRepository
import app.giuportal.core.data.portal.CredentialsRejectedException
import app.giuportal.core.data.portal.HttpStatusException
import app.giuportal.core.data.portal.PortalRepository
import app.giuportal.core.data.portal.SectionNotFoundException
import app.giuportal.core.data.reminders.Reminders
import app.giuportal.core.data.session.LockedException
import app.giuportal.core.data.session.Session
import app.giuportal.core.data.settings.SettingsRepository
import app.giuportal.model.PortalSection
import app.giuportal.network.BlockedRequestException
import app.giuportal.network.CertificateProblem
import app.giuportal.network.ResponseTooLargeException
import app.giuportal.network.certificateProblem
import app.giuportal.network.ntlm.NtlmException
import app.giuportal.parser.ParseException
import app.giuportal.parser.SignedOutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/** Posts change notifications. Implemented in :app (channels, PendingIntents). */
fun interface Notifier {
    fun notify(events: List<ChangeEvent>)
}

/** Lets the widget module refresh itself after data changes, without :core:data depending on Glance. */
fun interface WidgetRefresher {
    suspend fun refresh()
}

/** Pages a sync touches: every portal section plus the CMS home. */
enum class SyncTarget { CMS, SCHEDULE, EXAMS, GRADES, ATTENDANCE, TRANSCRIPT, FINANCIALS, EVALUATE, NOTIFICATIONS }

data class SyncStatus(
    val running: Boolean = false,
    val lastFinished: Instant? = null,
    /** Last error per page, user-readable. Empty when everything worked. */
    val errors: Map<SyncTarget, String> = emptyMap(),
    val credentialsRejected: Boolean = false,
)

/** At most one manual refresh of the same page per 30 s. */
class RefreshThrottle(
    private val intervalMillis: Long = 30_000,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val last = mutableMapOf<SyncTarget, Long>()

    @Synchronized
    fun allow(target: SyncTarget): Boolean {
        val now = clock()
        val previous = last[target]
        if (previous != null && now - previous < intervalMillis) return false
        last[target] = now
        return true
    }
}

@Singleton
class SyncEngine
    @Inject
    constructor(
        private val portal: PortalRepository,
        private val cms: CmsRepository,
        private val settings: SettingsRepository,
        private val notifier: Notifier,
        private val widgets: Set<@JvmSuppressWildcards WidgetRefresher>,
        private val reminders: Reminders,
        private val session: Session,
    ) {
        private val mutex = Mutex()
        private val throttle = RefreshThrottle()
        private val _status = MutableStateFlow(SyncStatus())
        val status: StateFlow<SyncStatus> = _status.asStateFlow()

        /**
         * Syncs [targets] one after another (the client spaces requests out). [manual] applies the per-page
         * throttle; [notify] posts notifications for changes (background runs). Returns this run's own outcome: errors of
         * the pages it attempted, not the older ones [status] still shows.
         */
        suspend fun sync(
            targets: List<SyncTarget> = SyncTarget.entries,
            manual: Boolean,
            notify: Boolean,
        ): SyncStatus =
            mutex.withLock {
                // The demo account is invented data and never contacts GIU: a refresh just reports "up to date".
                if (session.demo.value) {
                    _status.value = SyncStatus(lastFinished = Instant.now())
                    return@withLock _status.value
                }
                _status.update { it.copy(running = true) }
                val errors = mutableMapOf<SyncTarget, String>()
                val events = mutableListOf<ChangeEvent>()
                var rejected = false
                val attempted = mutableSetOf<SyncTarget>()
                try {
                    // Stop at the first error that will repeat for every page (bad credentials, locked vault).
                    // A sequence, so the throttle slot is taken only when a page is reached: one skipped after the break
                    // below must not use its slot up.
                    for (target in targets.asSequence().filter { !manual || throttle.allow(it) }) {
                        attempted += target
                        val failure =
                            try {
                                runSteps(steps(target), events)
                                null
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                e
                            } ?: continue
                        // A 401 with no credentials left means the app locked mid-sync (the auto-lock wipes them), not
                        // that GIU refused the password: say "Locked", or the user is told to log out and sign in again.
                        val lockedMidSync = failure is CredentialsRejectedException && session.current() == null
                        errors[target] = if (lockedMidSync) describe(LockedException()) else describe(failure)
                        rejected = failure is CredentialsRejectedException && !lockedMidSync
                        if (rejected || lockedMidSync || failure is LockedException) break
                    }
                    if (notify) announce(events)
                    runCatching { reminders.replan() }
                    widgets.forEach { runCatching { it.refresh() } }
                } catch (e: CancellationException) {
                    // Stopped halfway (network gone, time limit): the pages read so far are stored, so the next sync won't
                    // see their changes again. Not after a logout, which closes the session.
                    if (notify) announceStopped(events)
                    throw e
                } finally {
                    _status.value = finished(_status.value, attempted, errors, rejected)
                }
                // This run only: [status] keeps errors of pages not attempted now, which must not decide a retry.
                SyncStatus(false, _status.value.lastFinished, errors.toMap(), rejected)
            }

        private suspend fun announceStopped(events: MutableList<ChangeEvent>) {
            if (session.current() != null) withContext(NonCancellable) { announce(events) }
        }

        /** Notifies about [events] once: the list is emptied. */
        private suspend fun announce(events: MutableList<ChangeEvent>) {
            val current = settings.settings.first()
            val wanted = events.filter { ChangeDetector.wanted(it, current.notify) }
            events.clear()
            if (wanted.isNotEmpty() && current.notifications) notifier.notify(wanted)
        }

        /**
         * Errors of pages this run didn't touch stay; a run that touched nothing (all throttled) changes nothing,
         * instead of looking like a success that clears them.
         */
        private fun finished(
            previous: SyncStatus,
            attempted: Set<SyncTarget>,
            errors: Map<SyncTarget, String>,
            rejected: Boolean,
        ): SyncStatus =
            if (attempted.isEmpty()) {
                previous.copy(running = false)
            } else {
                SyncStatus(false, Instant.now(), (previous.errors - attempted) + errors, rejected)
            }

        /** What syncing [target] does: for exams also the midterm results the Exams tab shows with them. */
        private fun steps(target: SyncTarget): List<suspend () -> List<ChangeEvent>> =
            if (target == SyncTarget.EXAMS) {
                listOf({ syncOne(target) }, ::syncMidterms)
            } else {
                listOf({ syncOne(target) })
            }

        private suspend fun syncMidterms(): List<ChangeEvent> =
            portal.syncMidterms()?.let { ChangeDetector.midterms(it.old, it.new) }.orEmpty()

        private suspend fun syncOne(target: SyncTarget): List<ChangeEvent> =
            when (target) {
                SyncTarget.CMS -> {
                    cms.syncHome().let { ChangeDetector.cms(it.old, it.new) }
                }

                SyncTarget.GRADES -> {
                    portal.syncGrades().let { ChangeDetector.grades(it.old, it.new) }
                }

                SyncTarget.EXAMS -> {
                    portal.syncExams().let { ChangeDetector.exams(it.old, it.new) }
                }

                SyncTarget.ATTENDANCE -> {
                    portal.syncAttendance().let { ChangeDetector.attendance(it.old, it.new) }
                }

                SyncTarget.NOTIFICATIONS -> {
                    portal.syncNotifications().let {
                        ChangeDetector.notifications(
                            it.old,
                            it.new,
                        )
                    }
                }

                SyncTarget.SCHEDULE -> {
                    portal.syncSchedule().let { emptyList() }
                }

                SyncTarget.TRANSCRIPT -> {
                    portal.syncTranscript().let { emptyList() }
                }

                SyncTarget.FINANCIALS -> {
                    portal.syncFinancials().let { ChangeDetector.financials(it.old, it.new) }
                }

                SyncTarget.EVALUATE -> {
                    portal.syncEvaluations().let { emptyList() }
                }
            }

        private fun describe(e: Exception): String =
            when (e) {
                is CredentialsRejectedException -> "GIU rejected your credentials. Log out and sign in again."
                is SectionNotFoundException -> "Not found in the portal menu"
                is NtlmException -> "Sign-in refused for safety: ${e.message}"
                is BlockedRequestException -> "Blocked: ${e.message}"
                is SignedOutException -> "GIU signed the app out. Try again."
                is ParseException -> "The page looked different than expected"
                is LockedException -> "Locked"
                is HttpStatusException -> if (transient(e)) "Network: ${e.message}" else "Server: ${e.message}"
                is ResponseTooLargeException -> "Page too large"
                is IOException -> describeConnection(e)
                else -> "Error: ${e::class.java.simpleName}"
            }

        private fun describeConnection(e: IOException): String =
            when (e.certificateProblem()) {
                CertificateProblem.UNTRUSTED -> "Certificate didn't match the pins: possible interception"
                CertificateProblem.DATE -> "GIU's certificate isn't valid today. Check this phone's date and time."
                null -> "Network: ${e.message ?: e::class.java.simpleName}"
            }

        companion object {
            private const val INITIAL_BACKOFF_MS = 2_000L
            private const val HTTP_SERVER_ERROR = 500

            /** Request timeout and too many requests: the only 4xx answers worth asking again. */
            private val RETRIED_CLIENT_ERRORS = setOf(408, 429)

            /**
             * Runs [steps] in order, each retried on its own, adding what each found to [events] at once. A step has
             * stored its page by then: run again, or dropped because a later one failed, its changes would be lost.
             */
            internal suspend fun runSteps(
                steps: List<suspend () -> List<ChangeEvent>>,
                events: MutableList<ChangeEvent>,
            ) = steps.forEach { events += withRetry(it) }

            /** Exponential backoff (2 s, 4 s) for transient network errors only; refusals and auth errors aren't retried. */
            private suspend fun <T> withRetry(block: suspend () -> T): T {
                var wait = INITIAL_BACKOFF_MS
                repeat(2) {
                    try {
                        return block()
                    } catch (e: IOException) {
                        if (!transient(e)) throw e
                        delay(wait)
                        wait *= 2
                    }
                }
                return block()
            }

            fun targetFor(section: PortalSection): SyncTarget = SyncTarget.valueOf(section.name)

            /** Worth retrying: the same request may work seconds later. Of error statuses, only 5xx, 408 and 429. */
            internal fun transient(e: IOException): Boolean =
                when (e) {
                    is HttpStatusException -> {
                        e.code >= HTTP_SERVER_ERROR || e.code in RETRIED_CLIENT_ERRORS
                    }

                    is CredentialsRejectedException, is SectionNotFoundException, is NtlmException,
                    is BlockedRequestException, is ResponseTooLargeException,
                    -> {
                        false
                    }

                    else -> {
                        e.certificateProblem() == null
                    }
                }
        }
    }
