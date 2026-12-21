package com.tvcursor

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Small helpers that build the dark, remote-friendly screens (focused item gets a white outline). */
object Ui {
    val BG = Color.parseColor("#0E1224")
    val CARD = Color.parseColor("#1A2038")
    val ITEM = Color.parseColor("#262D4D")
    val PICKED = Color.parseColor("#2B3F7A")
    val ACCENT = Color.parseColor("#3D7BFF")
    val GOOD = Color.parseColor("#2ECC8F")
    val WARN = Color.parseColor("#FFB347")
    val OFF = Color.parseColor("#4A5170")
    val TEXT = Color.WHITE
    val SUB = Color.parseColor("#9AA3C7")

    fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density).toInt()

    fun lp(c: Context, top: Int = 0): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        p.topMargin = dp(c, top)
        return p
    }

    fun shape(c: Context, fill: Int, radiusDp: Int, strokeDp: Int, stroke: Int): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(fill)
        g.cornerRadius = dp(c, radiusDp).toFloat()
        if (strokeDp > 0) g.setStroke(dp(c, strokeDp), stroke)
        return g
    }

    fun focusBg(c: Context, fill: Int): StateListDrawable {
        val s = StateListDrawable()
        s.addState(intArrayOf(android.R.attr.state_focused), shape(c, fill, 12, 3, Color.WHITE))
        s.addState(intArrayOf(android.R.attr.state_pressed), shape(c, ACCENT, 12, 3, Color.WHITE))
        s.addState(intArrayOf(), shape(c, fill, 12, 3, Color.TRANSPARENT))
        return s
    }

    fun label(c: Context, s: String, sp: Float, color: Int, bold: Boolean = false): TextView {
        val t = TextView(c)
        t.text = s
        t.textSize = sp
        t.setTextColor(color)
        if (bold) t.setTypeface(t.typeface, Typeface.BOLD)
        return t
    }

    fun card(c: Context): LinearLayout {
        val l = LinearLayout(c)
        l.orientation = LinearLayout.VERTICAL
        val p = dp(c, 18)
        l.setPadding(p, p, p, p)
        l.background = shape(c, CARD, 16, 0, 0)
        return l
    }

    fun button(c: Context, s: String, primary: Boolean, onClick: () -> Unit): Button {
        val b = Button(c)
        b.text = s
        b.isAllCaps = false
        b.textSize = 16f
        b.setTextColor(Color.WHITE)
        b.stateListAnimator = null
        b.background = focusBg(c, if (primary) ACCENT else ITEM)
        b.isFocusable = true
        b.setOnClickListener { onClick() }
        return b
    }

    /** One choice per row, with a round marker. Call styleOption again to change the marker. */
    fun option(c: Context, title: String, desc: String, selected: Boolean, onClick: () -> Unit): LinearLayout {
        val row = LinearLayout(c)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val p = dp(c, 14)
        row.setPadding(p, p, p, p)
        row.isFocusable = true
        row.isClickable = true
        row.setOnClickListener { onClick() }
        row.addView(View(c), LinearLayout.LayoutParams(dp(c, 22), dp(c, 22)))
        val col = LinearLayout(c)
        col.orientation = LinearLayout.VERTICAL
        col.addView(label(c, title, 17f, TEXT, true))
        col.addView(label(c, desc, 13f, SUB))
        val cp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        cp.leftMargin = dp(c, 14)
        row.addView(col, cp)
        styleOption(row, selected)
        return row
    }

    fun styleOption(row: LinearLayout, selected: Boolean) {
        val c = row.context
        row.background = focusBg(c, if (selected) PICKED else ITEM)
        val dot = GradientDrawable()
        dot.shape = GradientDrawable.OVAL
        if (selected) {
            dot.setColor(ACCENT)
            dot.setStroke(dp(c, 4), Color.WHITE)
        } else {
            dot.setColor(Color.TRANSPARENT)
            dot.setStroke(dp(c, 2), SUB)
        }
        row.getChildAt(0).background = dot
    }

    /** Row of equal buttons where one is highlighted. select(-1) highlights none. */
    class Chips(
        private val c: Context,
        names: List<String>,
        selected: Int,
        private val textSp: Float = 14f,
        private val onPick: (Int) -> Unit
    ) {
        val row = LinearLayout(c)
        private val btns = ArrayList<Button>()

        init {
            row.orientation = LinearLayout.HORIZONTAL
            for (i in names.indices) {
                val b = button(c, names[i], false) {
                    select(i)
                    onPick(i)
                }
                b.textSize = textSp
                b.isSingleLine = true
                b.minWidth = 0
                b.minimumWidth = 0
                b.setPadding(dp(c, 4), dp(c, 8), dp(c, 4), dp(c, 8))
                val p = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                if (i > 0) p.leftMargin = dp(c, 8)
                row.addView(b, p)
                btns.add(b)
            }
            select(selected)
        }

        fun select(sel: Int) {
            for (i in btns.indices) {
                btns[i].background = focusBg(c, if (i == sel) ACCENT else ITEM)
            }
        }
    }

    /** Title on the left, minus and plus buttons on the right. */
    fun stepper(c: Context, title: String, onMinus: () -> Unit, onPlus: () -> Unit): LinearLayout {
        val row = LinearLayout(c)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val t = label(c, title, 16f, TEXT, true)
        row.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val minus = button(c, "-", false) { onMinus() }
        val plus = button(c, "+", true) { onPlus() }
        minus.textSize = 22f
        plus.textSize = 22f
        row.addView(minus, LinearLayout.LayoutParams(dp(c, 72), ViewGroup.LayoutParams.WRAP_CONTENT))
        val pp = LinearLayout.LayoutParams(dp(c, 72), ViewGroup.LayoutParams.WRAP_CONTENT)
        pp.leftMargin = dp(c, 10)
        row.addView(plus, pp)
        return row
    }

    /** A whole row you press to flip ON / OFF. */
    fun toggle(c: Context, title: String, desc: String, initial: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
        var on = initial
        val row = LinearLayout(c)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val p = dp(c, 14)
        row.setPadding(p, p, p, p)
        row.background = focusBg(c, ITEM)
        row.isFocusable = true
        row.isClickable = true
        val col = LinearLayout(c)
        col.orientation = LinearLayout.VERTICAL
        col.addView(label(c, title, 17f, TEXT, true))
        col.addView(label(c, desc, 13f, SUB))
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val pill = label(c, "", 14f, Color.WHITE, true)
        pill.gravity = Gravity.CENTER
        pill.setPadding(dp(c, 16), dp(c, 6), dp(c, 16), dp(c, 6))
        row.addView(pill)
        fun draw() {
            pill.text = if (on) "ON" else "OFF"
            pill.background = shape(c, if (on) GOOD else OFF, 20, 0, 0)
        }
        draw()
        row.setOnClickListener {
            on = !on
            draw()
            onChange(on)
        }
        return row
    }

    /** Puts the content in a scrolling dark page, centered and not wider than 720dp. */
    fun page(a: Activity, content: LinearLayout) {
        val frame = FrameLayout(a)
        val w = minOf(dp(a, 720), a.resources.displayMetrics.widthPixels)
        val fp = FrameLayout.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT)
        fp.gravity = Gravity.CENTER_HORIZONTAL
        frame.addView(content, fp)
        val sv = ScrollView(a)
        sv.setBackgroundColor(BG)
        sv.isFillViewport = true
        sv.addView(
            frame,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        a.setContentView(sv)
    }
}
