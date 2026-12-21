package com.tvcursor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.view.View

/** Full-screen 3x3 grid used for quick jumps. Not touchable. */
class GridView(context: Context) : View(context) {

    private val region = Rect()
    private var sel = 4

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(200, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val selFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(70, 61, 123, 255)
        style = Paint.Style.FILL
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
    }

    fun update(r: Rect, selected: Int) {
        region.set(r)
        sel = selected
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (region.isEmpty) return
        val w = region.width() / 3f
        val h = region.height() / 3f
        text.textSize = minOf(w, h) * 0.35f
        for (row in 0..2) {
            for (col in 0..2) {
                val l = region.left + col * w
                val t = region.top + row * h
                val idx = row * 3 + col
                if (idx == sel) canvas.drawRect(l, t, l + w, t + h, selFill)
                canvas.drawRect(l, t, l + w, t + h, line)
                val ty = t + h / 2f - (text.descent() + text.ascent()) / 2f
                canvas.drawText((idx + 1).toString(), l + w / 2f, ty, text)
            }
        }
    }
}
