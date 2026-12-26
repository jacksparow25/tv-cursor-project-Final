package com.tvcursor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

class CursorView(
    context: Context,
    private val size: Int,
    private val style: Int = 0,
    private val color: Int = Color.WHITE
) : View(context) {

    companion object {
        // Where the "click point" is inside the cursor picture (fraction of its size).
        fun hotX(style: Int): Float = when (style) {
            0 -> 0.08f
            4 -> 0.36f
            else -> 0.5f
        }

        // Visible part of the picture: left, top, right, bottom (fraction of its size).
        fun box(style: Int): FloatArray = when (style) {
            1 -> floatArrayOf(0.24f, 0.24f, 0.76f, 0.76f)
            2 -> floatArrayOf(0.10f, 0.10f, 0.90f, 0.90f)
            3 -> floatArrayOf(0.06f, 0.06f, 0.94f, 0.94f)
            4 -> floatArrayOf(0.03f, 0.01f, 0.87f, 0.97f)
            else -> floatArrayOf(0.04f, 0.01f, 0.78f, 0.98f)
        }

        fun hotY(style: Int): Float = when (style) {
            0 -> 0.05f
            4 -> 0.06f
            else -> 0.5f
        }
    }

    private val dark = color == Color.BLACK
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = this@CursorView.color
        style = Paint.Style.FILL
    }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = if (dark) Color.WHITE else Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = size * 0.06f
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val path = Path()

    var scrollMode = false
        set(value) {
            field = value
            invalidate()
        }

    // 0 normal, red while recording auto steps, yellow while setting up full screen
    var mark = 0
        set(value) {
            if (field == value) return
            field = value
            fill.color = if (value != 0) value else color
            stroke.color = if (value == Color.RED || (value == 0 && dark)) Color.WHITE else Color.BLACK
            invalidate()
        }

    // Round badge with four arrows, in the user's cursor colour.
    private fun drawScroll(canvas: Canvas, s: Float) {
        val c = s * 0.5f
        canvas.drawCircle(c, c, s * 0.44f, fill)
        val mark = Paint(stroke).apply { strokeWidth = s * 0.06f }
        canvas.drawCircle(c, c, s * 0.44f, mark)
        canvas.drawCircle(c, c, s * 0.04f, mark)
        val arrow = Path()
        arrow.moveTo(s * 0.39f, s * 0.29f)
        arrow.lineTo(c, s * 0.18f)
        arrow.lineTo(s * 0.61f, s * 0.29f)
        for (i in 0..3) {
            canvas.drawPath(arrow, mark)
            canvas.rotate(90f, c, c)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val s = size.toFloat()
        if (scrollMode) {
            drawScroll(canvas, s)
            return
        }
        when (if (mark != 0) 4 else style) {
            1 -> {
                canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.26f, fill)
                canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.26f, stroke)
            }
            2 -> {
                val r = s * 0.30f
                stroke.strokeWidth = s * 0.17f
                canvas.drawCircle(s * 0.5f, s * 0.5f, r, stroke)
                fill.style = Paint.Style.STROKE
                fill.strokeWidth = s * 0.09f
                canvas.drawCircle(s * 0.5f, s * 0.5f, r, fill)
                fill.style = Paint.Style.FILL
                canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.06f, stroke)
                canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.04f, fill)
            }
            3 -> {
                val g = s * 0.08f
                val lo = s * 0.10f
                val hi = s * 0.90f
                stroke.strokeWidth = s * 0.14f
                fill.style = Paint.Style.STROKE
                fill.strokeWidth = s * 0.07f
                fill.strokeCap = Paint.Cap.ROUND
                for (p in arrayOf(stroke, fill)) {
                    canvas.drawLine(lo, s * 0.5f, s * 0.5f - g, s * 0.5f, p)
                    canvas.drawLine(s * 0.5f + g, s * 0.5f, hi, s * 0.5f, p)
                    canvas.drawLine(s * 0.5f, lo, s * 0.5f, s * 0.5f - g, p)
                    canvas.drawLine(s * 0.5f, s * 0.5f + g, s * 0.5f, hi, p)
                }
                fill.style = Paint.Style.FILL
            }
            4 -> {
                path.reset()
                path.addRoundRect(RectF(s * 0.28f, s * 0.04f, s * 0.46f, s * 0.60f), s * 0.09f, s * 0.09f, Path.Direction.CW)
                val palm = Path()
                palm.addRoundRect(RectF(s * 0.16f, s * 0.46f, s * 0.84f, s * 0.94f), s * 0.14f, s * 0.14f, Path.Direction.CW)
                path.op(palm, Path.Op.UNION)
                val thumb = Path()
                thumb.addRoundRect(RectF(s * 0.06f, s * 0.52f, s * 0.30f, s * 0.70f), s * 0.08f, s * 0.08f, Path.Direction.CW)
                path.op(thumb, Path.Op.UNION)
                canvas.drawPath(path, fill)
                canvas.drawPath(path, stroke)
            }
            else -> {
                path.reset()
                path.moveTo(s * 0.08f, s * 0.05f)
                path.lineTo(s * 0.08f, s * 0.80f)
                path.lineTo(s * 0.30f, s * 0.60f)
                path.lineTo(s * 0.47f, s * 0.95f)
                path.lineTo(s * 0.62f, s * 0.88f)
                path.lineTo(s * 0.46f, s * 0.55f)
                path.lineTo(s * 0.75f, s * 0.55f)
                path.close()
                canvas.drawPath(path, fill)
                canvas.drawPath(path, stroke)
            }
        }
    }
}
