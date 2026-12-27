package com.tvcursor

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private var learning = false
    private lateinit var status: TextView
    private lateinit var keyBtn: Button
    private lateinit var fixMsg: TextView
    private lateinit var summary: TextView
    private lateinit var updCard: LinearLayout
    private lateinit var updTxt: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        val pad = Ui.dp(this, 28)
        root.setPadding(pad, pad, pad, pad)

        root.addView(Ui.label(this, "TV Cursor", 32f, Ui.TEXT, true))
        root.addView(Ui.label(this, "A mouse cursor for your TV, moved with the remote.", 14f, Ui.SUB))

        // shown only when a new version is out
        updCard = Ui.card(this)
        updCard.background = Ui.shape(this, Ui.PICKED, 16, 2, Ui.ACCENT)
        updTxt = Ui.label(this, "", 16f, Ui.TEXT, true)
        updCard.addView(updTxt)
        updCard.addView(Ui.button(this, "Open Updates", true) { openSettings() }, Ui.lp(this, 10))
        updCard.visibility = View.GONE
        root.addView(updCard, Ui.lp(this, 16))

        boxCard = Ui.card(this)
        fillBoxCard()
        root.addView(boxCard, Ui.lp(this, 16))

        val setup = Ui.card(this)
        status = Ui.label(this, "", 18f, Ui.TEXT, true)
        setup.addView(status)
        setup.addView(Ui.button(this, "One click: enable service", true) { oneClick() }, Ui.lp(this, 12))
        fixMsg = Ui.label(this, "", 13f, Ui.SUB)
        setup.addView(fixMsg, Ui.lp(this, 8))
        setup.addView(
            Ui.button(this, "1. Open Accessibility settings", true) {
                try {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(this, "Open Settings > Accessibility manually", Toast.LENGTH_LONG).show()
                }
            },
            Ui.lp(this, 12)
        )
        keyBtn = Ui.button(this, "", false) {
            learningBox = false
            learning = true
            refresh()
        }
        setup.addView(keyBtn, Ui.lp(this, 10))
        root.addView(setup, Ui.lp(this, 16))

        val prefs = Ui.card(this)
        prefs.addView(Ui.label(this, "3. Settings", 18f, Ui.TEXT, true))
        summary = Ui.label(this, "", 14f, Ui.SUB)
        prefs.addView(summary)
        prefs.addView(
            Ui.button(this, "Open Settings (speed, click mode, updates)", false) { openSettings() },
            Ui.lp(this, 12)
        )
        root.addView(prefs, Ui.lp(this, 16))

        val help = Ui.card(this)
        help.addView(Ui.label(this, "How to use", 18f, Ui.TEXT, true))
        help.addView(
            Ui.label(
                this,
                "1. Turn TV Cursor ON in Accessibility.\n" +
                    "2. Press the toggle key anywhere to show or hide the cursor.\n" +
                    "3. Arrow keys move it. OK clicks. Hold OK for scroll mode: arrows scroll, OK exits, hold again for long press.\n" +
                    "4. RED / GREEN scroll up / down. YELLOW / BLUE scroll left / right.\n\n" +
                    "Cursor too slow? Raise the speed in Settings.\n" +
                    "If clicks do nothing, change the click mode in Settings.",
                15f, Ui.SUB
            ),
            Ui.lp(this, 8)
        )
        root.addView(help, Ui.lp(this, 16))

        Ui.page(this, root)
        refresh()

        val up = Updater(this)
        if (Prefs.autoUpdate(this) && up.repo.isNotEmpty()) {
            up.check { info, _ ->
                if (info != null) {
                    updTxt.text = "New version available: " + info.tag
                    updCard.visibility = View.VISIBLE
                }
            }
        }
    }

    private lateinit var boxCard: LinearLayout
    private lateinit var boxKeyBtn: android.widget.Button
    private var boxShown = false
    private var learningBox = false

    private fun fillBoxCard() {
        boxShown = Prefs.selectBox(this)
        boxCard.removeAllViews()
        boxCard.addView(
            Ui.toggle(
                this, "Focus box",
                "When the cursor is hidden, outlines what the remote has selected.", boxShown
            ) { on ->
                boxShown = on
                Prefs.setSelectBox(this, on)
            }
        )
        boxKeyBtn = Ui.button(this, "", false) {
            learning = false
            learningBox = true
            refresh()
        }
        boxCard.addView(boxKeyBtn, Ui.lp(this, 10))
    }

    // keeps the switch right when the remote key changes it while this screen is open
    private val boxWatch = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "select_box" && Prefs.selectBox(this) != boxShown) {
            fillBoxCard()
            refresh()
        }
    }

    override fun onPause() {
        getSharedPreferences("tvcursor", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(boxWatch)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (hasSecure() && !serviceOn()) enableService()
        getSharedPreferences("tvcursor", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(boxWatch)
        if (Prefs.selectBox(this) != boxShown) fillBoxCard()
        refresh()
    }

    private fun hasSecure(): Boolean =
        checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED

    private fun serviceOn(): Boolean = (Settings.Secure.getString(
        contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: "").contains(packageName)

    // Turns the cursor service on by itself. Needs the one-time ADB setup (see oneClick).
    private fun enableService(): Boolean {
        return try {
            val comp = "$packageName/com.tvcursor.CursorService"
            val cur = Settings.Secure.getString(
                contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: ""
            if (!cur.contains(comp)) {
                val v = if (cur.isEmpty()) comp else "$cur:$comp"
                Settings.Secure.putString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, v)
            }
            Settings.Secure.putInt(contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun oneClick() {
        if (!hasSecure()) {
            grantHere()
            return
        }
        if (enableService() && serviceOn()) {
            fixMsg.text = "Service enabled."
            val listeners = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: ""
            if (!listeners.contains("$packageName/")) grantHere()
        } else {
            grantHere()
        }
        refresh()
    }

    private var granting = false

    private val manualSteps = "Or, from a phone or PC with ADB, run these two lines, then press this button again:\n" +
        "pm grant com.tvcursor android.permission.WRITE_SECURE_SETTINGS\n" +
        "appops set com.tvcursor ACCESS_RESTRICTED_SETTINGS allow"

    // Runs the two ADB lines on this device itself, over its own network debugging port.
    private fun grantHere() {
        if (granting) return
        granting = true
        fixMsg.text = "Connecting to this device. Choose Allow if it asks..."
        Thread {
            val adb = Adb(applicationContext)
            var error = ""
            try {
                adb.connect("127.0.0.1", 5555)
                error = adb.shell("pm grant $packageName android.permission.WRITE_SECURE_SETTINGS 2>&1").trim()
                // lets the video detector read media sessions
                adb.shell("cmd notification allow_listener $packageName/$packageName.MediaListener 2>&1")
                // not known on older Android, where it is not needed
                adb.shell("appops set $packageName ACCESS_RESTRICTED_SETTINGS allow 2>&1")
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            } finally {
                adb.close()
            }
            runOnUiThread {
                granting = false
                fixMsg.text = if (hasSecure() && enableService() && serviceOn()) {
                    "Service enabled."
                } else {
                    "Could not activate here: " + error.ifEmpty { "service stayed off" }.take(200) +
                        "\nTurn on USB or network debugging in Developer options and press again.\n" + manualSteps
                }
                refresh()
            }
        }.start()
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    private fun refresh() {
        val enabled = (Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: "").contains(packageName)
        status.text = if (enabled) "Service: ON" else "Service: OFF - enable TV Cursor in Accessibility"
        status.setTextColor(if (enabled) Ui.GOOD else Ui.WARN)

        val keyName = KeyEvent.keyCodeToString(Prefs.toggleKey(this)).removePrefix("KEYCODE_")
        keyBtn.text = if (learning) {
            "Press a remote key now... (Back to cancel)"
        } else {
            "2. Toggle key: $keyName (select to change)"
        }
        val boxKey = Prefs.boxKey(this)
        boxKeyBtn.text = when {
            learningBox -> "Press a remote key now... (Back to remove the key)"
            boxKey == 0 -> "Box on/off key: none (select to set)"
            else -> "Box on/off key: " + KeyEvent.keyCodeToString(boxKey).removePrefix("KEYCODE_") + " (select to change)"
        }
        summary.text = "Speed: " + Prefs.speedLabel(Prefs.speed(this)) +
            "\nClick mode: " + Prefs.modeNames[Prefs.clickMode(this)]
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (learning || learningBox) {
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                if (learningBox) Prefs.setBoxKey(this, 0)
                learningBox = false
                learning = false
                refresh()
                return true
            }
            val blocked = listOf(
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_NUMPAD_ENTER
            )
            if (keyCode in blocked) {
                Toast.makeText(this, "Pick a different key", Toast.LENGTH_SHORT).show()
                return true
            }
            if (keyCode == (if (learningBox) Prefs.toggleKey(this) else Prefs.boxKey(this))) {
                Toast.makeText(this, "That key is already used", Toast.LENGTH_SHORT).show()
                return true
            }
            if (learningBox) Prefs.setBoxKey(this, keyCode) else Prefs.setToggleKey(this, keyCode)
            learningBox = false
            learning = false
            refresh()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
