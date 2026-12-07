package app.giuportal.core.data.settings

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.Serializer
import app.giuportal.core.security.AesGcm
import app.giuportal.model.SlotTimings
import app.giuportal.model.theme.Themes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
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
            val plain = AesGcm.decrypt(key(), sealed, aad)
            json.decodeFromString(serializer, plain.decodeToString()).also { plain.fill(0) }
        } catch (e: GeneralSecurityException) {
            throw CorruptionException("settings could not be decrypted", e)
        } catch (e: SerializationException) {
            throw CorruptionException("settings could not be decoded", e)
        }
    }

    override suspend fun writeTo(
        t: T,
        output: OutputStream,
    ) {
        val plain = json.encodeToString(serializer, t).encodeToByteArray()
        output.write(AesGcm.encrypt(key(), plain, aad))
        plain.fill(0)
    }
}

@Singleton
class SettingsRepository
    @Inject
    constructor(
        private val store: DataStore<AppSettings>,
    ) {
        val settings: Flow<AppSettings> =
            store.data.map { s ->
                val timings = s.slotTimings.capped()
                if (timings === s.slotTimings) s else s.copy(slotTimings = timings)
            }

        suspend fun update(transform: (AppSettings) -> AppSettings) {
            store.updateData(transform)
        }
    }
