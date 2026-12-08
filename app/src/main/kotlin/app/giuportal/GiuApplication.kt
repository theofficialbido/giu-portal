package app.giuportal

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Configuration
import app.giuportal.core.data.reminders.Reminders
import app.giuportal.core.data.schedule.ReadyData
import app.giuportal.core.data.update.UpdateRepository
import app.giuportal.lock.AppLockObserver
import app.giuportal.notify.AppNotifier
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class GiuApplication :
    Application(),
    Configuration.Provider {
    @Inject lateinit var lockObserver: AppLockObserver

    @Inject lateinit var workerFactory: HiltWorkerFactory

    @Inject lateinit var notifier: AppNotifier

    // Lazy: building the planner pulls in the repositories and the HTTP client, which is too much for the main thread
    // before the first frame. It is created on [appScope] instead.
    @Inject lateinit var reminders: Lazy<Reminders>

    @Inject lateinit var readyData: Lazy<ReadyData>

    @Inject lateinit var updates: Lazy<UpdateRepository>

    /** Lives as long as the process; start-up work that needn't block the first frame runs here. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** WorkManager's default initializer is removed in the manifest so the sync worker can be injected. */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        DebugTools.install(this)
        appScope.launch {
            // Idempotent, and channels persist once created, so creating them off the main thread is safe.
            notifier.createChannels()
            readyData.get().start(appScope)
            reminders.get().start(appScope)
            // The daily update check (Settings, Updates); a failure here must not stop the rest of start-up.
            runCatching { updates.get().start() }
        }
        ProcessLifecycleOwner.get().lifecycle.addObserver(lockObserver)
    }
}
