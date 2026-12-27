package com.tvcursor

import android.content.Context
import android.graphics.Color
import android.view.KeyEvent

object Prefs {
    const val MODE_SMART = 0
    const val MODE_GESTURE = 1
    const val MODE_DIRECT = 2

    val modeNames = listOf(
        "Smart (direct click, then tap)",
        "Tap gesture only",
        "Direct click only"
    )

    val modeTitles = listOf("Smart", "Tap gesture only", "Direct click only")
    val modeInfo = listOf(
        "Tries a direct click first, then a tap. Best for most apps.",
        "Always sends a screen tap where the cursor is.",
        "Only clicks the item under the cursor. No tap."
    )

    const val SPEED_MIN = 0.25f
    const val SPEED_MAX = 8f
    const val SPEED_STEP = 0.25f

    val sizeNames = listOf("Small", "Medium", "Large", "Extra large")
    val sizeDp = listOf(28, 36, 48, 64)

    val hideNames = listOf("3 sec", "6 sec", "15 sec", "Never")
    val hideMs = listOf(3000L, 6000L, 15000L, 0L)

    val styleNames = listOf("Arrow", "Dot", "Ring", "Cross", "Hand")
    val colorNames = listOf("White", "Yellow", "Green", "Cyan", "Red", "Black")
    val colors = listOf(
        Color.WHITE, Color.parseColor("#FFD84D"), Color.parseColor("#3DDC84"),
        Color.parseColor("#00E5FF"), Color.parseColor("#FF5C5C"), Color.BLACK
    )

    val marginNames = listOf("None", "Small", "Medium", "Large")
    val marginDp = listOf(0, 16, 32, 64)

    private fun sp(c: Context) = c.getSharedPreferences("tvcursor", Context.MODE_PRIVATE)

    fun toggleKey(c: Context): Int = sp(c).getInt("toggle_key", KeyEvent.KEYCODE_INFO)
    fun setToggleKey(c: Context, key: Int) = sp(c).edit().putInt("toggle_key", key).apply()

    // remote key that turns the focus box on or off (0 = none)
    fun boxKey(c: Context): Int = sp(c).getInt("box_key", 0)
    fun setBoxKey(c: Context, key: Int) = sp(c).edit().putInt("box_key", key).apply()

    fun clickMode(c: Context): Int = sp(c).getInt("click_mode", MODE_SMART)
    fun setClickMode(c: Context, mode: Int) = sp(c).edit().putInt("click_mode", mode).apply()

    fun speed(c: Context): Float = sp(c).getFloat("speed", 1f).coerceIn(SPEED_MIN, SPEED_MAX)
    fun setSpeed(c: Context, v: Float) =
        sp(c).edit().putFloat("speed", v.coerceIn(SPEED_MIN, SPEED_MAX)).apply()
    fun speedLabel(v: Float): String = (Math.round(v * 100) / 100.0).toString() + "x"

    fun sizeIndex(c: Context): Int = sp(c).getInt("size_idx", 1).coerceIn(0, sizeDp.size - 1)
    fun setSizeIndex(c: Context, i: Int) = sp(c).edit().putInt("size_idx", i).apply()

    fun hideIndex(c: Context): Int = sp(c).getInt("hide_idx", 1).coerceIn(0, hideMs.size - 1)
    fun setHideIndex(c: Context, i: Int) = sp(c).edit().putInt("hide_idx", i).apply()

    fun styleIndex(c: Context): Int = sp(c).getInt("style_idx", 0).coerceIn(0, styleNames.size - 1)
    fun setStyleIndex(c: Context, i: Int) = sp(c).edit().putInt("style_idx", i).apply()

    fun colorIndex(c: Context): Int = sp(c).getInt("color_idx", 0).coerceIn(0, colors.size - 1)
    fun setColorIndex(c: Context, i: Int) = sp(c).edit().putInt("color_idx", i).apply()

    fun marginIndex(c: Context): Int = sp(c).getInt("margin_idx", 0).coerceIn(0, marginDp.size - 1)
    fun setMarginIndex(c: Context, i: Int) = sp(c).edit().putInt("margin_idx", i).apply()

    fun edgeKeys(c: Context): Boolean = sp(c).getBoolean("edge_keys", true)
    fun setEdgeKeys(c: Context, on: Boolean) = sp(c).edit().putBoolean("edge_keys", on).apply()

    fun edgeScroll(c: Context): Boolean = sp(c).getBoolean("edge_scroll", true)
    fun setEdgeScroll(c: Context, on: Boolean) = sp(c).edit().putBoolean("edge_scroll", on).apply()

    fun accel(c: Context): Boolean = sp(c).getBoolean("accel", true)
    fun setAccel(c: Context, on: Boolean) = sp(c).edit().putBoolean("accel", on).apply()

