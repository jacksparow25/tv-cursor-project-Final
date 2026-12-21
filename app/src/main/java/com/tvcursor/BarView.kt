package com.tvcursor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.TypedValue
import android.view.View

/** Small on-screen shortcut bar. It is not touchable; the cursor "clicks" it in CursorService. */
class BarView(context: Context, private val w: Int, private val h: Int) : View(context) {

    companion object {
        const val COUNT = 6
        const val BTN_DP = 64
        const val H_DP = 40
        val LABELS = arrayOf("Back", "Home", "Up", "Down", "Slower", "Faster")
    }

    private var hover = -1

    private val normal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(204, 34, 34, 51)
        style = Paint.Style.FILL
    }
    private val highlight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(230, 61, 123, 255)
        style = Paint.Style.FILL
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
    }

    init {
        text.textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP, 13f, context.resources.displayMetrics
        )
    }

    fun setHover(index: Int) {
        if (index != hover) {
            hover = index
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val bw = w / COUNT.toFloat()
        for (i in 0 until COUNT) {
            val r = RectF(i * bw + 3f, 3f, (i + 1) * bw - 3f, h - 3f)
            canvas.drawRoundRect(r, 10f, 10f, if (i == hover) highlight else normal)
            val ty = r.centerY() - (text.descent() + text.ascent()) / 2f
            canvas.drawText(LABELS[i], r.centerX(), ty, text)
        }
    }
}
