package com.tvcursor

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

/** Records the items pressed in one app and presses them again each time that app opens. */
class Macro(private val service: AccessibilityService, private val tap: (Float, Float) -> Unit) {

    private val handler = Handler(Looper.getMainLooper())
    private var lastApp = ""

    // recording
    private var recPkg = ""
    private var recSeen = false
    private var recSteps = JSONArray()

    // replay
    private var steps: JSONArray? = null
    private var playPkg = ""
    private var index = 0
    private var since = 0L

    private val playRunnable = object : Runnable {
        override fun run() {
            // A crash in a delayed task would switch the service off.
            try {
                playStep()
            } catch (e: Exception) {
                stopPlay()
            }
        }
    }

    fun onEvent(event: AccessibilityEvent) {
        val wanted = Prefs.recordPkg(service)
        if (wanted != recPkg) {
            recPkg = wanted
            recSeen = false
            recSteps = JSONArray()
            if (wanted.isNotEmpty()) stopPlay()
        }
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            if (recPkg.isNotEmpty() && event.packageName?.toString() == recPkg) record(event)
            return
        }
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = service.rootInActiveWindow?.packageName?.toString() ?: return
        // the status bar and keyboards do not count as leaving the app
        if (pkg == "com.android.systemui" || pkg.contains("inputmethod") || pkg.contains("keyboard")) return
        if (recPkg.isNotEmpty()) {
            if (pkg == recPkg) recSeen = true
            else if (recSeen && pkg == service.packageName) saveRecording()
        }
        if (pkg == lastApp) return
        lastApp = pkg
        stopPlay()
        if (recPkg.isNotEmpty()) return
        val saved = Prefs.macros(service).optJSONArray(pkg) ?: return
        steps = saved
        if (!Prefs.stepsOn(service)) return
        playPkg = pkg
        index = 0
        since = SystemClock.uptimeMillis()
        handler.postDelayed(playRunnable, 1500)
        (service as? CursorService)?.markRecording()
    }

    fun stopPlay() {
        steps = null
        handler.removeCallbacks(playRunnable)
        (service as? CursorService)?.markRecording()
    }

    /** Starts recording in the app on screen, or saves the recording that is running. */
    fun toggleRecord(): Boolean {
        val wanted = Prefs.recordPkg(service)
        if (wanted.isNotEmpty()) {
            if (wanted != recPkg) {
                recPkg = wanted
                recSteps = JSONArray()
            }
            saveRecording(false)
            return false
        }
        val pkg = service.rootInActiveWindow?.packageName?.toString()
        if (!Prefs.stepsOn(service)) {
            toast("Auto steps is off. Turn it on in TV Cursor")
            return false
        }
        if (pkg == null || pkg == service.packageName || pkg == "com.android.systemui") {
            toast("Open an app first, then hold to record")
            return false
        }
        stopPlay()
        Prefs.setRecordPkg(service, pkg)
        recPkg = pkg
        recSeen = true
        recSteps = JSONArray()
        lastApp = pkg
        toast("● Recording started. Click your buttons, then hold 3 sec to stop.")
        return true
    }

    private fun record(event: AccessibilityEvent) {
        if (recSteps.length() >= 50) {
            toast("50 steps is the limit. Hold the on/off key to save.")
            return
        }
        recSeen = true
        val node = event.source
        var text = node?.let { textOf(it) } ?: ""
        if (text.isEmpty()) {
            text = event.contentDescription?.toString()
                ?: event.text.firstOrNull()?.toString() ?: ""
        }
        val id = node?.viewIdResourceName ?: ""
        val r = Rect()
        node?.getBoundsInScreen(r)
        if (text.isEmpty() && id.isEmpty() && r.isEmpty) return
        val m = service.resources.displayMetrics
        val step = JSONObject()
            .put("text", text.trim())
            .put("id", id)
            .put("x", if (r.isEmpty) -1.0 else r.exactCenterX() / m.widthPixels.toDouble())
            .put("y", if (r.isEmpty) -1.0 else r.exactCenterY() / m.heightPixels.toDouble())
        if (Prefs.fullRec(service)) return
        recSteps.put(step)
        toast("Step " + recSteps.length() + " recorded" + if (text.isEmpty()) "" else ": " + text.trim())
    }

    private fun endFullRec() {
        Prefs.setFullRec(service, false)
        Prefs.setRecordPkg(service, "")
        recPkg = ""
    }

    private var fullPkg = ""
    private var markX = -1f
    private var markY = -1f

    fun markFullAt(x: Float, y: Float) {
        markX = x
        markY = y
    }

    // which colour the hand cursor has
    val fullRunning: Boolean
        get() = fullActive
    val stepsRunning: Boolean
        get() = steps != null && Prefs.stepsOn(service)
    private var fullActive = false

    /** Double press: set up auto full screen here (returns true), or turn it off. */
    fun toggleFullSetup(): Boolean {
        if (Prefs.fullRec(service)) {
            if (markX >= 0) {
                val dm = service.resources.displayMetrics
                val step = JSONObject().put("x", (markX / dm.widthPixels).toDouble())
                    .put("y", (markY / dm.heightPixels).toDouble())
                Prefs.setFullButtons(service, Prefs.fullButtons(service).put(recPkg.ifEmpty { Prefs.recordPkg(service) }, step))
                toast("■ Recording stopped. Auto full screen saved")
            } else {
                toast("■ Recording stopped. No button was clicked")
            }
            endFullRec()
            return false
        }
        if (Prefs.recordPkg(service).isNotEmpty()) {
            toast("Stop auto steps first: hold 3 sec")
            return false
        }
        val pkg = service.rootInActiveWindow?.packageName?.toString()
        if (pkg == null || pkg == service.packageName || pkg == "com.android.systemui") return false
        stopFull()
        val all = Prefs.fullButtons(service)
        if (all.has(pkg)) {
            all.remove(pkg)
            Prefs.setFullButtons(service, all)
            toast("Auto full screen removed for this app")
            return false
        }
        stopPlay()
        markX = -1f
        Prefs.setFullRec(service, true)
        Prefs.setRecordPkg(service, pkg)
        recPkg = pkg
        recSeen = true
        recSteps = JSONArray()
        lastApp = pkg
        toast("● Recording started. Click ⛶, then press the key twice to save")
        return true
    }

    private var fullSince = 0L
    private var spotShown = false

    private val fullRunnable = object : Runnable {
        override fun run() {
            try {
                if (!pressFull() && SystemClock.uptimeMillis() - fullSince < 8000) {
                    handler.postDelayed(this, 500)
                } else {
                    fullActive = false
                    (service as? CursorService)?.markRecording()
                }
            } catch (e: Exception) {
            }
        }
    }

    /** Called when sound from a video or song starts. */
    fun onPlaybackStarted(): Boolean {
        if (!Prefs.fullOn(service) || Prefs.recordPkg(service).isNotEmpty()) return false
        stopFull()
        fullPkg = service.rootInActiveWindow?.packageName?.toString() ?: return false
        if (!Prefs.fullButtons(service).has(fullPkg)) return false
        fullSince = SystemClock.uptimeMillis()
        fullActive = true
        // the focus box and the cursor go away before anything is pressed
        (service as? CursorService)?.clearForVideo()
        spotShown = false
        (service as? CursorService)?.markRecording()
        handler.postDelayed(fullRunnable, 300)
        return true
    }

    fun stopFull() {
        handler.removeCallbacks(fullRunnable)
        fullActive = false
        (service as? CursorService)?.hidePointer()
    }

    // Presses only a button found where it was recorded. In full screen it has moved,
    // so pause and play do not switch full screen off again.
    private fun pressFull(): Boolean {
        val root = service.rootInActiveWindow ?: return false
        if (root.packageName?.toString() != fullPkg) return false
        val step = Prefs.fullButtons(service).optJSONObject(fullPkg) ?: return true
        val m = service.resources.displayMetrics
        val x = step.optDouble("x", -1.0) * m.widthPixels
        val y = step.optDouble("y", -1.0) * m.heightPixels
        if (step.optString("text").isEmpty() && step.optString("id").isEmpty() && x >= 0) {
            toast("Full screen: tapping the saved spot")
            (service as? CursorService)?.pointAndTap(
                step.optDouble("x").toFloat(), step.optDouble("y").toFloat()
            )
            return true
        }
        // a named button: show the cursor there too, so OK works if the auto press fails
        if (x >= 0 && !spotShown) {
            spotShown = true
            (service as? CursorService)?.cursorToSpot(
                step.optDouble("x").toFloat(), step.optDouble("y").toFloat()
            )
        }
        val max = 0.06 * m.widthPixels
        val r = Rect()
        fun near(n: AccessibilityNodeInfo): Boolean {
            n.getBoundsInScreen(r)
            return Math.hypot(r.exactCenterX() - x, r.exactCenterY() - y) < max
        }
        var node = find(root, step)
        if (node == null && step.optString("text").isEmpty() && step.optString("id").isEmpty()) {
            // an icon with no name: a button at the same place
            val queue = arrayListOf(root)
            var i = 0
            while (i < queue.size && i < 1500 && node == null) {
                val n = queue[i++]
                if (n.isClickable && n.isVisibleToUser && near(n)) node = n
                for (k in 0 until n.childCount) n.getChild(k)?.let { queue.add(it) }
            }
        }
        val found = node ?: return false
        if (!near(found)) return false
        press(found)
        return true
    }

    private fun saveRecording(openSettings: Boolean = true) {
        if (Prefs.fullRec(service)) {
            endFullRec()
            toast("■ Recording stopped. Full screen setup cancelled")
            return
        }
        if (recSteps.length() > 0) {
            Prefs.setMacros(service, Prefs.macros(service).put(recPkg, recSteps))
            toast("■ Recording stopped. Saved " + recSteps.length() + " steps")
        } else {
            toast("■ Recording stopped. Nothing recorded, old steps kept")
        }
        Prefs.setRecordPkg(service, "")
        recPkg = ""
        if (!openSettings) return
        // come back to the settings screen with the new list
        service.startActivity(
            Intent(service, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    // own text, or the first text inside (buttons are often a box around a label)
    private fun textOf(top: AccessibilityNodeInfo): String {
        val queue = ArrayList<AccessibilityNodeInfo>()
        queue.add(top)
        var i = 0
        while (i < queue.size && i < 40) {
            val n = queue[i++]
            val s = (n.text ?: n.contentDescription)?.toString()?.trim()
            if (!s.isNullOrEmpty()) return s
            for (c in 0 until n.childCount) n.getChild(c)?.let { queue.add(it) }
        }
        return ""
    }

    private fun playStep() {
        val list = steps ?: return
        val root = service.rootInActiveWindow
        if (root == null || root.packageName?.toString() != playPkg) {
            retry(list)
            return
        }
        val step = list.getJSONObject(index)
        val node = find(root, step)
        if (node != null) {
            press(node)
            next(list)
            return
        }
        // an icon with no name: press the same place after a short wait
        val x = step.optDouble("x", -1.0)
        if (step.optString("text").isEmpty() && x >= 0 && SystemClock.uptimeMillis() - since > 5000) {
            val m = service.resources.displayMetrics
            tap((x * m.widthPixels).toFloat(), (step.optDouble("y") * m.heightPixels).toFloat())
            next(list)
            return
        }
        retry(list)
    }

    private fun retry(list: JSONArray) {
        if (SystemClock.uptimeMillis() - since > 15000) {
            val name = list.getJSONObject(index).optString("text")
            toast("Auto steps stopped at step " + (index + 1) + if (name.isEmpty()) "" else ": " + name)
            stopPlay()
        } else {
            handler.postDelayed(playRunnable, 500)
        }
    }

    private fun next(list: JSONArray) {
        index++
        since = SystemClock.uptimeMillis()
        if (index >= list.length()) stopPlay() else handler.postDelayed(playRunnable, Prefs.stepGap(service) * 1000L)
    }

    // Same text (or same view id when there is no text), nearest to where it was recorded.
    private fun find(root: AccessibilityNodeInfo, step: JSONObject): AccessibilityNodeInfo? {
        val text = step.optString("text")
        val id = step.optString("id")
        if (text.isEmpty() && id.isEmpty()) return null
        val m = service.resources.displayMetrics
        val x = step.optDouble("x", -1.0) * m.widthPixels
        val y = step.optDouble("y", -1.0) * m.heightPixels
        var best: AccessibilityNodeInfo? = null
        var bestScore = Double.MAX_VALUE
        val stack = ArrayList<AccessibilityNodeInfo>()
        stack.add(root)
        val r = Rect()
        var seen = 0
        while (stack.isNotEmpty() && seen < 1500) {
            val n = stack.removeAt(stack.size - 1)
            seen++
            val s = (n.text ?: n.contentDescription)?.toString()?.trim()
            val match = if (text.isEmpty()) n.viewIdResourceName == id else text.equals(s, true)
            if (match && n.isVisibleToUser) {
                n.getBoundsInScreen(r)
                var score = if (x < 0) 0.0 else Math.hypot(r.exactCenterX() - x, r.exactCenterY() - y)
                if (id.isNotEmpty() && n.viewIdResourceName != id) score += 200.0
                if (score < bestScore) {
                    best = n
                    bestScore = score
                }
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { stack.add(it) }
        }
        return best
    }

    private fun press(node: AccessibilityNodeInfo) {
        val r = Rect()
        node.getBoundsInScreen(r)
        var n: AccessibilityNodeInfo? = node
        var up = 0
        while (n != null && !n.isClickable && up < 4) {
            n = n.parent
            up++
        }
        if (n == null || !n.isClickable || !n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            tap(r.exactCenterX(), r.exactCenterY())
        }
    }

    private fun toast(s: String) = Toast.makeText(service, s, Toast.LENGTH_LONG).show()
}
