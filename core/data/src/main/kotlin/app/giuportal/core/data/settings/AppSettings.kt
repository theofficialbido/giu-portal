package app.giuportal.core.data.settings

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.Serializer
import app.giuportal.core.data.update.ReleaseInfo
import app.giuportal.core.security.AesGcm
import app.giuportal.core.security.isVaultLost
import app.giuportal.model.SlotTimings
import app.giuportal.model.theme.Themes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream
import java.security.GeneralSecurityException
import javax.crypto.SecretKey
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Serializable
enum class ScheduleView { DAY, WEEK }

@Serializable
data class AppSettings(
    /**
     * Appearance section (Settings, Appearance; older settings files lack these and get the defaults).
     * Colour theme id from [Themes]: "marigold" is GIU's original look; "custom" uses [themeAccent].
     */
    val themePreset: String = Themes.DEFAULT,
    /** The Custom theme's accent, 0xAARRGGBB. */
    val themeAccent: Int = Themes.DEFAULT_CUSTOM_ACCENT,
    /** Android 12 and later: take the accent from the wallpaper (still with GIU's glass and contrast rules). */
    val wallpaperColors: Boolean = false,
    // ---- everything else ----
    val appLock: Boolean = false,
    /** How long the app may sit in the background before it locks again. */
    val lockGraceSeconds: Int = 30,
    /** Off by default: unattended sync needs a credential key that doesn't require authentication. */
    val backgroundSync: Boolean = false,
    val syncIntervalHours: Int = 3,
    val notifications: Boolean = true,
    val widget: Boolean = false,
    /** Webmail opens in Custom Tabs; the app never sees mail credentials. */
    val mailUrl: String = "https://outlook.office.com/mail/",
    val slotTimings: SlotTimings = SlotTimings.Default,
    /** True until the user sets custom timings (Settings, Slot timings): until then each sync adopts the portal's. */
    val slotTimingsAuto: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Which layout the Schedule tab opens in: one day at a time, or the whole week grid. */
    val scheduleView: ScheduleView = ScheduleView.DAY,
    /** The timings the portal itself lists (last sync), so custom timings can be reset to them. */
    val portalSlotTimings: SlotTimings? = null,
    /** Off hides sync and download errors; sign-in, lock and security problems always show. */
    val showErrors: Boolean = true,
    /** What Home greets you with; empty means no name. */
    val nickname: String = "",
    /** Highest What's New version the user has seen. */
    val whatsNewSeen: Int = 0,
    val scheduleGuideSeen: Boolean = false,
    /** The user's own order of their courses on the Courses tab (keys, first = top); new courses go last. */
    val courseOrder: List<String> = emptyList(),
    /** Portal notification ids marked read here (local only; the portal has no read flag). Oldest first, capped. */
    val readNotifications: List<String> = emptyList(),
    /** Portal notification ids hidden from the list here (local only; nothing is deleted on the portal). */
    val hiddenNotifications: List<String> = emptyList(),
    val notify: NotificationPrefs = NotificationPrefs(),
    val updates: UpdatePrefs = UpdatePrefs(),
)

/**
 * What replaces settings that can't be read any more. Whether the app lock was on is lost with them, so with an account
 * on the phone it comes back on: defaults would open the app to anyone. The user can turn it off again after unlocking.
 * Not on a phone that can't unlock it ([canAuthenticate]), where the only way in would be to erase everything.
 */
internal fun replacementSettings(
    signedIn: Boolean,
    canAuthenticate: Boolean,
) = AppSettings(appLock = signedIn && canAuthenticate)

/** Settings, Updates: checks for new releases on GitHub (see [app.giuportal.core.data.update.UpdateRepository]). */
@Serializable
data class UpdatePrefs(
    /** At most once a day, in the background, when there is a connection. */
    val autoCheck: Boolean = true,
    /** When the last check finished (successfully), epoch millis; 0 = never. */
    val lastChecked: Long = 0,
    /** The newest release found by the last check, if it was newer than this app. */
    val available: ReleaseInfo? = null,
    /** "Skip this version": no prompt or notification for it (a later version still shows). */
    val skippedVersion: String = "",
    /** The version a notification was last posted for, so each version notifies once. */
    val notifiedVersion: String = "",
)

