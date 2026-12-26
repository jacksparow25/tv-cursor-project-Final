package com.tvcursor

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.view.Display
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast

/** Freezes the screen so the tap spot can be chosen pixel by pixel. */
class TapPicker private constructor(
    context: Context,
    private val shot: Bitmap,
    private val done: (Float, Float) -> Unit,
    private val closed: () -> Unit
) : View(context) {

    private var px = shot.width / 2f
    private var py = shot.height / 2f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dp = resources.displayMetrics.density

    fun key(e: KeyEvent) {
        val code = e.keyCode
        if (e.action == KeyEvent.ACTION_DOWN) {
            // 2 pixels a press; faster the longer the key is held
            val step = (2f + e.repeatCount * 2f).coerceAtMost(40f)
            when (code) {
                KeyEvent.KEYCODE_DPAD_LEFT -> px -= step
                KeyEvent.KEYCODE_DPAD_RIGHT -> px += step
                KeyEvent.KEYCODE_DPAD_UP -> py -= step
                KeyEvent.KEYCODE_DPAD_DOWN -> py += step
            }
            px = px.coerceIn(0f, shot.width - 1f)
            py = py.coerceIn(0f, shot.height - 1f)
            invalidate()
        } else if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
            done(px / shot.width, py / shot.height)
            close()
        } else if (code == KeyEvent.KEYCODE_BACK) {
            close()
        }
    }

    fun close() {
        (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(this)
        closed()
    }

    private fun cross(c: Canvas, x: Float, y: Float, r: Float) {
        paint.style = Paint.Style.STROKE
        for ((color, w) in listOf(Color.BLACK to 4f, Color.YELLOW to 2f)) {
            paint.color = color
            paint.strokeWidth = w * dp
            c.drawLine(x - r, y, x + r, y, paint)
            c.drawLine(x, y - r, x, y + r, paint)
            c.drawCircle(x, y, r / 2, paint)
        }
        paint.style = Paint.Style.FILL
    }

    override fun onDraw(c: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        c.drawBitmap(shot, null, RectF(0f, 0f, width.toFloat(), height.toFloat()), paint)
        val x = px / shot.width * width
        val y = py / shot.height * height
        cross(c, x, y, 18 * dp)

        // magnifier in the half away from the point
        val r = 90 * dp
        val mx = if (x < width / 2) width - r - 24 * dp else r + 24 * dp
        val my = r + 24 * dp
        val half = (r / dp / 4).toInt() * 2
        c.save()
        c.clipPath(Path().apply { addCircle(mx, my, r, Path.Direction.CW) })
        c.drawColor(Color.BLACK)
        val src = Rect(px.toInt() - half, py.toInt() - half, px.toInt() + half, py.toInt() + half)
        c.drawBitmap(shot, src, RectF(mx - r, my - r, mx + r, my + r), paint)
        c.restore()
        cross(c, mx, my, 24 * dp)

        paint.color = Color.BLACK
        c.drawRect(0f, height - 40 * dp, width.toFloat(), height.toFloat(), paint)
        paint.color = Color.WHITE
        paint.textSize = 18 * dp
        c.drawText(
            "Arrows: aim   OK: save   Back: cancel      X " + px.toInt() + "   Y " + py.toInt(),
            16 * dp, height - 14 * dp, paint
        )
    }

    companion object {
        @android.annotation.TargetApi(30)
        fun open(
            s: AccessibilityService,
            done: (Float, Float) -> Unit,
            closed: () -> Unit,
            shown: (TapPicker) -> Unit
        ) {
            fun failed() = Toast.makeText(s, "Screenshot not allowed. Turn the service off and on once.", Toast.LENGTH_LONG).show()
            try {
                s.takeScreenshot(Display.DEFAULT_DISPLAY, s.mainExecutor,
                    object : AccessibilityService.TakeScreenshotCallback {
                        override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                            val hard = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                            val bmp = hard?.copy(Bitmap.Config.ARGB_8888, false)
                            result.hardwareBuffer.close()
                            if (bmp == null) {
                                failed()
                                return
                            }
                            val view = TapPicker(s, bmp, done, closed)
                            val lp = WindowManager.LayoutParams(
                                WindowManager.LayoutParams.MATCH_PARENT,
                                WindowManager.LayoutParams.MATCH_PARENT,
                                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                                PixelFormat.OPAQUE
                            )
                            (s.getSystemService(Context.WINDOW_SERVICE) as WindowManager).addView(view, lp)
                            shown(view)
                        }

                        override fun onFailure(errorCode: Int) = failed()
                    })
            } catch (e: Exception) {
                failed()
            }
        }
    }
}
