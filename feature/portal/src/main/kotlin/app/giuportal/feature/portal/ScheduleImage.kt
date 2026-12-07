package app.giuportal.feature.portal

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import app.giuportal.core.ui.R
import app.giuportal.core.ui.SessionKind
import app.giuportal.core.ui.sessionKindOf
import app.giuportal.model.DisplaySlot
import app.giuportal.model.ScheduleMath
import app.giuportal.model.SlotTimings
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * Draws the week as a shareable picture: the app's dark palette, periods across, days down, each class on a faint
 * session-kind tint with kind-coloured text (as in the app's week grid). Only what the grid shows goes in:
 * course, room and the slot times; no staff, group or anything from other sections.
 */
internal object ScheduleImage {
    private const val WIDTH = 1600
    private const val MARGIN = 48f
    private const val HEADER = 150f
    private const val PERIOD_ROW = 96f
    private const val DAY_ROW = 150f
    private const val DAY_COL = 140f
    private const val FOOTER = 72f
    private const val GAP = 6f
    private const val RADIUS = 14f
    private const val PAD = 12f
    private const val TITLE_SIZE = 64f
    private const val SUB_SIZE = 30f
    private const val HEAD_SIZE = 34f
    private const val SMALL_SIZE = 22f
    private const val CELL_TITLE = 28f
    private const val CELL_TEXT = 22f
    private const val TITLE_LINES = 2

    // the app's dark palette (this draws to a bitmap, outside the theme).
    private val BACKGROUND = 0xFF09090B.toInt()
    private val SURFACE = 0xFF121212.toInt()
    private val HIGH = 0xFF27272A.toInt()
    private val INK = 0xFFFFFFFF.toInt()
    private val MUTED = 0xFFA1A1AA.toInt()
    private val LECTURE = 0xFFF6B520.toInt()
    private val TUTORIAL = 0xFF3B82F6.toInt()
    private val LAB = 0xFF10B981.toInt()
    private val QUIZ = 0xFFA78BFA.toInt()
    private val OTHER = 0xFFA1A1AA.toInt()
    private const val TINT = 0x29000000
    private const val RGB_MASK = 0x00FFFFFF

    private val CLOCK = DateTimeFormatter.ofPattern("h:mm", Locale.ENGLISH)
    private val RANGE_DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

    fun render(
        context: Context,
        slots: List<DisplaySlot>,
        timings: SlotTimings,
        today: LocalDate,
    ): Bitmap {
        val barlow = ResourcesCompat.getFont(context, R.font.poppins_semibold) ?: Typeface.DEFAULT_BOLD
        val body = ResourcesCompat.getFont(context, R.font.poppins_regular) ?: Typeface.DEFAULT
        val bodyBold = ResourcesCompat.getFont(context, R.font.poppins_bold) ?: Typeface.DEFAULT_BOLD

        val periods = maxOf(timings.slots.size, slots.maxOfOrNull { it.slot } ?: 0).coerceAtLeast(1)
        val days = ScheduleMath.WEEK + slots.map { it.day }.distinct().filter { it !in ScheduleMath.WEEK }
        val height = (MARGIN * 2 + HEADER + PERIOD_ROW + days.size * DAY_ROW + FOOTER).toInt()
        val bitmap = createBitmap(WIDTH, height)
        val canvas = Canvas(bitmap)
        canvas.drawColor(BACKGROUND)

        val start = ScheduleMath.weekStart(today)
        val end = start.plusDays(DAYS_SHOWN)
        text(canvas, "My week", MARGIN, MARGIN + TITLE_SIZE, TITLE_SIZE, INK, barlow)
        text(
            canvas,
            "${start.format(RANGE_DAY)} – ${end.format(RANGE_DAY)} ${end.year}",
            MARGIN,
            MARGIN + TITLE_SIZE + SUB_SIZE + GAP * 2,
            SUB_SIZE,
            MUTED,
            body,
        )

        val gridTop = MARGIN + HEADER
        val cellW = (WIDTH - MARGIN * 2 - DAY_COL - GAP * periods) / periods
        for (p in 1..periods) {
            val left = MARGIN + DAY_COL + GAP + (p - 1) * (cellW + GAP)
            val rect = RectF(left, gridTop, left + cellW, gridTop + PERIOD_ROW - GAP)
            fill(canvas, rect, HIGH)
            val time = timings.slots.getOrNull(p - 1)
            centered(canvas, p.toString(), rect.centerX(), rect.top + HEAD_SIZE + PAD / 2, HEAD_SIZE, INK, barlow)
            if (time != null) {
                val range = "${time.start.format(CLOCK)}–${time.end.format(CLOCK)}"
                centered(canvas, range, rect.centerX(), rect.bottom - PAD, SMALL_SIZE, MUTED, barlow)
            }
        }

        val byCell = slots.groupBy { it.day to it.slot }
        days.forEachIndexed { row, day ->
            val top = gridTop + PERIOD_ROW + row * DAY_ROW
            val dayRect = RectF(MARGIN, top, MARGIN + DAY_COL, top + DAY_ROW - GAP)
            fill(canvas, dayRect, SURFACE)
            centered(canvas, day.short(), dayRect.centerX(), dayRect.centerY() + HEAD_SIZE / 3, HEAD_SIZE, INK, barlow)
            for (p in 1..periods) {
                val left = MARGIN + DAY_COL + GAP + (p - 1) * (cellW + GAP)
                val rect = RectF(left, top, left + cellW, top + DAY_ROW - GAP)
                val here = byCell[day to p].orEmpty()
                val first = here.firstOrNull()
                if (first == null) {
                    fill(canvas, rect, SURFACE)
                    continue
                }
                val kind = kindColor(first)
                fill(canvas, rect, SURFACE)
                fill(canvas, rect, (kind and RGB_MASK) or TINT)
                val titleLayout = layout(first.cellLabel(), cellW - PAD * 2, CELL_TITLE, kind, bodyBold, TITLE_LINES)
                canvas.withTranslation(rect.left + PAD, rect.top + PAD) { titleLayout.draw(this) }
                val room = first.location + if (here.size > 1) " +${here.size - 1}" else ""
                if (room.isNotBlank()) {
                    val roomLayout = layout(room, cellW - PAD * 2, CELL_TEXT, kind, body, 1)
                    val roomTop = rect.bottom - PAD - roomLayout.height
                    canvas.withTranslation(rect.left + PAD, roomTop) { roomLayout.draw(this) }
                }
            }
        }

        text(canvas, "Made with GIU Portal", MARGIN, height - MARGIN, SMALL_SIZE, MUTED, body)
        return bitmap
    }

    private const val DAYS_SHOWN = 5L

    private fun kindColor(slot: DisplaySlot): Int =
        when (sessionKindOf(slot.type.name)) {
            SessionKind.Lecture -> LECTURE
            SessionKind.Tutorial -> TUTORIAL
            SessionKind.Lab -> LAB
            SessionKind.Quiz -> QUIZ
            SessionKind.Other -> OTHER
        }

    private fun DayOfWeek.short() = getDisplayName(TextStyle.SHORT, Locale.ENGLISH)

    private fun fill(
        canvas: Canvas,
        rect: RectF,
        color: Int,
    ) {
        canvas.drawRoundRect(rect, RADIUS, RADIUS, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
    }

    private fun paint(
        size: Float,
        color: Int,
        face: Typeface,
    ) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = face
    }

    private fun text(
        canvas: Canvas,
        value: String,
        x: Float,
        baseline: Float,
        size: Float,
        color: Int,
        face: Typeface,
    ) {
        canvas.drawText(value, x, baseline, paint(size, color, face))
    }

    private fun centered(
        canvas: Canvas,
        value: String,
        cx: Float,
        baseline: Float,
        size: Float,
        color: Int,
        face: Typeface,
    ) {
        canvas.drawText(value, cx, baseline, paint(size, color, face).apply { textAlign = Paint.Align.CENTER })
    }

    private fun layout(
        value: String,
        width: Float,
        size: Float,
        color: Int,
        face: Typeface,
        lines: Int,
    ): StaticLayout =
        StaticLayout.Builder
            .obtain(value, 0, value.length, paint(size, color, face), width.toInt().coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(lines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
}
