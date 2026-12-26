package com.tvcursor

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.util.Locale

class SettingsActivity : Activity() {

    private val presets = floatArrayOf(0.5f, 1f, 2f, 4f)

    private lateinit var speedVal: TextView
    private lateinit var speedChips: Ui.Chips
    private lateinit var preview: FrameLayout
    private val modeRows = ArrayList<LinearLayout>()

    private lateinit var updater: Updater
    private lateinit var updMsg: TextView
    private lateinit var updBar: ProgressBar
    private lateinit var updCheckBtn: Button
    private lateinit var updInstallBtn: Button
    private lateinit var updWebBtn: Button
    private var found: Updater.Info? = null
    private var downloading = false
    private var installReady = false
    private var releaseUrl = ""

    private lateinit var boxAppsInfo: TextView

    private fun showBoxApps() {
        val n = Prefs.boxApps(this).size
        boxAppsInfo.text = if (Prefs.boxScope(this) == 1) "Box shows in all apps."
        else if (Prefs.boxScope(this) == 2) "Box shows in phone apps, not in Android TV apps."
        else if (Prefs.boxScope(this) == 3) "Box shows in Android TV apps."
        else if (n == 0) "No apps chosen, so the box stays hidden." else "Box shows in $n chosen app(s)."
    }

    private lateinit var stepsInfo: TextView

    private fun appName(pkg: String): String = try {
        packageManager.getApplicationInfo(pkg, 0).loadLabel(packageManager).toString()
    } catch (e: Exception) {
        pkg
    }

    private fun showSteps() {
        val all = Prefs.macros(this)
        val lines = all.keys().asSequence().map { pkg ->
            val list = all.getJSONArray(pkg)
            appName(pkg) + ": " + (0 until list.length()).joinToString(" → ") {
                list.getJSONObject(it).optString("text").ifEmpty { "icon" }
            }
        }.toList()
        val full = Prefs.fullButtons(this).keys().asSequence().map { appName(it) + ": auto full screen" }.toList()
        val both = lines + full
        stepsInfo.text = if (both.isEmpty()) "Nothing recorded yet." else both.joinToString("\n")
    }

