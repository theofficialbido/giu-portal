package app.giuportal.core.data.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.giuportal.core.data.portal.PortalRepository
import app.giuportal.core.data.schedule.ScheduleRepository
import app.giuportal.core.data.session.Session
import app.giuportal.core.data.settings.AppSettings
import app.giuportal.core.data.settings.SettingsRepository
import app.giuportal.core.data.writeBytesAtomically
import app.giuportal.core.security.AesGcm
import app.giuportal.core.security.KeyAliases
import app.giuportal.core.security.KeystoreKeys
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton

/** Posts reminder notifications. Implemented in :app (channels, icon, tap intent). */
fun interface ReminderNotifier {
    fun remind(reminders: List<PlannedReminder>)
}

/**
 * The planned reminders, encrypted with their own Keystore key (no user auth) so an alarm can read them while the
 * app is locked, like the widget snapshot. Holds only what the notifications will say (class or exam name, room,
 * time) for the next two weeks; written only while reminders are on and deleted when they're turned off.
 */
@Singleton
class ReminderStore
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val keys: KeystoreKeys,
    ) {
        private val file get() = File(context.noBackupFilesDir, "reminders.enc")
        private val aad = "giu.reminders.v1".encodeToByteArray()
        private val serializer = ListSerializer(PlannedReminder.serializer())

        fun write(plan: List<PlannedReminder>) {
            val plain = Json.encodeToString(serializer, plan).encodeToByteArray()
            file.writeBytesAtomically(AesGcm.encrypt(keys.getOrCreate(KeyAliases.REMINDERS), plain, aad))
            plain.fill(0)
        }

        fun read(): List<PlannedReminder> =
            runCatching {
                if (!file.exists()) return emptyList()
                val plain = AesGcm.decrypt(keys.getOrCreate(KeyAliases.REMINDERS), file.readBytes(), aad)
                Json.decodeFromString(serializer, plain.decodeToString()).also { plain.fill(0) }
            }.getOrDefault(emptyList())

        fun clear() {
            file.delete()
            keys.delete(KeyAliases.REMINDERS)
        }
    }

/**
 * Plans reminders while the vault is open and arms one alarm for the next one. Alarms are inexact
 * (`setAndAllowWhileIdle`: fires in Doze, may be a few minutes late) so no exact-alarm permission is needed.
 */
