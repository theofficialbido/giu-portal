package app.giuportal.core.data.update

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** The automatic update check. Silent: a failure waits for the next run, it never shows or retries. */
@HiltWorker
class UpdateCheckWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val updates: UpdateRepository,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            try {
                updates.backgroundCheck()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Silent by design; the next run tries again.
            }
            return Result.success()
        }
    }

@Singleton
class UpdateScheduler
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        /**
         * Runs twice a day when there is a connection; [UpdateRepository.backgroundCheck] itself asks GitHub at most
         * once in 24 hours. (A 24-hour period plus WorkManager's drift could otherwise stretch to two days.)
         */
        fun apply(enabled: Boolean) {
            val work = WorkManager.getInstance(context)
            if (!enabled) {
                work.cancelUniqueWork(NAME)
                return
            }
            val request =
                PeriodicWorkRequestBuilder<UpdateCheckWorker>(PERIOD_HOURS, TimeUnit.HOURS)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build()
            work.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        private companion object {
            const val NAME = "giu-update-check"
            const val PERIOD_HOURS = 12L
        }
    }
