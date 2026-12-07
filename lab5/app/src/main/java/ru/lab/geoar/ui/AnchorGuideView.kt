package ru.lab.geoar.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import ru.lab.geoar.ar.GuideDirection
import kotlin.math.min

internal class AnchorGuideView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND }
    private val frame = RectF()
    private val arrow = Path().apply {
        moveTo(13f * density, 0f)
        lineTo(-11f * density, -9f * density)
        lineTo(-6f * density, 0f)
        lineTo(-11f * density, 9f * density)
        close()
    }

    var direction: GuideDirection? = null
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        val halfWidth = min(132f * density, width * 0.41f)
        val halfHeight = min(78f * density, height * 0.34f)
        if (halfWidth <= 0f || halfHeight <= 0f) return
        val centerX = width / 2f
        val centerY = height / 2f
        frame.set(centerX - halfWidth, centerY - halfHeight, centerX + halfWidth, centerY + halfHeight)
        val radius = 12f * density
        paint.style = Paint.Style.STROKE
        paint.color = Color.BLACK
        paint.strokeWidth = 5f * density
        canvas.drawRoundRect(frame, radius, radius, paint)
        paint.color = Color.WHITE
        paint.strokeWidth = 2f * density
        canvas.drawRoundRect(frame, radius, radius, paint)

        val heading = direction ?: return
        val distanceToEdge = when {
            heading.x == 0 -> halfHeight
            heading.y == 0 -> halfWidth
            else -> min(halfWidth, halfHeight)
        }
        canvas.save()
        canvas.translate(centerX + heading.x * distanceToEdge, centerY + heading.y * distanceToEdge)
        canvas.rotate(heading.angleDegrees)
        paint.color = Color.BLACK
        paint.strokeWidth = 5f * density
        canvas.drawPath(arrow, paint)
        paint.style = Paint.Style.FILL
        paint.color = 0xFFFFDA68.toInt()
        canvas.drawPath(arrow, paint)
        canvas.restore()
    }
}