    private fun recordSteps(fullScreen: Boolean = false) {
        val apps = listOf(Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_LEANBACK_LAUNCHER)
            .flatMap { packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(it), 0) }
            .map { it.activityInfo.packageName }
            .distinct()
            .filter { it != packageName }
            .map { it to appName(it) }
            .sortedBy { it.second.lowercase(Locale.getDefault()) }
        AlertDialog.Builder(this)
            .setTitle(if (fullScreen) "Auto full screen for" else "Record steps for")
            .setItems(Array<CharSequence>(apps.size) { apps[it].second }) { _, i ->
                val pkg = apps[i].first
                val open = packageManager.getLeanbackLaunchIntentForPackage(pkg)
                    ?: packageManager.getLaunchIntentForPackage(pkg)
                if (open != null) {
                    Prefs.setFullRec(this, fullScreen)
                    Prefs.setRecordPkg(this, pkg)
                    if (fullScreen) android.widget.Toast.makeText(
                        this, "Play a video, then click its full screen button once", android.widget.Toast.LENGTH_LONG
                    ).show()
                    // start the app fresh, the same way it looks when you open it
                    startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun removeFull() {
        val all = Prefs.fullButtons(this)
        val pkgs = all.keys().asSequence().toList()
        if (pkgs.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle("Turn off auto full screen for")
            .setItems(Array<CharSequence>(pkgs.size) { appName(pkgs[it]) }) { _, i ->
                all.remove(pkgs[i])
                Prefs.setFullButtons(this, all)
                showSteps()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun removeSteps() {
        val all = Prefs.macros(this)
        val pkgs = all.keys().asSequence().toList()
        if (pkgs.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle("Remove steps of")
            .setItems(Array<CharSequence>(pkgs.size) { appName(pkgs[it]) }) { _, i ->
                all.remove(pkgs[i])
                Prefs.setMacros(this, all)
                showSteps()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onResume() {
        super.onResume()
        showSteps()
    }

    /** Ticks for every app with a phone, TV or home screen icon. */
    private fun chooseBoxApps() {
        val apps = listOf(Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_HOME)
            .flatMap { packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(it), 0) }
            .distinctBy { it.activityInfo.packageName }
            .map { it.activityInfo.packageName to it.activityInfo.applicationInfo.loadLabel(packageManager).toString() }
            .sortedBy { it.second.lowercase(Locale.getDefault()) }
        val chosen = HashSet(Prefs.boxApps(this))
        val names = Array<CharSequence>(apps.size) { apps[it].second }
        val ticks = BooleanArray(apps.size) { apps[it].first in chosen }
        AlertDialog.Builder(this)
            .setTitle("Show the box in")
            .setMultiChoiceItems(names, ticks) { _, i, on ->
                if (on) chosen.add(apps[i].first) else chosen.remove(apps[i].first)
            }
            .setPositiveButton("Save") { _, _ ->
                Prefs.setBoxApps(this, chosen)
                showBoxApps()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        updater = Updater(this)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        val pad = Ui.dp(this, 28)
        root.setPadding(pad, pad, pad, pad)

        root.addView(Ui.label(this, "Settings", 30f, Ui.TEXT, true))
        root.addView(Ui.label(this, "Changes save by themselves.", 14f, Ui.SUB))

        // ----- cursor speed -----
        val boxCard = Ui.card(this)
        boxCard.addView(Ui.label(this, "Focus box", 18f, Ui.TEXT, true))
        boxCard.addView(Ui.label(this, "Turn it on or off on the main screen.", 13f, Ui.SUB))
        boxCard.addView(Ui.label(this, "Show in", 13f, Ui.SUB), Ui.lp(this, 12))
        // shown as All, Phone, TV, Specific; saved numbers stay the same
        val order = listOf(1, 2, 3, 0)
        val scopeChips = Ui.Chips(
            this, order.map { Prefs.boxScopeNames[it] }, order.indexOf(Prefs.boxScope(this)), 12f
        ) { i ->
            Prefs.setBoxScope(this, order[i])
            showBoxApps()
        }
        boxCard.addView(scopeChips.row, Ui.lp(this, 6))
        boxCard.addView(Ui.label(this, "Shape", 13f, Ui.SUB), Ui.lp(this, 12))
        val shapeChips = Ui.Chips(this, Prefs.boxShapeNames, Prefs.boxShape(this)) { i ->
            Prefs.setBoxShape(this, i)
        }
        boxCard.addView(shapeChips.row, Ui.lp(this, 6))
        boxCard.addView(Ui.label(this, "Box color", 13f, Ui.SUB), Ui.lp(this, 12))
        val boxColorChips = Ui.Chips(this, Prefs.colorNames, Prefs.boxColorIndex(this), 12f) { i ->
            Prefs.setBoxColorIndex(this, i)
        }
        boxCard.addView(boxColorChips.row, Ui.lp(this, 6))
        boxCard.addView(Ui.label(this, "Hide box after", 13f, Ui.SUB), Ui.lp(this, 12))
        val boxHideChips = Ui.Chips(this, Prefs.hideNames, Prefs.boxHideIndex(this)) { i ->
            Prefs.setBoxHideIndex(this, i)
        }
        boxCard.addView(boxHideChips.row, Ui.lp(this, 6))
        boxAppsInfo = Ui.label(this, "", 13f, Ui.SUB)
        boxCard.addView(boxAppsInfo, Ui.lp(this, 12))
        boxCard.addView(Ui.button(this, "Choose apps", false) { chooseBoxApps() }, Ui.lp(this, 8))
        showBoxApps()
        boxCard.addView(
            Ui.stepper(
                this, "Delay when arrow is held (higher is slower)",
                { Prefs.setMoveGap(this, Prefs.moveGap(this) - 50); android.widget.Toast.makeText(this, "Delay when arrow is held (higher is slower): " + Prefs.moveGap(this) + " ms", android.widget.Toast.LENGTH_SHORT).show() },
                { Prefs.setMoveGap(this, Prefs.moveGap(this) + 50); android.widget.Toast.makeText(this, "Delay when arrow is held (higher is slower): " + Prefs.moveGap(this) + " ms", android.widget.Toast.LENGTH_SHORT).show() }
            ),
            Ui.lp(this, 10)
        )
        boxCard.addView(
            Ui.stepper(
                this, "Box line width",
                { Prefs.setBoxLine(this, Prefs.boxLine(this) - 1); android.widget.Toast.makeText(this, "Box line: " + Prefs.boxLine(this), android.widget.Toast.LENGTH_SHORT).show() },
                { Prefs.setBoxLine(this, Prefs.boxLine(this) + 1); android.widget.Toast.makeText(this, "Box line: " + Prefs.boxLine(this), android.widget.Toast.LENGTH_SHORT).show() }
            ),
            Ui.lp(this, 10)
        )
        root.addView(boxCard, Ui.lp(this, 18))

        val stepsCard = Ui.card(this)
        stepsCard.addView(Ui.label(this, "Auto steps", 18f, Ui.TEXT, true))
        stepsCard.addView(
            Ui.label(
                this,
                "Record: pick an app, press the items in order, then open TV Cursor again to save. " +
                    "They are pressed for you each time that app opens. Any remote key stops them.\n" +
                    "Or, inside any app, hold the cursor on/off key for 3 seconds to start, and again to stop.\n" +
                    "For auto full screen, turn its switch on below.",
                13f, Ui.SUB
            )
        )
        stepsInfo = Ui.label(this, "", 14f, Ui.TEXT)
        stepsCard.addView(
            Ui.toggle(this, "Auto steps", "Hold the on/off key 3 seconds to record. Red cursor.", Prefs.stepsOn(this)) { on ->
                Prefs.setStepsOn(this, on)
            },
            Ui.lp(this, 12)
        )
        stepsCard.addView(
            Ui.toggle(this, "Auto full screen", "While a video plays, press the key twice to record. Yellow cursor.", Prefs.fullOn(this)) { on ->
                Prefs.setFullOn(this, on)
            },
            Ui.lp(this, 10)
        )
        stepsCard.addView(
            Ui.stepper(
                this, "Gap between auto steps",
                { Prefs.setStepGap(this, Prefs.stepGap(this) - 1); android.widget.Toast.makeText(this, "Gap between auto steps: " + Prefs.stepGap(this) + " sec", android.widget.Toast.LENGTH_SHORT).show() },
                { Prefs.setStepGap(this, Prefs.stepGap(this) + 1); android.widget.Toast.makeText(this, "Gap between auto steps: " + Prefs.stepGap(this) + " sec", android.widget.Toast.LENGTH_SHORT).show() }
            ),
            Ui.lp(this, 10)
        )
        stepsCard.addView(stepsInfo, Ui.lp(this, 12))
        stepsCard.addView(Ui.button(this, "Record steps", true) { recordSteps() }, Ui.lp(this, 12))
        stepsCard.addView(Ui.button(this, "Remove steps", false) { removeSteps() }, Ui.lp(this, 8))
        stepsCard.addView(Ui.button(this, "Turn off auto full screen", false) { removeFull() }, Ui.lp(this, 8))
        root.addView(stepsCard, Ui.lp(this, 16))

        val speedCard = Ui.card(this)
        speedCard.addView(Ui.label(this, "Cursor speed", 18f, Ui.TEXT, true))
        speedVal = Ui.label(this, "", 34f, Ui.ACCENT, true)
        speedCard.addView(speedVal)
        speedCard.addView(Ui.label(this, "Too slow? Raise it. It works right away.", 13f, Ui.SUB))
        speedChips = Ui.Chips(
            this, listOf("Slow 0.5x", "Normal 1x", "Fast 2x", "Turbo 4x"), -1
        ) { i -> setSpeed(presets[i]) }
        speedCard.addView(speedChips.row, Ui.lp(this, 12))
        speedCard.addView(
            Ui.stepper(
                this, "Fine adjust",
                { setSpeed(Prefs.speed(this) - Prefs.SPEED_STEP) },
                { setSpeed(Prefs.speed(this) + Prefs.SPEED_STEP) }
            ),
            Ui.lp(this, 10)
        )
        root.addView(speedCard, Ui.lp(this, 18))

        // ----- click mode -----
        val modeCard = Ui.card(this)
        modeCard.addView(Ui.label(this, "Click mode", 18f, Ui.TEXT, true))
        modeCard.addView(Ui.label(this, "What happens when you press OK.", 13f, Ui.SUB))
        for (i in Prefs.modeTitles.indices) {
            val row = Ui.option(this, Prefs.modeTitles[i], Prefs.modeInfo[i], false) {
                Prefs.setClickMode(this, i)
                showModes()
            }
            modeRows.add(row)
            modeCard.addView(row, Ui.lp(this, 10))
        }
        root.addView(modeCard, Ui.lp(this, 16))

        // ----- cursor look and behaviour -----
        val curCard = Ui.card(this)
        curCard.addView(Ui.label(this, "Cursor", 18f, Ui.TEXT, true))
        preview = FrameLayout(this)
        preview.background = Ui.shape(this, Ui.ITEM, 12, 0, 0)
        curCard.addView(preview, Ui.lp(this, 10).also { it.height = Ui.dp(this, 90) })
        curCard.addView(Ui.label(this, "Style", 13f, Ui.SUB), Ui.lp(this, 12))
        val styleChips = Ui.Chips(this, Prefs.styleNames, Prefs.styleIndex(this)) { i ->
            Prefs.setStyleIndex(this, i)
            showPreview()
        }
        curCard.addView(styleChips.row, Ui.lp(this, 6))
        curCard.addView(Ui.label(this, "Color", 13f, Ui.SUB), Ui.lp(this, 14))
        val colorChips = Ui.Chips(this, Prefs.colorNames, Prefs.colorIndex(this), 12f) { i ->
            Prefs.setColorIndex(this, i)
            showPreview()
        }
        curCard.addView(colorChips.row, Ui.lp(this, 6))
        curCard.addView(Ui.label(this, "Size (applies next time you show the cursor)", 13f, Ui.SUB), Ui.lp(this, 14))
        val sizeChips = Ui.Chips(this, Prefs.sizeNames, Prefs.sizeIndex(this)) { i ->
            Prefs.setSizeIndex(this, i)
        }
        curCard.addView(sizeChips.row, Ui.lp(this, 6))
        curCard.addView(Ui.label(this, "Hide cursor after", 13f, Ui.SUB), Ui.lp(this, 14))
        val hideChips = Ui.Chips(this, Prefs.hideNames, Prefs.hideIndex(this)) { i ->
            Prefs.setHideIndex(this, i)
        }
        curCard.addView(hideChips.row, Ui.lp(this, 6))
        curCard.addView(Ui.label(this, "Screen edge margin (raise it if the cursor hides at the edge)", 13f, Ui.SUB), Ui.lp(this, 14))
        val marginChips = Ui.Chips(this, Prefs.marginNames, Prefs.marginIndex(this)) { i ->
            Prefs.setMarginIndex(this, i)
        }
        curCard.addView(marginChips.row, Ui.lp(this, 6))
        curCard.addView(
            Ui.toggle(
                this, "Smooth acceleration",
                "Cursor speeds up while you hold an arrow key.", Prefs.accel(this)
            ) { on -> Prefs.setAccel(this, on) },
            Ui.lp(this, 14)
        )
        curCard.addView(
            Ui.toggle(
                this, "Scroll at screen edge",
                "Keep pushing at the edge and the page scrolls.", Prefs.edgeScroll(this)
            ) { on -> Prefs.setEdgeScroll(this, on) },
            Ui.lp(this, 10)
        )
        curCard.addView(
            Ui.toggle(
                this, "Edge scroll uses arrow keys",
                "Best for TV apps. Turn off to scroll by swiping instead.", Prefs.edgeKeys(this)
            ) { on -> Prefs.setEdgeKeys(this, on) },
            Ui.lp(this, 10)
        )
        root.addView(curCard, Ui.lp(this, 16))

        // ----- updates -----
        val updCard = Ui.card(this)
        updCard.addView(Ui.label(this, "Updates", 18f, Ui.TEXT, true))
        updCard.addView(
            Ui.label(
                this,
                "Installed: " + BuildConfig.VERSION_NAME + " (build " + BuildConfig.BUILD_NUM + ")",
                14f, Ui.SUB
            )
        )
        updMsg = Ui.label(this, "Tap Check for updates.", 15f, Ui.TEXT)
        updCard.addView(updMsg, Ui.lp(this, 10))
        updBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        updBar.max = 100
        updBar.progressTintList = ColorStateList.valueOf(Ui.ACCENT)
        updBar.visibility = View.GONE
        updCard.addView(updBar, Ui.lp(this, 8))
        updCheckBtn = Ui.button(this, "Check for updates", true) { onCheckTap() }
        updCard.addView(updCheckBtn, Ui.lp(this, 12))
        updInstallBtn = Ui.button(this, "Download and install", true) { onInstallTap() }
        updInstallBtn.visibility = View.GONE
        updCard.addView(updInstallBtn, Ui.lp(this, 8))
        updWebBtn = Ui.button(this, "Open in browser", false) { updater.openWeb(releaseUrl) }
        updWebBtn.visibility = View.GONE
        updCard.addView(updWebBtn, Ui.lp(this, 8))
        updCard.addView(
            Ui.toggle(
                this, "Check when the app opens",
                "Shows a message on the main screen if a new version is out.",
                Prefs.autoUpdate(this)
            ) { on -> Prefs.setAutoUpdate(this, on) },
            Ui.lp(this, 14)
        )
        root.addView(updCard, Ui.lp(this, 16))

        Ui.page(this, root)
        showSpeed()
        showModes()
        showPreview()
    }

    override fun onDestroy() {
        if (downloading) updater.cancel()
        super.onDestroy()
    }

    // ---------- speed and click mode ----------

    private fun setSpeed(v: Float) {
        Prefs.setSpeed(this, v)
        showSpeed()
    }

    private fun showSpeed() {
        val v = Prefs.speed(this)
        speedVal.text = Prefs.speedLabel(v)
        speedChips.select(presets.indexOfFirst { it == v })
    }

    private fun showPreview() {
        preview.removeAllViews()
        val px = Ui.dp(this, 56)
        val v = CursorView(this, px, Prefs.styleIndex(this), Prefs.colors[Prefs.colorIndex(this)])
        val p = FrameLayout.LayoutParams(px, px)
        p.gravity = Gravity.CENTER
        preview.addView(v, p)
    }

    private fun showModes() {
        val cur = Prefs.clickMode(this)
        for (i in modeRows.indices) Ui.styleOption(modeRows[i], i == cur)
    }

    // ---------- updates ----------

    private fun onCheckTap() {
        if (downloading) {
            updater.cancel()
            return
        }
        doCheck()
    }

    private fun doCheck() {
        found = null
        installReady = false
        updMsg.text = "Checking..."
        updCheckBtn.isEnabled = false
        updInstallBtn.visibility = View.GONE
        updWebBtn.visibility = View.GONE
        updBar.visibility = View.GONE
        updater.check { info, err ->
            updCheckBtn.isEnabled = true
            if (err != null) {
                updMsg.text = err
                updCheckBtn.text = "Retry"
                if (updater.repo.isNotEmpty()) {
                    releaseUrl = updater.releasesPage()
                    updWebBtn.visibility = View.VISIBLE
                }
            } else if (info == null) {
                updCheckBtn.text = "Check for updates"
                updMsg.text = "You have the latest version."
            } else {
                updCheckBtn.text = "Check for updates"
                found = info
                releaseUrl = info.page
                updMsg.text = "Update available: " + info.tag + " (" + Updater.mb(info.size) + ")"
                updInstallBtn.text = "Download and install"
                updInstallBtn.visibility = View.VISIBLE
                updInstallBtn.requestFocus()
            }
        }
    }

    private fun onInstallTap() {
        val info = found ?: return
        if (installReady) {
            val e = updater.install()
            if (e != null) updMsg.text = e
            return
        }
        startDownload(info)
    }

    private fun startDownload(info: Updater.Info) {
        downloading = true
        updInstallBtn.visibility = View.GONE
        updWebBtn.visibility = View.GONE
        updBar.progress = 0
        updBar.visibility = View.VISIBLE
        updCheckBtn.text = "Cancel"
        updMsg.text = "Starting..."
        updater.download(
            info,
            { got, total, sp ->
                val pct = if (total > 0) (got * 100 / total).toInt() else 0
                updBar.progress = pct
                updMsg.text = Updater.mb(got) +
                    (if (total > 0) " of " + Updater.mb(total) + " - " + pct + "%" else "") +
                    " - " + String.format(Locale.US, "%.2f", sp / 1048576.0) + " MB/s"
            },
            { file, err ->
                downloading = false
                updCheckBtn.text = "Check for updates"
                if (file == null) {
                    updBar.visibility = View.GONE
                    updMsg.text = err ?: "Download failed."
                    updInstallBtn.text = "Download again"
                    updInstallBtn.visibility = View.VISIBLE
                    updInstallBtn.requestFocus()
                    updWebBtn.visibility = View.VISIBLE
                } else {
                    installReady = true
                    updBar.progress = 100
                    updMsg.text = "Downloaded. If the installer does not open, tap Install now."
                    updInstallBtn.text = "Install now"
                    updInstallBtn.visibility = View.VISIBLE
                    updInstallBtn.requestFocus()
                    val e = updater.install()
                    if (e != null) updMsg.text = e
                }
            }
        )
    }
}
