package app.giuportal.core.data.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.giuportal.core.data.session.Session
import app.giuportal.core.data.settings.SettingsRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Opt-in background sync. Runs only with a device-protected vault (background sync on); it never unlocks the UI and
 * closes the vault again when done (unless the user has the app open).
 */
@HiltWorker
class SyncWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val session: Session,
        private val engine: SyncEngine,
        private val settings: SettingsRepository,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            if (!settings.settings.first().backgroundSync) return Result.success()
            if (!session.acquireBackground()) return Result.success()
            return try {
                val status = engine.sync(manual = false, notify = true)
                if (status.errors.values.any { it.startsWith("Network") } &&
                    runAttemptCount < 2
                ) {
                    Result.retry()
                } else {
                    Result.success()
                }
            } finally {
                session.releaseBackground()
            }
        }
    }

@Singleton
class SyncScheduler
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        /** No more often than every [hours] (1–24, default 3): polite to GIU's servers and to the battery. */
        fun schedule(hours: Int) {
            val request =
                PeriodicWorkRequestBuilder<SyncWorker>(hours.coerceIn(1, 24).toLong(), TimeUnit.HOURS)
                    .setConstraints(
                        Constraints
                            .Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .setRequiresBatteryNotLow(true)
                            .build(),
                    ).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                    .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        fun cancel() {
            WorkManager.getInstance(context).cancelUniqueWork(NAME)
        }

        private companion object {
            const val NAME = "giu-background-sync"
        }
    }
