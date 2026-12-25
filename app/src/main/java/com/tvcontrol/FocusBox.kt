package com.tvcontrol

import android.accessibilityservice.AccessibilityService
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** Runs on the TV: draws a box around the selected item. Switched on and off from the phone. */
class FocusBox : AccessibilityService() {
    private val box = Rect()
    private var view: View? = null

    override fun onServiceConnected() {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4 * resources.displayMetrics.density
        paint.color = Color.YELLOW
        val v = object : View(this) {
            override fun onDraw(c: Canvas) {
                if (box.isEmpty) return
                val at = IntArray(2)
                getLocationOnScreen(at)
                c.save()
                c.translate(-at[0].toFloat(), -at[1].toFloat())
                c.drawRect(box, paint)
                c.restore()
            }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        (getSystemService(WINDOW_SERVICE) as WindowManager).addView(v, lp)
        view = v
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        var node = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (node == null && event.eventType == AccessibilityEvent.TYPE_VIEW_SELECTED) node = event.source
        box.setEmpty()
        node?.getBoundsInScreen(box)
        view?.invalidate()
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        view?.let { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it) }
        view = null
        super.onDestroy()
    }
}
