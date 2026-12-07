package app.giuportal.core.data.widget

import android.content.Context
import app.giuportal.core.data.writeBytesAtomically
import app.giuportal.core.security.AesGcm
import app.giuportal.core.security.KeyAliases
import app.giuportal.core.security.KeystoreKeys
import app.giuportal.model.DisplaySlot
import app.giuportal.model.LocalDateSerializer
import app.giuportal.model.SlotTimings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class WidgetSlot(
    val day: DayOfWeek,
    val slot: Int,
    val title: String,
    val subtitle: String,
    /**
     * For an every-other-week cell, a date in a week when it happens. The snapshot is written once but drawn in later
     * weeks, so whether the cell applies is decided when the widget draws, not when this is written.
     */
    @Serializable(LocalDateSerializer::class) val biweeklyFrom: LocalDate? = null,
)

/** Only the week's schedule: the widget never sees grades, attendance or money. */
@Serializable
data class WidgetSnapshot(
    val slots: List<WidgetSlot>,
    val timings: SlotTimings,
)

/**
 * The widget renders while the app is locked, so it can't read the vault-keyed database. It reads this small snapshot
 * instead, encrypted with its own Keystore key (no user auth). Written only while the user has the widget enabled.
 */
@Singleton
class WidgetStore
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val keys: KeystoreKeys,
    ) {
        private val file get() = File(context.noBackupFilesDir, "widget.enc")
        private val aad = "giu.widget.v1".encodeToByteArray()

        fun write(
            slots: List<DisplaySlot>,
            timings: SlotTimings,
        ) {
            val snapshot =
                WidgetSnapshot(
                    slots.map { WidgetSlot(it.day, it.slot, it.title, it.subtitle, it.biweeklyFrom) },
                    timings,
                )
            val plain = Json.encodeToString(WidgetSnapshot.serializer(), snapshot).encodeToByteArray()
            file.writeBytesAtomically(AesGcm.encrypt(keys.getOrCreate(KeyAliases.WIDGET), plain, aad))
            plain.fill(0)
        }

        fun read(): WidgetSnapshot? =
            runCatching {
                if (!file.exists()) return null
                val plain = AesGcm.decrypt(keys.getOrCreate(KeyAliases.WIDGET), file.readBytes(), aad)
                Json.decodeFromString(WidgetSnapshot.serializer(), plain.decodeToString()).also { plain.fill(0) }
            }.getOrNull()

        fun clear() {
            file.delete()
            keys.delete(KeyAliases.WIDGET)
        }
    }
