package br.com.iarobot

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/** Upper semicircle: current emotion. Lower semicircle: 24-hour mood. */
class MoodDonutView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val bounds = RectF()
    private var emotion = 0
    private var daily = 65
    private var emotionColor = Color.rgb(85, 190, 220)
    private var dailyColor = Color.rgb(90, 220, 150)

    fun update(emotionPercent: Int, dailyPercent: Int, shortColor: Int, longColor: Int) {
        emotion = emotionPercent.coerceIn(0, 100)
        daily = dailyPercent.coerceIn(0, 100)
        emotionColor = shortColor
        dailyColor = longColor
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val widthPx = width.toFloat()
        val heightPx = height.toFloat()
        val diameter = minOf(widthPx, heightPx)
        val stroke = diameter * 0.16f
        paint.strokeWidth = stroke
        val margin = stroke / 2f + diameter * 0.06f
        bounds.set((widthPx - diameter) / 2f + margin, (heightPx - diameter) / 2f + margin,
            (widthPx + diameter) / 2f - margin, (heightPx + diameter) / 2f - margin)
        paint.color = Color.rgb(38, 52, 65)
        canvas.drawArc(bounds, 184f, 172f, false, paint)
        canvas.drawArc(bounds, 4f, 172f, false, paint)
        paint.color = emotionColor
        canvas.drawArc(bounds, 184f, 172f * emotion / 100f, false, paint)
        paint.color = dailyColor
        canvas.drawArc(bounds, 4f, 172f * daily / 100f, false, paint)
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = diameter * 0.27f
        paint.color = Color.rgb(190, 212, 225)
        canvas.drawText("i", widthPx / 2f, heightPx / 2f - (paint.ascent() + paint.descent()) / 2f, paint)
        paint.style = Paint.Style.STROKE
    }
}
