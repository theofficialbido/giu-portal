package app.giuportal.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import app.giuportal.core.data.schedule.ScheduleRepository
import app.giuportal.core.data.session.Session
import app.giuportal.core.data.settings.SettingsRepository
import app.giuportal.core.data.sync.WidgetRefresher
import app.giuportal.core.data.widget.WidgetSlot
import app.giuportal.core.data.widget.WidgetSnapshot
import app.giuportal.core.data.widget.WidgetStore
import app.giuportal.core.data.wipe.WipeHook
import app.giuportal.model.ScheduleMath
import app.giuportal.model.SlotTime
import app.giuportal.model.theme.Themes
import dagger.Module
import dagger.Provides
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.flow.first
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun widgetStore(): WidgetStore

    fun settings(): SettingsRepository
}

private val TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

/**
 * Widget tokens as (light, dark): a dark card in both, with the colour theme's accent (marigold by default).
 * Glance cannot read GiuTheme, so these mirror the widget rows of docs/design.md; update both together. The accent
 * comes from the saved theme through [Themes.widgetAccent], which keeps it at 4.5:1 on the card.
 */
private object BoardColors {
    val board = ColorProvider(day = Color(0xFF18181B), night = Color(0xFF121212))
    val onBoard = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFFFFFFFF))
    val onBoardMuted = ColorProvider(day = Color(0xFFA1A1AA), night = Color(0xFFA1A1AA))
}

/** The accent of the theme saved in Settings, Appearance, as the widget draws it; Marigold if settings can't be read. */
private suspend fun widgetAccent(
    context: Context,
    settings: SettingsRepository,
): Int =
    runCatching {
        val s = settings.settings.first()
        val spec =
            if (s.wallpaperColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Themes.wallpaper(context.getColor(android.R.color.system_accent1_200))
            } else {
                Themes.resolve(s.themePreset, s.themeAccent)
            }
        Themes.widgetAccent(spec)
    }.getOrDefault(Themes.widgetAccent(Themes.MARIGOLD))

private data class NextEntry(
    val label: String,
    val slotNumber: Int,
    val title: String,
    val place: String,
    val range: String,
)

/**
 * The slot running now or next today, from the encrypted schedule snapshot; after the last one it says there are no
 * more classes today (it does not look ahead to tomorrow). Never grades or money.
 */
