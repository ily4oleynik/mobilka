package ru.student.caloriepro
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
class CalorieRingView @JvmOverloads constructor(context: Context, attrs: AttributeSet?=null): View(context,attrs) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private var fraction=0f
    fun setProgress(value: Double, goal: Double) { fraction=(value/goal).toFloat(); contentDescription=context.getString(R.string.percent,(fraction*100).toInt());invalidate() }
    override fun onDraw(canvas: Canvas) {
        val stroke=8*resources.displayMetrics.density
        val bounds=RectF(stroke,stroke,width-stroke,height-stroke)
        paint.style=Paint.Style.STROKE;paint.strokeWidth=stroke;paint.strokeCap=Paint.Cap.ROUND
        paint.color=ContextCompat.getColor(context,R.color.line);canvas.drawOval(bounds,paint)
        paint.color=ContextCompat.getColor(context,if(fraction>1) R.color.danger else R.color.primary)
        canvas.drawArc(bounds,-90f,360*fraction.coerceIn(0f,1f),false,paint)
        paint.style=Paint.Style.FILL;paint.textSize=16*resources.displayMetrics.scaledDensity;paint.textAlign=Paint.Align.CENTER
        canvas.drawText(context.getString(R.string.percent,(fraction*100).toInt()),width/2f,height/2f-(paint.ascent()+paint.descent())/2,paint)
    }
}