/**
 * What [AppSettings.notifications] covers. Change alerts come from background sync; reminders are scheduled on the
 * phone from the cached timetable and exams, and are off by default (see [app.giuportal.core.data.reminders]).
 */
@Serializable
data class NotificationPrefs(
    val grades: Boolean = true,
    val exams: Boolean = true,
    val announcements: Boolean = true,
    val attendance: Boolean = true,
    val courseContent: Boolean = true,
    val financials: Boolean = true,
    val classReminders: Boolean = false,
    val lectures: Boolean = true,
    val tutorials: Boolean = true,
    val labs: Boolean = true,
    val otherClasses: Boolean = true,
    val classMinutesBefore: Int = 15,
    val examReminders: Boolean = false,
    val examDaysBefore: Int = 1,
)

/** DataStore<T> whose file is AES-GCM ciphertext under a Keystore key (instead of the deprecated EncryptedSharedPreferences). */
class EncryptedJsonSerializer<T>(
    private val serializer: KSerializer<T>,
    override val defaultValue: T,
    private val key: () -> SecretKey,
    private val aad: ByteArray,
) : Serializer<T> {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    override suspend fun readFrom(input: InputStream): T {
        val sealed = input.readBytes()
        if (sealed.isEmpty()) return defaultValue
        return try {
            val plain = decrypt(sealed)
            json.decodeFromString(serializer, plain.decodeToString()).also { plain.fill(0) }
        } catch (e: GeneralSecurityException) {
            throw CorruptionException("settings could not be decrypted", e)
        } catch (e: SerializationException) {
            throw CorruptionException("settings could not be decoded", e)
        }
    }

    /**
     * A failure that can pass (the Keystore is busy or timed out) gets [ATTEMPTS] tries, because reporting it makes
     * DataStore replace the settings for good.
     */
    private suspend fun decrypt(sealed: ByteArray): ByteArray {
        repeat(ATTEMPTS - 1) {
            try {
                return AesGcm.decrypt(key(), sealed, aad)
            } catch (e: GeneralSecurityException) {
                if (e.isVaultLost()) throw e
                delay(RETRY_DELAY_MS)
            }
        }
        return AesGcm.decrypt(key(), sealed, aad)
    }

    override suspend fun writeTo(
        t: T,
        output: OutputStream,
    ) {
        val plain = json.encodeToString(serializer, t).encodeToByteArray()
        output.write(AesGcm.encrypt(key(), plain, aad))
        plain.fill(0)
    }

    private companion object {
        const val ATTEMPTS = 3
        const val RETRY_DELAY_MS = 150L
    }
}

@Singleton
class SettingsRepository
    @Inject
    constructor(
        private val store: DataStore<AppSettings>,
    ) {
        /**
         * While the demo account is open, the settings in use: a copy in memory that the demo may change freely. It
         * never reaches the file, so leaving the demo (or the process dying) leaves the real settings as they were.
         */
        private val demo = MutableStateFlow<AppSettings?>(null)
        private val demoLock = Mutex()

        @OptIn(ExperimentalCoroutinesApi::class)
        val settings: Flow<AppSettings> =
            demo
                .flatMapLatest { overlay -> overlay?.let { flowOf(it) } ?: store.data }
                .map { s ->
                    val timings = s.slotTimings.capped()
                    if (timings === s.slotTimings) s else s.copy(slotTimings = timings)
                }

        suspend fun update(transform: (AppSettings) -> AppSettings) {
            val inDemo =
                demoLock.withLock {
                    val overlay = demo.value ?: return@withLock false
                    val next = transform(overlay)
                    demo.value = next
                    // Update preferences belong to the app, not the account: they are saved even from the demo.
                    if (next.updates != overlay.updates) store.updateData { it.copy(updates = next.updates) }
                    true
                }
            if (!inDemo) store.updateData(transform)
        }

        /** The demo starts from the current settings (theme and all) with [adjust] applied, all in memory. */
        suspend fun beginDemo(adjust: (AppSettings) -> AppSettings) =
            demoLock.withLock { demo.value = adjust(store.data.first()) }

        suspend fun endDemo() = demoLock.withLock { demo.value = null }
    }
