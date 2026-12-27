package com.tvcursor

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.math.sqrt

class CursorService : AccessibilityService() {

    private lateinit var wm: WindowManager
    private var cursorView: CursorView? = null
    private var lp: WindowManager.LayoutParams? = null
    private var added = false
    private var active = false

    private var cx = 0f
    private var cy = 0f
    private var screenW = 0
    private var screenH = 0
    private var density = 1f
    private var sizePx = 0
    private var centerDownAt = 0L
    private var centerPressed = false
    private var centerHandled = false
    private var scrollMode = false
    private var scrollKey = 0

    private var kUp = false
    private var kDown = false
    private var kLeft = false
    private var kRight = false
    private var moving = false
    private var moveStart = 0L
    private var lastFrame = 0L
    private var edgeSince = 0L
    private var lastEdge = 0L
    private var hotX = 0.08f
    private var hotY = 0.05f
    private var minX = 0f
    private var maxX = 0f
    private var minY = 0f
    private var maxY = 0f
    private var lastTouch = 0L
    private val passKeys = HashSet<Int>()

    private var boxView: HighlightView? = null
    private var boxLp: WindowManager.LayoutParams? = null
    private var selectedNode: AccessibilityNodeInfo? = null
    private var boxPending = false
    private val boxRunnable = Runnable {
        boxPending = false
        try {
            updateBox()
        } catch (e: Exception) {
            hideBox()
        }
    }

    private val handler = Handler(Looper.getMainLooper())

    // The box hides itself after a while; it returns when the focus moves or a key is pressed.
    private val boxAt = Rect()
    private var boxExpired = false
    private val boxHideRunnable = Runnable {
        boxExpired = true
        boxView?.visibility = View.INVISIBLE
    }
    private val hideRunnable = Runnable { deactivate() }
    private var macro: Macro? = null

    private var lastMoveAt = 0L
    private var picker: TapPicker? = null

    // Android 11+: choose the full screen button on a screenshot. False = use the click way.
    private fun pickOnScreenshot(): Boolean {
        if (Build.VERSION.SDK_INT < 30 || Prefs.recordPkg(this).isNotEmpty()) return false
        val pkg = rootInActiveWindow?.packageName?.toString() ?: return false
        // already set up: the double press removes it, as before
        if (pkg == packageName || Prefs.fullButtons(this).has(pkg)) return false
        macro?.stopPlay()
        TapPicker.open(this, { fx, fy ->
            val step = org.json.JSONObject().put("x", fx.toDouble()).put("y", fy.toDouble())
            Prefs.setFullButtons(this, Prefs.fullButtons(this).put(pkg, step))
            android.widget.Toast.makeText(this, "Auto full screen saved. Trying it now", android.widget.Toast.LENGTH_LONG).show()
            // wait for the frozen picture to go, then press it
            fullArmed = false
            handler.postDelayed({ macro?.onPlaybackStarted() }, 500)
        }, { picker = null }) { picker = it }
        return true
    }
    private var videoPlaying = false
    private var seenVideo: String? = null

    // every clue together; shows a message when a video is first found
    private fun videoOn(): Boolean {
        val why = if (mediaOn()) "sound" else PlayerDetect.why(this, rootInActiveWindow)
        if (why != null && seenVideo == null) {
            android.widget.Toast.makeText(this, "Video detected: $why", android.widget.Toast.LENGTH_SHORT).show()
        }
        seenVideo = why
        startFullOnce(why != null)
        return why != null
    }

    // full screen starts once per movie; ready again after 3 seconds with no video
    private var fullArmed = true
    private var quietSince = 0L

    private fun startFullOnce(video: Boolean) {
        val now = android.os.SystemClock.uptimeMillis()
        if (!video) {
            if (quietSince == 0L) quietSince = now
            else if (now - quietSince > 3000) fullArmed = true
            return
        }
        quietSince = 0L
        if (fullArmed && Prefs.fullOn(this)) {
            if (macro?.onPlaybackStarted() == true) fullArmed = false
        }
    }

    private var scanPending = false
    private val scanRunnable: Runnable = Runnable {
        scanPending = false
        try {
            // look once more later, so it gets ready for the next movie
            if (!videoOn() && !fullArmed) scanSoon(3500)
        } catch (e: Exception) {
        }
    }