@Singleton
class Reminders
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val store: ReminderStore,
        private val schedule: ScheduleRepository,
        private val portal: PortalRepository,
        private val settings: SettingsRepository,
        private val session: Session,
        private val notifier: ReminderNotifier,
    ) {
        private val mutex = Mutex()

        // Guarded by [mutex]: true once a disabled plan has been deleted, until a plan is written again.
        private var cleared = false
        private val alarms get() = context.getSystemService(AlarmManager::class.java)

        /** Replans whenever the timetable, edits, exams or settings change while the vault is open. */
        @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
        fun start(scope: CoroutineScope) {
            scope.launch(Dispatchers.Default) {
                session.databaseFlow
                    .flatMapLatest { db ->
                        if (db == null) {
                            emptyFlow()
                        } else {
                            // Only the settings a plan depends on; theme, nickname etc. must not trigger a replan.
                            val planSettings =
                                settings.settings
                                    .map { Triple(it.notifications, it.notify, it.slotTimings) }
                                    .distinctUntilChanged()
                            // Only what a plan reads: a write elsewhere in the cache, or a refetch with the same content,
                            // must not replan (each replan encrypts and writes the plan again).
                            combine(schedule.data(), portal.exams(), planSettings) { data, exams, plan ->
                                Triple(data.slots to data.edits, exams?.value, plan)
                            }.distinctUntilChanged()
                                // A query on a database that just closed must not kill the collector (or, with no
                                // handler on the app scope, the process). Only this inner flow ends; the next
                                // database starts a fresh one.
                                .catch { Timber.w(it, "Reminder replanning paused") }
                        }
                    }.debounce(DEBOUNCE_MS)
                    .collect { runCatching { replan() } }
            }
        }

        /** Rebuilds the plan from the cache. With the vault closed it keeps the stored plan (it can't read the cache). */
        suspend fun replan() =
            mutex.withLock {
                val s = settings.settings.first()
                if (!s.wantsReminders()) {
                    // Once is enough: every cache write re-triggers this, and clearing is a Keystore call.
                    if (!cleared) {
                        store.clear()
                        cancel()
                        cleared = true
                    }
                    return@withLock
                }
                // The demo's invented classes and exams must never ring.
                if (session.database() == null || session.demo.value) return@withLock
                val plan =
                    ReminderPlanner.plan(
                        schedule.data().first(),
                        portal
                            .exams()
                            .first()
                            ?.value
                            .orEmpty(),
                        s.slotTimings,
                        s.notify,
                        LocalDateTime.now(),
                    )
                // The new plan starts from now and takes over the alarm: post what that alarm was still to post.
                remindOverdue(store.read(), s)
                store.write(plan)
                cleared = false
                armNext(plan)
            }

        /** Posts what is due, drops what is past, arms the next alarm. Called by the alarm. */
        suspend fun fire() =
            mutex.withLock {
                if (!settings.settings.first().wantsReminders()) return@withLock
                val now = System.currentTimeMillis()
                val plan = store.read()
                val due = plan.due(now + EARLY_MS, now)
                if (due.isNotEmpty()) notifier.remind(due)
                val rest = plan.filter { it.at > now + EARLY_MS }
                // Arm first: if saving fails (Keystore hiccup, disk full) the next reminder must still be scheduled.
                armNext(rest)
                runCatching { store.write(rest) }.onFailure { Timber.w(it, "Couldn't save the reminder plan") }
            }

        /** After a reboot or an app update (alarms don't survive either). */
        suspend fun rearm() =
            mutex.withLock {
                val s = settings.settings.first()
                if (!s.wantsReminders()) return@withLock
                val plan = store.read()
                armNext(plan)
                if (remindOverdue(plan, s)) {
                    val now = System.currentTimeMillis()
                    runCatching { store.write(plan.filter { it.at > now }) }
                        .onFailure { Timber.w(it, "Couldn't save the reminder plan") }
                }
            }

        /** Posts what came due in [plan] without its alarm having fired yet (they run late). True if anything was. */
        private fun remindOverdue(
            plan: List<PlannedReminder>,
            s: AppSettings,
        ): Boolean {
            val now = System.currentTimeMillis()
            val due =
                plan.due(now, now).filter {
                    if (it.kind == ReminderKind.CLASS) s.notify.classReminders else s.notify.examReminders
                }
            if (due.isNotEmpty()) notifier.remind(due)
            return due.isNotEmpty()
        }

        private fun armNext(plan: List<PlannedReminder>) {
            val next = plan.filter { it.at > System.currentTimeMillis() }.minByOrNull { it.at }
            if (next == null) {
                cancel()
            } else {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at, pendingIntent())
            }
        }

        fun cancel() {
            alarms.cancel(pendingIntent())
        }

        private fun pendingIntent(): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, ReminderReceiver::class.java).setAction(ACTION_FIRE),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        private fun AppSettings.wantsReminders() = notifications && (notify.classReminders || notify.examReminders)

        companion object {
            const val ACTION_FIRE = "app.giuportal.action.REMINDER"
            private const val DEBOUNCE_MS = 500L
            private const val EARLY_MS = 60_000L
        }
    }

/** A reminder more than 20 minutes late (phone was off) is dropped rather than posted. */
private const val STALE_MS = 20 * 60_000L

/** The reminders due by [until] that aren't too old at [now] to be worth posting. */
internal fun List<PlannedReminder>.due(
    until: Long,
    now: Long,
): List<PlannedReminder> = filter { it.at <= until && it.at > now - STALE_MS }

/** Not exported: receives its own alarm (explicit intent) and the system's boot / package-replaced broadcasts. */
@AndroidEntryPoint
class ReminderReceiver : BroadcastReceiver() {
    @Inject lateinit var reminders: Reminders

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    Reminders.ACTION_FIRE -> reminders.fire()
                    Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> reminders.rearm()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // An uncaught exception here would kill the app process from a background broadcast.
                Timber.w(e, "Reminder broadcast failed")
            } finally {
                pending.finish()
            }
        }
    }
}