    fun selectBox(c: Context): Boolean = sp(c).getBoolean("select_box", false)
    fun setSelectBox(c: Context, on: Boolean) = sp(c).edit().putBoolean("select_box", on).apply()

    fun boxApps(c: Context): Set<String> = sp(c).getStringSet("box_apps", null)?.toSet() ?: emptySet()
    fun setBoxApps(c: Context, apps: Set<String>) = sp(c).edit().putStringSet("box_apps", apps).apply()

    // where the box shows: 0 chosen apps, 1 all apps, 2 phone apps (no TV version), 3 Android TV apps
    val boxScopeNames = listOf("Specific apps", "All apps", "Phone apps", "Android TV apps")
    fun boxScope(c: Context): Int = sp(c).getInt("box_scope", 2).coerceIn(0, boxScopeNames.size - 1)
    fun setBoxScope(c: Context, i: Int) = sp(c).edit().putInt("box_scope", i).apply()

    // when the box hides, same list as the cursor; default 15 sec
    fun boxHideIndex(c: Context): Int = sp(c).getInt("box_hide_idx", 2).coerceIn(0, hideMs.size - 1)
    fun setBoxHideIndex(c: Context, i: Int) = sp(c).edit().putInt("box_hide_idx", i).apply()

    // auto steps: package name -> list of recorded presses
    fun macros(c: Context): org.json.JSONObject = try {
        org.json.JSONObject(sp(c).getString("macros", "{}") ?: "{}")
    } catch (e: org.json.JSONException) {
        org.json.JSONObject()
    }
    fun setMacros(c: Context, m: org.json.JSONObject) = sp(c).edit().putString("macros", m.toString()).apply()

    fun stepsOn(c: Context): Boolean = sp(c).getBoolean("steps_on", true)
    fun setStepsOn(c: Context, on: Boolean) = sp(c).edit().putBoolean("steps_on", on).apply()
    fun fullOn(c: Context): Boolean = sp(c).getBoolean("full_on", false)
    fun setFullOn(c: Context, on: Boolean) = sp(c).edit().putBoolean("full_on", on).apply()

    // wait between moves while an arrow key is held, in ms (0 = as fast as the remote)
    fun moveGap(c: Context): Int = sp(c).getInt("move_gap", 200).coerceIn(0, 800)
    fun setMoveGap(c: Context, v: Int) = sp(c).edit().putInt("move_gap", v.coerceIn(0, 800)).apply()

    // wait after one auto step before the next, in seconds
    fun stepGap(c: Context): Int = sp(c).getInt("step_gap", 3).coerceIn(1, 15)
    fun setStepGap(c: Context, v: Int) = sp(c).edit().putInt("step_gap", v.coerceIn(1, 15)).apply()

    // thickness of the selection box line, in dp
    fun boxLine(c: Context): Int = sp(c).getInt("box_line", 5).coerceIn(1, 14)
    fun setBoxLine(c: Context, v: Int) = sp(c).edit().putInt("box_line", v.coerceIn(1, 14)).apply()

    // auto full screen: package name -> the recorded button
    fun fullButtons(c: Context): org.json.JSONObject = try {
        org.json.JSONObject(sp(c).getString("full_buttons", "{}") ?: "{}")
    } catch (e: org.json.JSONException) {
        org.json.JSONObject()
    }
    fun setFullButtons(c: Context, m: org.json.JSONObject) = sp(c).edit().putString("full_buttons", m.toString()).apply()

    // true while the next press is saved as the full screen button
    fun fullRec(c: Context): Boolean = sp(c).getBoolean("full_rec", false)
    fun setFullRec(c: Context, on: Boolean) = sp(c).edit().putBoolean("full_rec", on).apply()

    // the app being recorded, empty when not recording
    fun recordPkg(c: Context): String = sp(c).getString("rec_pkg", "") ?: ""
    fun setRecordPkg(c: Context, pkg: String) = sp(c).edit().putString("rec_pkg", pkg).apply()

    // box shape: 0 auto, 1 rectangle, 2 circle
    val boxShapeNames = listOf("Auto", "Rectangle", "Circle")
    fun boxShape(c: Context): Int = sp(c).getInt("box_shape", 0).coerceIn(0, boxShapeNames.size - 1)
    fun setBoxShape(c: Context, i: Int) = sp(c).edit().putInt("box_shape", i).apply()

    // box colour, same list as the cursor; default Cyan
    fun boxColorIndex(c: Context): Int = sp(c).getInt("box_color", 3).coerceIn(0, colors.size - 1)
    fun setBoxColorIndex(c: Context, i: Int) = sp(c).edit().putInt("box_color", i).apply()

    fun autoUpdate(c: Context): Boolean = sp(c).getBoolean("auto_update", true)
    fun setAutoUpdate(c: Context, on: Boolean) = sp(c).edit().putBoolean("auto_update", on).apply()
}