    private fun scanSoon(delay: Long) {
        if (scanPending || !Prefs.fullOn(this)) return
        scanPending = true
        handler.postDelayed(scanRunnable, delay)
    }

    // after Back: forget the player page and check again while the old video stops
    private fun afterBack() {
        PlayerDetect.pageName = ""
        macro?.stopFull()
        for (ms in longArrayOf(700, 1800, 4000, 7500)) {
            handler.postDelayed({
                try {
                    videoOn()
                    requestBox()
                } catch (e: Exception) {
                }
            }, ms)
        }
    }

    // also true when a video was already playing before the service noticed it
    private fun mediaOn(): Boolean =
        videoPlaying || (getSystemService(AUDIO_SERVICE) as AudioManager).isMusicActive
    // lazy: this class does not exist below Android 8
    private val playbackCallback by lazy { object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
            // many players don't say what they are, so "unknown" counts as video too
            val now = configs?.any {
                val u = it.audioAttributes.usage
                u == AudioAttributes.USAGE_MEDIA || u == AudioAttributes.USAGE_UNKNOWN || u == AudioAttributes.USAGE_GAME
            } == true
            val started = now && !videoPlaying
            videoPlaying = now
            if (now) hideBox() else requestBox()
            try {
                if (started) scanSoon(100)
            } catch (e: Exception) {
            }
        }
    } }

    fun markRecording() {
        cursorView?.mark = when {
            Prefs.fullRec(this) || macro?.fullRunning == true -> Color.YELLOW
            Prefs.recordPkg(this).isNotEmpty() || macro?.stepsRunning == true -> Color.RED
            else -> 0
        }
        place()
    }

    // while a video plays, a double press of the on/off key sets up auto full screen
    private var tapPending = false
    private val singleTapRunnable = Runnable {
        tapPending = false
        try {
            if (active) deactivate() else activate()
        } catch (e: Exception) {
        }
    }

    // holding the on/off key starts or saves a recording
    private var recHeld = false
    private val recHoldRunnable = Runnable {
        recHeld = true
        try {
            // you record with the cursor, so switch it on when recording starts
            if (macro?.toggleRecord() == true && !active) activate()
            markRecording()
        } catch (e: Exception) {
        }
    }

    // Fires while OK is still held, so the cursor changes without waiting for the release.
    private val holdRunnable = Runnable {
        if (active && centerPressed && !centerHandled) holdOk()
    }

    // Repeats the scroll while an arrow is held in scroll mode.
    private val scrollRunnable = object : Runnable {
        override fun run() {
            if (!active || !scrollMode || scrollKey == 0) return
            scrollStep(scrollKey)
            handler.postDelayed(this, 450)
        }
    }

    // Keeps the cursor moving while an arrow key is held, even if the remote sends no repeat events.
    private val moveRunnable = object : Runnable {
        override fun run() {
            if (!active || !moving) return
            val dx = (if (kRight) 1f else 0f) - (if (kLeft) 1f else 0f)
            val dy = (if (kDown) 1f else 0f) - (if (kUp) 1f else 0f)
            if (dx == 0f && dy == 0f) {
                moving = false
                return
            }
            val now = SystemClock.uptimeMillis()
            val dt = (now - lastFrame).coerceIn(1L, 50L)
            lastFrame = now
            val held = maxOf(0L, now - moveStart)
            val dpPerSec = if (Prefs.accel(this@CursorService)) {
                250f + 1100f * minOf(held / 1200f, 1f)
            } else {
                500f
            }
            val len = sqrt(dx * dx + dy * dy)
            val px = dpPerSec * density * Prefs.speed(this@CursorService) * dt / 1000f
            cx = (cx + dx / len * px).coerceIn(minX, maxX)
            cy = (cy + dy / len * px).coerceIn(minY, maxY)
            place()
            if (now - lastTouch > 400) {
                lastTouch = now
                touchCursor()
            }
            try {
                checkEdge(dx, dy, now)
            } catch (e: Exception) {
            }
            handler.postDelayed(this, 25)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        density = resources.displayMetrics.density
        sizePx = (36 * density).toInt()
        macro = Macro(this) { x, y -> tap(x, y, 60) }
        if (Build.VERSION.SDK_INT >= 26) {
            (getSystemService(AUDIO_SERVICE) as AudioManager).registerAudioPlaybackCallback(playbackCallback, handler)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        try {
            macro?.onEvent(event)
            scanSoon(700)
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                val name = event.className?.toString() ?: ""
                // pop-ups and toasts are not pages
                if (!name.startsWith("android.")) {
                    PlayerDetect.pagePkg = event.packageName?.toString() ?: ""
                    PlayerDetect.pageName = name
                }
            }
            markRecording()
        } catch (e: Exception) {
        }
        // a click changes nothing for the box
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_SELECTED -> selectedNode = event.source
            AccessibilityEvent.TYPE_VIEW_FOCUSED,
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> selectedNode = null
        }
        requestBox()
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        handler.removeCallbacks(recHoldRunnable)
        macro?.stopPlay()
        macro?.stopFull()
        handler.removeCallbacks(singleTapRunnable)
        if (Build.VERSION.SDK_INT >= 26) {
            (getSystemService(AUDIO_SERVICE) as AudioManager).unregisterAudioPlaybackCallback(playbackCallback)
        }
        deactivate()
        removeBox()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        deactivate()
        removeBox()
        super.onDestroy()
    }

    // ---------- key handling ----------

    // A crash here makes Android switch the accessibility service off, so never let one escape.
    override fun onKeyEvent(event: KeyEvent): Boolean {
        return try {
            handleKey(event)
        } catch (e: Exception) {
            false
        }
    }

    private fun handleKey(event: KeyEvent): Boolean {
        val code = event.keyCode
        // while the screenshot is up, the remote only moves the aim
        picker?.let {
            it.key(event)
            return true
        }
        if (code == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) afterBack()
        val down = event.action == KeyEvent.ACTION_DOWN
        // any remote key stops the auto steps
        if (down) macro?.stopPlay()
        if (down && code != KeyEvent.KEYCODE_BACK) takeOver()

        if (code == Prefs.toggleKey(this)) {
            if (down) {
                if (event.repeatCount == 0) {
                    recHeld = false
                    handler.removeCallbacks(singleTapRunnable)
                    handler.postDelayed(recHoldRunnable, 3000)
                }
            } else {
                handler.removeCallbacks(recHoldRunnable)
                if (!recHeld) {
                    if (tapPending) {
                        tapPending = false
                        if (!pickOnScreenshot() && macro?.toggleFullSetup() == true && !active) activate()
                        markRecording()
                    } else if (Prefs.fullOn(this) &&
                        (videoOn() || Prefs.fullRec(this))
                    ) {
                        tapPending = true
                        handler.postDelayed(singleTapRunnable, 400)
                    } else if (active) deactivate() else activate()
                } else tapPending = false
                recHeld = false
            }
            return true
        }
        if (code != 0 && code == Prefs.boxKey(this)) {
            if (down && event.repeatCount == 0) toggleBox()
            return true
        }
        if (!active) {
            if (down && event.repeatCount == 0) wakeBox()
            // slow down a held arrow key so the selection box is easy to follow
            val arrow = code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN ||
                code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
            if (arrow && down && Prefs.selectBox(this)) {
                if (event.repeatCount > 0 && event.eventTime - lastMoveAt < Prefs.moveGap(this)) return true
                lastMoveAt = event.eventTime
            }
            return false
        }

        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> { return dpadKey(code, down, event.repeatCount) }
            KeyEvent.KEYCODE_DPAD_DOWN -> { return dpadKey(code, down, event.repeatCount) }
            KeyEvent.KEYCODE_DPAD_LEFT -> { return dpadKey(code, down, event.repeatCount) }
            KeyEvent.KEYCODE_DPAD_RIGHT -> { return dpadKey(code, down, event.repeatCount) }

            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (down) {
                    if (event.repeatCount == 0) {
                        centerDownAt = event.eventTime
                        centerPressed = true
                        centerHandled = false
                        handler.postDelayed(holdRunnable, 600)
                    }
                } else if (centerPressed) {
                    centerPressed = false
                    handler.removeCallbacks(holdRunnable)
                    if (!centerHandled) {
                        if (event.eventTime - centerDownAt >= 600) holdOk()
                        else if (scrollMode) changeScrollMode(false)
                        else click()
                    }
                }
                return true
            }

            KeyEvent.KEYCODE_PROG_RED -> { if (down && event.repeatCount == 0) scroll(0f, 1f); return true }
            KeyEvent.KEYCODE_PROG_GREEN -> { if (down && event.repeatCount == 0) scroll(0f, -1f); return true }
            KeyEvent.KEYCODE_PROG_YELLOW -> { if (down && event.repeatCount == 0) scroll(1f, 0f); return true }
            KeyEvent.KEYCODE_PROG_BLUE -> { if (down && event.repeatCount == 0) scroll(-1f, 0f); return true }
        }
        return false
    }

    private fun atEdge(code: Int): Boolean {
        val m = 2f * density
        return when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> cy <= minY + m
            KeyEvent.KEYCODE_DPAD_DOWN -> cy >= maxY - m
            KeyEvent.KEYCODE_DPAD_LEFT -> cx <= minX + m
            KeyEvent.KEYCODE_DPAD_RIGHT -> cx >= maxX - m
            else -> false
        }
    }

    // At a screen edge the arrow key is handed to the app, so TV apps scroll their own lists.
    private fun dpadKey(code: Int, down: Boolean, repeat: Int): Boolean {
        if (!down) {
            if (passKeys.remove(code)) return false
            if (code == scrollKey) stopScrolling()
            dpad(code, false, 0)
            return true
        }
        if (code in passKeys) return false
        if (scrollMode) {
            if (repeat == 0) {
                stopScrolling()
                scrollKey = code
                scrollStep(code)
                handler.postDelayed(scrollRunnable, 450)
            }
            return true
        }
        if (Prefs.edgeScroll(this) && Prefs.edgeKeys(this) && atEdge(code)) {
            passKeys.add(code)
            when (code) {
                KeyEvent.KEYCODE_DPAD_UP -> kUp = false
                KeyEvent.KEYCODE_DPAD_DOWN -> kDown = false
                KeyEvent.KEYCODE_DPAD_LEFT -> kLeft = false
                KeyEvent.KEYCODE_DPAD_RIGHT -> kRight = false
            }
            if (!kUp && !kDown && !kLeft && !kRight) stopMoving()
            return false
        }
        dpad(code, true, repeat)
        return true
    }

    private fun dpad(code: Int, down: Boolean, repeat: Int) {
        var nx = 0f
        var ny = 0f
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> { kUp = down; ny = -1f }
            KeyEvent.KEYCODE_DPAD_DOWN -> { kDown = down; ny = 1f }
            KeyEvent.KEYCODE_DPAD_LEFT -> { kLeft = down; nx = -1f }
            KeyEvent.KEYCODE_DPAD_RIGHT -> { kRight = down; nx = 1f }
        }
        if (down) {
            if (repeat == 0 && !moving) move(nx, ny, 0)
            startMoving()
        } else if (!kUp && !kDown && !kLeft && !kRight) {
            stopMoving()
        }
    }

    private fun startMoving() {
        if (moving) return
        moving = true
        moveStart = SystemClock.uptimeMillis() + 150
        lastFrame = moveStart
        edgeSince = 0L
        handler.removeCallbacks(moveRunnable)
        handler.postDelayed(moveRunnable, 150)
    }

    private fun stopMoving() {
        moving = false
        handler.removeCallbacks(moveRunnable)
    }

    private fun holdOk() {
        centerHandled = true
        if (scrollMode) {
            changeScrollMode(false)
            longPress()
        } else {
            changeScrollMode(true)
        }
    }

    private fun changeScrollMode(on: Boolean) {
        scrollMode = on
        stopScrolling()
        stopMoving()
        kUp = false
        kDown = false
        kLeft = false
        kRight = false
        cursorView?.scrollMode = on
        touchCursor()
    }

    private fun stopScrolling() {
        scrollKey = 0
        handler.removeCallbacks(scrollRunnable)
    }

    private fun scrollStep(code: Int) {
        touchCursor()
        // A crash in a delayed task would switch the service off.
        try {
            when (code) {
                KeyEvent.KEYCODE_DPAD_UP -> edgeScroll(0f, 1f)
                KeyEvent.KEYCODE_DPAD_DOWN -> edgeScroll(0f, -1f)
                KeyEvent.KEYCODE_DPAD_LEFT -> edgeScroll(1f, 0f)
                KeyEvent.KEYCODE_DPAD_RIGHT -> edgeScroll(-1f, 0f)
            }
        } catch (e: Exception) {
        }
    }

    // At the screen edge while still pushing that way: scroll the page.
    private fun checkEdge(dx: Float, dy: Float, now: Long) {
        if (!Prefs.edgeScroll(this)) return
        val m = 3f * density
        var sx = 0f
        var sy = 0f
        if (dy > 0 && cy >= maxY - m) sy = -1f
        else if (dy < 0 && cy <= minY + m) sy = 1f
        if (dx > 0 && cx >= maxX - m) sx = -1f
        else if (dx < 0 && cx <= minX + m) sx = 1f
        if (sx == 0f && sy == 0f) {
            edgeSince = 0L
            return
        }
        if (edgeSince == 0L) edgeSince = now
        if (now - edgeSince >= 250 && now - lastEdge >= 700) {
            lastEdge = now
            edgeScroll(sx, sy)
        }
    }

    // Scrolls the list under the cursor directly; falls back to a swipe gesture.
    private fun edgeScroll(sx: Float, sy: Float) {
        if ((sx == 0f) != (sy == 0f)) {
            val id = when {
                sy < 0f -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id
                sy > 0f -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id
                sx < 0f -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT.id
                else -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT.id
            }
            val root = rootInActiveWindow
            if (root != null) {
                val n = findScrollable(root, cx.toInt(), cy.toInt(), id)
                if (n != null && n.performAction(id)) return
            }
        }
        val ox = if (sx != 0f) screenW * 0.5f else cx.coerceIn(screenW * 0.15f, screenW * 0.85f)
        val oy = if (sy != 0f) screenH * 0.5f else cy.coerceIn(screenH * 0.2f, screenH * 0.8f)
        scrollAt(ox, oy, sx, sy)
    }

    private fun findScrollable(root: AccessibilityNodeInfo, x: Int, y: Int, actionId: Int): AccessibilityNodeInfo? {
        var best: AccessibilityNodeInfo? = null
        var bestArea = Long.MAX_VALUE
        val stack = ArrayList<AccessibilityNodeInfo>()
        stack.add(root)
        val r = Rect()
        while (stack.isNotEmpty()) {
            val n = stack.removeAt(stack.size - 1)
            n.getBoundsInScreen(r)
            val inside = r.contains(x, y)
            if (!inside && !r.isEmpty) continue
            if (inside && n.isVisibleToUser && n.actionList.any { it.id == actionId }) {
                val area = r.width().toLong() * r.height().toLong()
                if (area < bestArea) {
                    best = n
                    bestArea = area
                }
            }
            for (i in 0 until n.childCount) {
                val c = n.getChild(i)
                if (c != null) stack.add(c)
            }
        }
        return best
    }

    // ---------- cursor overlay ----------

    private fun updateScreenSize() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.maximumWindowMetrics.bounds
            screenW = b.width()
            screenH = b.height()
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            screenW = dm.widthPixels
            screenH = dm.heightPixels
        }
    }

    private fun activate() {
        updateScreenSize()
        sizePx = (Prefs.sizeDp[Prefs.sizeIndex(this)] * density).toInt()
        val styleIdx = Prefs.styleIndex(this)
        hotX = CursorView.hotX(styleIdx)
        hotY = CursorView.hotY(styleIdx)
        // keep the whole cursor picture on screen (plus the user's edge margin)
        val box = CursorView.box(styleIdx)
        val mg = Prefs.marginDp[Prefs.marginIndex(this)] * density
        minX = mg + (hotX - box[0]) * sizePx
        maxX = screenW - 1f - mg - (box[2] - hotX) * sizePx
        minY = mg + (hotY - box[1]) * sizePx
        maxY = screenH - 1f - mg - (box[3] - hotY) * sizePx
        active = true
        if (cursorView == null) {
            if (cx == 0f && cy == 0f) {
                cx = screenW / 2f
                cy = screenH / 2f
            }
            cx = cx.coerceIn(minX, maxX)
            cy = cy.coerceIn(minY, maxY)
            val view = CursorView(this, sizePx, styleIdx, Prefs.colors[Prefs.colorIndex(this)])
            val params = WindowManager.LayoutParams(
                sizePx,
                sizePx,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            )
            params.gravity = Gravity.TOP or Gravity.START
            params.x = (cx - sizePx * hotX).toInt()
            params.y = (cy - sizePx * hotY).toInt()
            cursorView = view
            lp = params
            try {
                wm.addView(view, params)
                added = true
            } catch (e: Exception) {
                added = false
                cursorView = null
                active = false
                return
            }
        }
        markRecording()
        touchCursor()
        hideBox()
    }

    private fun deactivate() {
        spotCursor = false
        active = false
        stopMoving()
        passKeys.clear()
        stopScrolling()
        handler.removeCallbacks(holdRunnable)
        scrollMode = false
        centerPressed = false
        kUp = false
        kDown = false
        kLeft = false
        kRight = false
        handler.removeCallbacks(hideRunnable)
        val v = cursorView
        if (v != null && added) {
            try {
                wm.removeView(v)
            } catch (e: Exception) {
            }
        }
        cursorView = null
        added = false
        requestBox()
    }

    // ---------- focus box ----------

    // Not restarted while one is waiting, so the box keeps following a moving cursor.
    private fun requestBox() {
        if (boxPending) return
        boxPending = true
        handler.postDelayed(boxRunnable, 80)
    }

    private fun updateBox() {
        // only in D-pad mode: the cursor itself shows the place while it is on
        if (!Prefs.selectBox(this) || active) {
            hideBox()
            return
        }
        // stays away during a video and while full screen is being pressed
        if (videoOn() || macro?.fullRunning == true) {
            hideBox()
            return
        }
        val root = rootInActiveWindow
        if (!boxAllowed(root?.packageName?.toString())) {
            hideBox()
            return
        }
        updateScreenSize()
        var node = root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: selectedNode?.takeIf { it.refresh() }
        // a whole page or list can hold the focus: look for the real item inside it
        if (node != null && tooBig(node)) {
            node = focusedInside(node) ?: selectedNode?.takeIf { it.refresh() && !tooBig(it) }
        }
        val r = Rect()
        if (node != null && node.isVisibleToUser) node.getBoundsInScreen(r)
        if (r.isEmpty) hideBox() else showBox(r)
    }

    private fun toggleBox() {
        val on = !Prefs.selectBox(this)
        Prefs.setSelectBox(this, on)
        if (on) wakeBox() else hideBox()
        android.widget.Toast.makeText(this, if (on) "Focus box on" else "Focus box off", android.widget.Toast.LENGTH_SHORT).show()
    }

    // ---------- full screen pointer ----------

    // true while the cursor was brought back by itself and no key was pressed yet
    private var spotCursor = false
    private val pointerSteps = ArrayList<Runnable>()

    private fun pointerStep(delay: Long, step: () -> Unit) {
        val r = Runnable {
            try {
                step()
            } catch (e: Exception) {
            }
        }
        pointerSteps.add(r)
        handler.postDelayed(r, delay)
    }

    /** A video started: the box and the cursor both go away. */
    fun clearForVideo() {
        hideBox()
        if (active) deactivate()
    }

    /** Brings the cursor back exactly on a saved spot (parts of the screen size). */
    fun cursorToSpot(fx: Float, fy: Float) {
        if (!active) activate()
        if (!active) return
        spotCursor = true
        // not held inside the edge margin: the button can be near the edge
        cx = fx * screenW
        cy = fy * screenH
        place()
        // stays long enough to press OK by hand, then leaves
        handler.removeCallbacks(hideRunnable)
        handler.postDelayed(hideRunnable, 8000)
    }

    /** Cursor on the spot, then click it before the player hides its button. */
    fun pointAndTap(fx: Float, fy: Float) {
        cursorToSpot(fx, fy)
        updateScreenSize()
        val x = fx * screenW
        val y = fy * screenH
        pointerStep(200) { tap(x, y, 60) }
        // again in case the first tap only showed the controls
        pointerStep(900) { tap(x, y, 60) }
    }

    /** Cancels waiting clicks; also removes a cursor the user has not touched. */
    fun hidePointer() {
        for (r in pointerSteps) handler.removeCallbacks(r)
        pointerSteps.clear()
        if (spotCursor) deactivate()
    }

    // a remote key: the cursor is now the user's, so no more auto clicks
    private fun takeOver() {
        if (!spotCursor) return
        spotCursor = false
        for (r in pointerSteps) handler.removeCallbacks(r)
        pointerSteps.clear()
        macro?.stopFull()
        touchCursor()
        markRecording()
    }

    private fun boxAllowed(pkg: String?): Boolean {
        if (pkg == null) return false
        return when (Prefs.boxScope(this)) {
            1 -> true
            // phone app: opens from a phone icon but has no Android TV icon
            2 -> packageManager.getLeanbackLaunchIntentForPackage(pkg) == null &&
                packageManager.getLaunchIntentForPackage(pkg) != null
            3 -> packageManager.getLeanbackLaunchIntentForPackage(pkg) != null
            else -> pkg in Prefs.boxApps(this)
        }
    }

    private fun tooBig(n: AccessibilityNodeInfo): Boolean {
        val r = Rect()
        n.getBoundsInScreen(r)
        val wide = r.width() > screenW * 0.9f && r.height() > screenH * 0.35f
        return wide || r.width().toFloat() * r.height() > screenW.toFloat() * screenH * 0.45f
    }

    /** Smallest focused or selected item inside a large container. */
    private fun focusedInside(top: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var best: AccessibilityNodeInfo? = null
        var bestArea = Long.MAX_VALUE
        val stack = ArrayList<AccessibilityNodeInfo>()
        stack.add(top)
        val r = Rect()
        var seen = 0
        while (stack.isNotEmpty() && seen < 600) {
            val n = stack.removeAt(stack.size - 1)
            seen++
            if (n !== top && (n.isFocused || n.isAccessibilityFocused || n.isSelected) &&
                n.isVisibleToUser && !tooBig(n)
            ) {
                n.getBoundsInScreen(r)
                val area = r.width().toLong() * r.height().toLong()
                if (area > 0 && area < bestArea) {
                    best = n
                    bestArea = area
                }
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { stack.add(it) }
        }
        return best
    }

    private fun tooWide(ratio: Float): Boolean = ratio > 1.6f || ratio < 0.6f

    private fun wakeBox() {
        boxAt.setEmpty()
        boxExpired = false
        requestBox()
    }

    private fun showBox(r: Rect) {
        val moved = r != boxAt
        // timed out and the focus has not moved: stay hidden
        if (!moved && boxExpired) return
        val pad = (4 * density).toInt()
        val old = boxView
        val view = old ?: HighlightView(this)
        val p = boxLp ?: WindowManager.LayoutParams(
            0,
            0,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).also { it.gravity = Gravity.TOP or Gravity.START }
        // auto: small square items (round app icons) get a circle
        val ratio = r.width().toFloat() / r.height()
        val circle = when (Prefs.boxShape(this)) {
            1 -> false
            2 -> !tooWide(ratio)
            else -> ratio in 0.85f..1.18f && r.height() < screenH * 0.25f
        }
        view.circle = circle
        view.lineDp = Prefs.boxLine(this)
        view.color = Prefs.colors[Prefs.boxColorIndex(this)]
        val side = maxOf(r.width(), r.height())
        val w = if (circle) side else r.width()
        val h = if (circle) side else r.height()
        p.x = r.centerX() - w / 2 - pad
        p.y = r.centerY() - h / 2 - pad
        p.width = w + 2 * pad
        p.height = h + 2 * pad
        if (old == null) {
            wm.addView(view, p)
            boxView = view
            boxLp = p
        } else {
            wm.updateViewLayout(view, p)
        }
        view.visibility = View.VISIBLE
        if (moved) {
            boxAt.set(r)
            boxExpired = false
            handler.removeCallbacks(boxHideRunnable)
            val hideAfter = Prefs.hideMs[Prefs.boxHideIndex(this)]
            if (hideAfter > 0) handler.postDelayed(boxHideRunnable, hideAfter)
        }
    }

    fun hideBox() {
        handler.removeCallbacks(boxHideRunnable)
        boxAt.setEmpty()
        boxExpired = false
        boxView?.visibility = View.INVISIBLE
    }

    private fun removeBox() {
        handler.removeCallbacks(boxRunnable)
        handler.removeCallbacks(boxHideRunnable)
        boxAt.setEmpty()
        boxExpired = false
        boxPending = false
        boxView?.let {
            try {
                wm.removeView(it)
            } catch (e: Exception) {
            }
        }
        boxView = null
        boxLp = null
        selectedNode = null
    }

    private fun place() {
        val v = cursorView ?: return
        val p = lp ?: return
        if (!added) return
        // the hand shown while recording or running has its own fingertip
        val hand = (cursorView?.mark ?: 0) != 0
        val nx = (cx - sizePx * (if (hand) CursorView.hotX(4) else hotX)).toInt()
        val ny = (cy - sizePx * (if (hand) CursorView.hotY(4) else hotY)).toInt()
        if (nx == p.x && ny == p.y) return
        p.x = nx
        p.y = ny
        try {
            wm.updateViewLayout(v, p)
        } catch (e: Exception) {
        }
    }

    private fun touchCursor() {
        cursorView?.visibility = View.VISIBLE
        handler.removeCallbacks(hideRunnable)
        val hideAfter = Prefs.hideMs[Prefs.hideIndex(this)]
        if (hideAfter > 0 && !scrollMode) handler.postDelayed(hideRunnable, hideAfter)
    }

    private fun move(dx: Float, dy: Float, repeat: Int) {
        val base = if (Prefs.accel(this)) 8f + minOf(repeat, 25) * 1.5f else 14f
        val step = base * density * Prefs.speed(this)
        cx = (cx + dx * step).coerceIn(minX, maxX)
        cy = (cy + dy * step).coerceIn(minY, maxY)
        place()
        touchCursor()
    }

    // ---------- clicking and scrolling ----------

    private fun click() {
        touchCursor()
        val x = cx
        val y = cy
        // during a video, or while setting up full screen, press exactly under the cursor
        if (Prefs.fullRec(this) || videoOn()) {
            if (Prefs.fullRec(this)) macro?.markFullAt(x, y)
            tap(x, y, 60)
            return
        }
        when (Prefs.clickMode(this)) {
            Prefs.MODE_GESTURE -> tap(x, y, 60)
            Prefs.MODE_DIRECT -> clickNode(x, y)
            else -> if (!clickNode(x, y)) tap(x, y, 60)
        }
    }

    private fun longPress() {
        touchCursor()
        tap(cx, cy, 700)
    }

    private fun tap(x: Float, y: Float, duration: Long) {
        val p = Path()
        p.moveTo(x, y)
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, duration))
            .build()
        dispatchGesture(g, null, null)
    }

    // dirX / dirY = direction the finger moves
    private fun scroll(dirX: Float, dirY: Float) {
        touchCursor()
        scrollAt(cx, cy, dirX, dirY)
    }

    private fun scrollAt(ox: Float, oy: Float, dirX: Float, dirY: Float) {
        val dist = minOf(screenW, screenH) * 0.35f
        val sx = (ox - dirX * dist / 2).coerceIn(1f, screenW - 1f)
        val sy = (oy - dirY * dist / 2).coerceIn(1f, screenH - 1f)
        val ex = (ox + dirX * dist / 2).coerceIn(1f, screenW - 1f)
        val ey = (oy + dirY * dist / 2).coerceIn(1f, screenH - 1f)
        val p = Path()
        p.moveTo(sx, sy)
        p.lineTo(ex, ey)
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, 350))
            .build()
        dispatchGesture(g, null, null)
    }

    private fun clickNode(x: Float, y: Float): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = findClickable(root, x.toInt(), y.toInt()) ?: return false
        return target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun findClickable(root: AccessibilityNodeInfo, x: Int, y: Int): AccessibilityNodeInfo? {
        var best: AccessibilityNodeInfo? = null
        var bestArea = Long.MAX_VALUE
        val stack = ArrayList<AccessibilityNodeInfo>()
        stack.add(root)
        val r = Rect()
        while (stack.isNotEmpty()) {
            val n = stack.removeAt(stack.size - 1)
            n.getBoundsInScreen(r)
            val inside = r.contains(x, y)
            if (!inside && !r.isEmpty) continue
            if (inside && n.isClickable && n.isEnabled && n.isVisibleToUser) {
                val area = r.width().toLong() * r.height().toLong()
                if (area < bestArea) {
                    best = n
                    bestArea = area
                }
            }
            for (i in 0 until n.childCount) {
                val c = n.getChild(i)
                if (c != null) stack.add(c)
            }
        }
        return best
    }
}
