package com.tvcursor

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.view.accessibility.AccessibilityNodeInfo

/** Empty on purpose: Android needs it before an app may read media sessions. */
class MediaListener : NotificationListenerService()

/** Says whether a video is on screen, and which clue showed it. */
object PlayerDetect {

    private val clock = Regex("""\d{1,2}:\d{2}(:\d{2})?\s*/\s*\d{1,2}:\d{2}""")
    private val page = Regex("player|videoplay|videodetail", RegexOption.IGNORE_CASE)

    // the page last opened, set by the service
    var pagePkg = ""
    var pageName = ""

    fun why(s: AccessibilityService, root: AccessibilityNodeInfo?): String? {
        if ((s.getSystemService(Context.AUDIO_SERVICE) as AudioManager).isMusicActive) return "sound"
        val pkg = root?.packageName?.toString() ?: return null
        if (pkg == s.packageName) return null
        if (session(s, pkg)) return "media session"
        if (pkg == pagePkg && page.containsMatchIn(pageName)) return "player page"
        return if (hasClock(root)) "player time" else null
    }

    private fun session(c: Context, pkg: String): Boolean = try {
        val m = c.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        m.getActiveSessions(ComponentName(c, MediaListener::class.java)).any {
            val state = it.playbackState?.state
            it.packageName == pkg &&
                (state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING)
        }
    } catch (e: SecurityException) {
        false // notification access not given
    }

    // a player time such as 00:08/15:02
    private fun hasClock(root: AccessibilityNodeInfo): Boolean {
        val queue = arrayListOf(root)
        var i = 0
        while (i < queue.size && i < 600) {
            val n = queue[i++]
            val t = n.text
            if (t != null && n.isVisibleToUser && clock.containsMatchIn(t)) return true
            for (k in 0 until n.childCount) n.getChild(k)?.let { queue.add(it) }
        }
        return false
    }
}
