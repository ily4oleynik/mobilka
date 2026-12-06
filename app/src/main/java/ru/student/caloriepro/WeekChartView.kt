package ru.student.caloriepro

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max

class WeekChartView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var days = emptyList<LocalDate>()
    private var values = emptyList<Double>()
    private var goal = 2000.0
    private var kj = false
    private val density = resources.displayMetrics.density
    fun setData(days: List<LocalDate>, values: List<Double>, goal: Double, kj: Boolean) {
        this.days = days; this.values = values; this.goal = goal; this.kj = kj
        val unit = context.getString(if (kj) R.string.kj else R.string.kcal)
        val description = days.zip(values).joinToString("; ") { (day, value) -> context.getString(R.string.chart_day, day.toString(), energy(value), unit) }
        contentDescription = context.getString(R.string.chart_accessibility, description, energy(goal), unit)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        invalidate()
    }
    private fun energy(value: Double) = kotlin.math.round(if (kj) value * 4.184 else value).toLong().toString()
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (values.isEmpty()) return
        val top = 30f * density
        val bottom = height - 42f * density
        val graphHeight = max(1f, bottom - top)
        val maxValue = max(goal, values.maxOrNull() ?: 0.0) * 1.18
        val slot = width / 7f
        paint.textSize = 10f * resources.configuration.fontScale.coerceAtMost(1.5f) * density
        paint.textAlign = Paint.Align.CENTER
        values.forEachIndexed { index, value ->
            val center = slot * (index + 0.5f)
            val y = bottom - (value / maxValue * graphHeight).toFloat()
            paint.color = ContextCompat.getColor(context, if (value > goal) R.color.danger else R.color.primary)
            canvas.drawRect(center - slot * 0.28f, y, center + slot * 0.28f, bottom, paint)
            paint.color = ContextCompat.getColor(context, R.color.ink)
            canvas.drawText(energy(value), center, y - 6f * density, paint)
            canvas.drawText(days[index].format(DateTimeFormatter.ofPattern("EE", Locale.forLanguageTag("ru"))), center, bottom + 18f * density, paint)
            canvas.drawText(days[index].dayOfMonth.toString(), center, bottom + 33f * density, paint)
        }
        val goalY = bottom - (goal / maxValue * graphHeight).toFloat()
        paint.color = ContextCompat.getColor(context, R.color.protein)
        paint.strokeWidth = 1.5f * density
        canvas.drawLine(0f, goalY, width.toFloat(), goalY, paint)
    }
}
