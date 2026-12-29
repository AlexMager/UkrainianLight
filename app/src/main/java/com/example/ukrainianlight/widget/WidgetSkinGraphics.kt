package com.example.ukrainianlight.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.example.ukrainianlight.data.model.PowerState
import kotlin.math.cos
import kotlin.math.sin

/**
 * Лёгкий генератор растровых индикаторов (линейный 24ч таймлайн и мягкая дуга прогресса M3)
 * для виджетов скинов `SIGNAL_PRO` и `DYNAMIC_M3`.
 * Размеры битмапов строго ограничены, поэтому расход памяти составляет единицы килобайт.
 */
object WidgetSkinGraphics {

    fun renderTimelineBitmap(
        widthPx: Int,
        heightPx: Int,
        slots48: List<PowerState>,
        dayFractionElapsed: Float,
        onArgb: Int,
        offArgb: Int,
        markerArgb: Int,
        pillCorners: Boolean
    ): Bitmap {
        val w = widthPx.coerceIn(120, 720)
        val h = heightPx.coerceIn(12, 64)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        val barTop = h * 0.16f
        val barBottom = h * 0.84f
        val barH = (barBottom - barTop).coerceAtLeast(4f)
        val gap = (w / 320f).coerceIn(1f, 2.5f)
        val slotW = (w - gap * 47f) / 48f
        val corner = if (pillCorners) barH / 2f else (barH * 0.25f)
        val rect = RectF()

        for (idx in 0 until 48) {
            val state = slots48.getOrElse(idx) { PowerState.ON }
            paint.color = if (state == PowerState.ON) onArgb else offArgb
            val left = idx * (slotW + gap)
            val right = (left + slotW).coerceAtMost(w.toFloat())
            rect.set(left, barTop, right, barBottom)
            canvas.drawRoundRect(rect, corner, corner, paint)
        }

        // Вертикальный маркер текущего момента суток
        val markerW = (h * 0.22f).coerceIn(3f, 7f)
        val cx = (dayFractionElapsed.coerceIn(0f, 1f) * (w - markerW)) + markerW / 2f
        paint.color = markerArgb
        rect.set(cx - markerW / 2f, 0f, cx + markerW / 2f, h.toFloat())
        canvas.drawRoundRect(rect, markerW / 2f, markerW / 2f, paint)

        return bitmap
    }

    fun renderSoftArcBitmap(
        sizePx: Int,
        progress: Float,
        activeArgb: Int,
        trackArgb: Int
    ): Bitmap {
        val side = sizePx.coerceIn(120, 420)
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val strokeW = side * 0.085f
        val inset = strokeW * 0.85f
        val arcRect = RectF(inset, inset, side - inset, side - inset)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeW
            strokeCap = Paint.Cap.ROUND
        }

        val startAngle = 140f
        val fullSweep = 260f
        val clamped = progress.coerceIn(0.04f, 1f)

        strokePaint.color = trackArgb
        canvas.drawArc(arcRect, startAngle, fullSweep, false, strokePaint)

        strokePaint.color = activeArgb
        canvas.drawArc(arcRect, startAngle, fullSweep * clamped, false, strokePaint)

        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = activeArgb
        }
        val endRad = Math.toRadians((startAngle + fullSweep * clamped).toDouble())
        val radius = arcRect.width() / 2f
        val cx = side / 2f + (radius * cos(endRad)).toFloat()
        val cy = side / 2f + (radius * sin(endRad)).toFloat()
        canvas.drawCircle(cx, cy, strokeW * 0.56f, dotPaint)

        return bitmap
    }
}
