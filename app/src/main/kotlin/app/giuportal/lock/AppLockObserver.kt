package app.giuportal.lock

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import app.giuportal.core.data.session.Session
import app.giuportal.core.data.settings.AppSettings
import app.giuportal.core.data.settings.SettingsRepository
import app.giuportal.core.security.BiometricGate
import dagger.Lazy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Re-locks the app [AppSettings.lockGraceSeconds] after it leaves the foreground (process-wide, so switching between
 * this app's own screens doesn't count). Locking zeroes the secrets in memory, so it's scheduled; the return also checks
 * the elapsed time, because the schedule only advances while the phone is awake.
 */
@Singleton
class AppLockObserver
    @Inject
    constructor(
        // Lazy: this observer is built in Application.onCreate, and Session and the settings store bring Keystore and
        // file I/O with them. Session is only needed to lock; the settings are resolved on a background thread.
        private val session: Lazy<Session>,
        settings: Lazy<SettingsRepository>,
    ) : DefaultLifecycleObserver {
        private val handler = Handler(Looper.getMainLooper())
        private val lock = Runnable { session.get().lock() }

        @Volatile private var current = AppSettings()

        init {
            CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
                settings.get().settings.collect { current = it }
            }
        }

        /** When the app left the foreground, on the clock that keeps counting while the phone sleeps. */
        private var stoppedAt: Long? = null

        /** Stopped under a prompt, which may be the prompt's own screen or the user leaving: judged once it closes. */
        private var stoppedInPrompt = false

        private val afterPrompt =
            object : Runnable {
                override fun run() {
                    if (BiometricGate.inProgress) {
                        handler.postDelayed(this, PROMPT_RETURN_MILLIS)
                    } else {
                        handler.postDelayed(lock, promptGrace())
                    }
                }
            }

        /** At least long enough to come back from the prompt's screen, or a grace of 0 would undo a correct PIN. */
        private fun promptGrace() = maxOf(current.lockGraceSeconds * MILLIS_PER_SECOND, PROMPT_RETURN_MILLIS)

        override fun onStop(owner: LifecycleOwner) {
            if (!current.appLock) return
            if (BiometricGate.inProgress) {
                stoppedInPrompt = true
                handler.postDelayed(afterPrompt, PROMPT_RETURN_MILLIS)
                return
            }
            stoppedAt = SystemClock.elapsedRealtime()
            handler.postDelayed(lock, current.lockGraceSeconds * MILLIS_PER_SECOND)
        }

        override fun onStart(owner: LifecycleOwner) {
            handler.removeCallbacks(lock)
            handler.removeCallbacks(afterPrompt)
            val inPrompt = stoppedInPrompt
            stoppedInPrompt = false
            if (inPrompt && !BiometricGate.inProgress &&
                SystemClock.elapsedRealtime() - BiometricGate.endedAt >= promptGrace()
            ) {
                session.get().lock()
            }
            // The handler counts awake time only, so it may not have fired while the phone slept: check real time.
            val left = stoppedAt
            stoppedAt = null
            if (left != null && SystemClock.elapsedRealtime() - left >= current.lockGraceSeconds * MILLIS_PER_SECOND) {
                session.get().lock()
            }
        }
    }

private const val MILLIS_PER_SECOND = 1_000L
private const val PROMPT_RETURN_MILLIS = 5_000L
