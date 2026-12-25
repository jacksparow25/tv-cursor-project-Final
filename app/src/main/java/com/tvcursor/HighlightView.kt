package com.tvcursor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/** Outline drawn around the clickable item under the cursor. Not touchable. */
class HighlightView(context: Context) : View(context) {

    private val density = context.resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(35, 0, 229, 255)
        style = Paint.Style.FILL
    }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(0, 229, 255)
        style = Paint.Style.STROKE
        strokeWidth = 5f * density
    }

    override fun onDraw(canvas: Canvas) {
        val inset = stroke.strokeWidth / 2f
        val r = RectF(inset, inset, width - inset, height - inset)
        canvas.drawRoundRect(r, 8f * density, 8f * density, fill)
        canvas.drawRoundRect(r, 8f * density, 8f * density, stroke)
    }
}