class NextSlotWidget : GlanceAppWidget() {
    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        val entry = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val store = entry.widgetStore()
        val accent = widgetAccent(context, entry.settings())
        val snapshot = store.read()
        // Placed, but switched off in the app since (logging out does that): opening the app wouldn't fill it.
        val settings = entry.settings()
        val enabled = runCatching { settings.settings.first().widget }.getOrDefault(true)
        if (snapshot != null) {
            val now = LocalDateTime.now()
            redrawAt(context, nextChange(todaySlots(snapshot, now), now))
        }
        provideContent { Content(context, snapshot, accent, enabled) }
    }

    /**
     * Redraws when what it says stops being true, instead of up to 30 minutes later (updatePeriodMillis). Not a wake-up
     * alarm: with the screen off nobody is looking.
     */
    private fun redrawAt(
        context: Context,
        time: LocalDateTime,
    ) {
        val intent = Intent(context, NextSlotWidgetReceiver::class.java).setAction(NextSlotWidgetReceiver.ACTION_REDRAW)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        context.getSystemService(AlarmManager::class.java).setWindow(
            AlarmManager.RTC,
            time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
            REDRAW_WINDOW_MS,
            PendingIntent.getBroadcast(context, 0, intent, flags),
        )
    }

    @Composable
    private fun Content(
        context: Context,
        snapshot: WidgetSnapshot?,
        accentArgb: Int,
        enabled: Boolean,
    ) {
        val accent = Color(accentArgb).let { ColorProvider(day = it, night = it) }
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val base =
            GlanceModifier
                .fillMaxSize()
                .background(BoardColors.board)
                .cornerRadius(20.dp)
                .padding(14.dp)
        Column(if (launch != null) base.clickable(actionStartActivity(launch)) else base) {
            val next = snapshot?.let { next(it) }
            if (next == null) {
                Text(
                    if (snapshot == null) "No schedule yet" else "No more classes today",
                    style = TextStyle(color = BoardColors.onBoard, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                )
                Text(
                    when {
                        snapshot != null -> "Enjoy the break"
                        enabled -> "Open the app to sync"
                        else -> "Turn the widget on in the app's settings"
                    },
                    style = TextStyle(color = BoardColors.onBoardMuted, fontSize = 12.sp),
                )
            } else {
                Text(
                    next.label,
                    style = TextStyle(color = accent, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                )
                Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${next.slotNumber}",
                        style = TextStyle(color = accent, fontSize = 44.sp, fontWeight = FontWeight.Bold),
                    )
                    Spacer(GlanceModifier.width(12.dp))
                    Column {
                        Text(
                            next.title,
                            style =
                                TextStyle(
                                    color = BoardColors.onBoard,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                            maxLines = 2,
                        )
                        Text(
                            next.range,
                            style = TextStyle(color = BoardColors.onBoardMuted, fontSize = 12.sp),
                            maxLines = 1,
                        )
                        if (next.place.isNotBlank()) {
                            Text(
                                next.place,
                                style = TextStyle(color = BoardColors.onBoardMuted, fontSize = 12.sp),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }

    /** The slot running now or next today. */
    private fun next(snapshot: WidgetSnapshot): NextEntry? {
        val now = LocalDateTime.now()
        val (slot, time) = todaySlots(snapshot, now).firstOrNull { it.second.end > now.toLocalTime() } ?: return null
        val running = now.toLocalTime() >= time.start
        return NextEntry(
            label = if (running) "Now, until " + time.end.format(TIME) else "Next, " + time.start.format(TIME),
            slotNumber = slot.slot,
            title = slot.title,
            place = slot.subtitle.replace(" · ", ", "),
            range = time.start.format(TIME) + "–" + time.end.format(TIME),
        )
    }
}

/** The classes on [now]'s day with their times, in order. */
private fun todaySlots(
    snapshot: WidgetSnapshot,
    now: LocalDateTime,
): List<Pair<WidgetSlot, SlotTime>> =
    snapshot.slots
        .filter { it.day == now.dayOfWeek }
        // The snapshot may be from an earlier week: an every-other-week cell counts only in its weeks.
        .filter { s -> s.biweeklyFrom?.let { ScheduleMath.onWeek(it, now.toLocalDate()) } ?: true }
        .mapNotNull { s ->
            snapshot.timings.slots
                .getOrNull(s.slot - 1)
                ?.let { s to it }
        }.sortedBy { it.second.start }

/** When the next of [slots] starts or ends, or midnight after the last. */
private fun nextChange(
    slots: List<Pair<WidgetSlot, SlotTime>>,
    now: LocalDateTime,
): LocalDateTime =
    slots
        .flatMap { (_, time) -> listOf(time.start, time.end) }
        .filter { it > now.toLocalTime() }
        .minOrNull()
        ?.atDate(now.toLocalDate())
        ?: now.toLocalDate().plusDays(1).atStartOfDay()

/** The shortest window Android allows. */
private const val REDRAW_WINDOW_MS = 10 * 60_000L

class NextSlotWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NextSlotWidget()

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != ACTION_REDRAW) return super.onReceive(context, intent)
        val ids = AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, javaClass))
        if (ids.isEmpty()) return // removed since: let the alarms end
        val update =
            Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
        super.onReceive(context, update)
    }

    internal companion object {
        const val ACTION_REDRAW = "app.giuportal.action.WIDGET_REDRAW"
    }
}

@Module
@InstallIn(SingletonComponent::class)
object WidgetModule {
    /** After each sync (and when the setting changes): rewrite the snapshot if enabled, then redraw. */
    @Provides
    @IntoSet
    fun refresher(
        @ApplicationContext context: Context,
        store: WidgetStore,
        schedule: ScheduleRepository,
        settings: SettingsRepository,
        session: Session,
    ): WidgetRefresher =
        WidgetRefresher {
            val s = settings.settings.first()
            // Only with the vault open; a locked app must not overwrite the snapshot with an empty schedule.
            if (s.widget && session.database() == null) return@WidgetRefresher
            // The demo's invented timetable never reaches the home screen.
            if (session.demo.value) return@WidgetRefresher
            if (s.widget) store.write(schedule.displayAll().first(), s.slotTimings) else store.clear()
            if (GlanceAppWidgetManager(context).getGlanceIds(NextSlotWidget::class.java).isNotEmpty()) {
                NextSlotWidget().updateAll(context)
            }
        }

    @Provides
    @IntoSet
    fun wipe(
        @ApplicationContext context: Context,
        store: WidgetStore,
    ): WipeHook =
        WipeHook {
            store.clear()
            runCatching { NextSlotWidget().updateAll(context) }
        }
}
