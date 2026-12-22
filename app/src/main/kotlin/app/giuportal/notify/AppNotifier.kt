package app.giuportal.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.giuportal.MainActivity
import app.giuportal.R
import app.giuportal.core.data.reminders.PlannedReminder
import app.giuportal.core.data.reminders.ReminderKind
import app.giuportal.core.data.reminders.ReminderNotifier
import app.giuportal.core.data.sync.ChangeEvent
import app.giuportal.core.data.sync.Notifier
import app.giuportal.core.data.update.ReleaseInfo
import app.giuportal.core.data.update.UpdateNotifier
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Change notifications. Private on the lock screen (a generic public version is shown instead), and the text names
 * only what changed, never a grade value. The tap intent is immutable and explicit.
 */
@Singleton
class AppNotifier
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : Notifier,
        ReminderNotifier,
        UpdateNotifier {
        fun createChannels() {
            val channels =
                listOf(
                    channel(CHANNEL, "Portal updates", "New grades, exams, payments, announcements and course content"),
                    channel(CHANNEL_CLASSES, "Class reminders", "Before each class, if you turn class reminders on"),
                    channel(CHANNEL_EXAMS, "Exam reminders", "Before each exam, if you turn exam reminders on"),
                    channel(CHANNEL_APP_UPDATES, "App updates", "When a new version of GIU Portal is published"),
                )
            context.getSystemService(NotificationManager::class.java).createNotificationChannels(channels)
        }

        private fun channel(
            id: String,
            name: String,
            text: String,
        ) = NotificationChannel(id, name, NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = text
            lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
        }

        /** One notification per reminder; the lock screen shows only "Class reminder" / "Exam reminder". */
        override fun remind(reminders: List<PlannedReminder>) {
            if (!permitted()) return
            reminders.forEach { r ->
                val channel = if (r.kind == ReminderKind.CLASS) CHANNEL_CLASSES else CHANNEL_EXAMS
                val label = if (r.kind == ReminderKind.CLASS) "Class reminder" else "Exam reminder"
                val public =
                    NotificationCompat
                        .Builder(context, channel)
                        .setSmallIcon(R.drawable.ic_notification)
                        .setContentTitle(label)
                        .build()
                val notification =
                    NotificationCompat
                        .Builder(context, channel)
                        .setSmallIcon(R.drawable.ic_notification)
                        .setContentTitle(r.title)
                        .setContentText(r.text.ifBlank { null })
                        .setCategory(NotificationCompat.CATEGORY_REMINDER)
                        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                        .setPublicVersion(public)
                        .setContentIntent(tapIntent())
                        .setAutoCancel(true)
                        .build()
                try {
                    NotificationManagerCompat.from(context).notify(TAG_REMINDER, r.id, notification)
                } catch (_: SecurityException) {
                    // Permission revoked between the check and the call.
                }
            }
        }

        private fun permitted() =
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

        private fun tapIntent(): PendingIntent =
            PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        override fun notify(events: List<ChangeEvent>) {
            if (!permitted() || events.isEmpty()) return
            val tap = tapIntent()
            val public =
                NotificationCompat
                    .Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle("GIU Portal")
                    .setContentText("New updates")
                    .build()
            // An alert still showing hasn't been opened yet: this one takes its place, so it carries its lines too.
            val unseen =
                context
                    .getSystemService(NotificationManager::class.java)
                    .activeNotifications
                    .firstOrNull { it.id == ID && it.tag == null }
                    ?.notification
                    ?.extras
            val alert =
                mergeAlerts(
                    events.map(::describe),
                    unseen?.getCharSequenceArray(NotificationCompat.EXTRA_TEXT_LINES).orEmpty().map { it.toString() },
                    unseen?.getInt(EXTRA_COUNT) ?: 0,
                )
            val lines = alert.lines
            val notification =
                NotificationCompat
                    .Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(if (alert.count == 1) lines.first() else "${alert.count} updates")
                    .addExtras(Bundle().apply { putInt(EXTRA_COUNT, alert.count) })
                    .setContentText(lines.joinToString(" · "))
                    .setStyle(NotificationCompat.InboxStyle().also { s -> lines.forEach(s::addLine) })
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setPublicVersion(public)
                    .setContentIntent(tap)
                    .setAutoCancel(true)
                    .build()
            try {
                NotificationManagerCompat.from(context).notify(ID, notification)
            } catch (_: SecurityException) {
                // Permission revoked between the check and the call.
            }
        }

        /** One per new version (the updater remembers which it notified). Tapping opens the app's update prompt. */
        override fun updateAvailable(release: ReleaseInfo) {
            if (!permitted()) return
            val notification =
                NotificationCompat
                    .Builder(context, CHANNEL_APP_UPDATES)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle("GIU Portal ${release.version} is available")
                    .setContentText("Tap to see what's new and update.")
                    .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                    .setContentIntent(tapIntent())
                    .setAutoCancel(true)
                    .build()
            try {
                NotificationManagerCompat.from(context).notify(ID_APP_UPDATE, notification)
            } catch (_: SecurityException) {
                // Permission revoked between the check and the call.
            }
        }

        private fun describe(e: ChangeEvent): String =
            when (e) {
                is ChangeEvent.NewGrade -> "New grade posted: ${e.course}"
                is ChangeEvent.NewExam -> "Exam scheduled: ${e.course}"
                is ChangeEvent.NewNotification -> "Announcement: ${e.title.take(60)}"
                is ChangeEvent.AttendanceWarning -> "Attendance ${e.level}: ${e.course}"
                is ChangeEvent.NewCourseContent -> "${e.count} new item(s) in ${e.course}"
                is ChangeEvent.NewPayment -> "New payment item: ${e.description.take(60)}"
            }

        private companion object {
            const val CHANNEL = "updates"
            const val CHANNEL_CLASSES = "class_reminders"
            const val CHANNEL_EXAMS = "exam_reminders"
            const val CHANNEL_APP_UPDATES = "app_updates"
            const val ID_APP_UPDATE = 2
            const val TAG_REMINDER = "reminder"
            const val ID = 1
            const val EXTRA_COUNT = "app.giuportal.updates"
        }
    }

private const val MAX_LINES = 6

/** What an update alert shows: the newest [lines], and how many updates there are in all. */
internal data class Alert(
    val lines: List<String>,
    val count: Int,
)

/** New updates on top of those in an alert that is still showing ([unseenCount] may be more than its lines). */
internal fun mergeAlerts(
    new: List<String>,
    unseen: List<String>,
    unseenCount: Int,
) = Alert((new + unseen).take(MAX_LINES), new.size + maxOf(unseenCount, unseen.size))
