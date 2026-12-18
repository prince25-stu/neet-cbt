package io.github.prince25stu.bephaedra

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat

/**
 * YouTube study filter. With notification access the app may see which media is playing (the same
 * title and channel the media notification shows). When YouTube plays a video whose title and channel
 * have no NEET/JEE study word, it is paused and Focus mode leaves it. Notifications themselves are
 * not read.
 */
class MediaWatch : NotificationListenerService() {
    companion object {
        fun on(c: Context) = NotificationManagerCompat.getEnabledListenerPackages(c).contains(c.packageName)
    }

    private val h = Handler(Looper.getMainLooper())
    private var msm: MediaSessionManager? = null
    private val watched = HashMap<MediaSession.Token, Pair<MediaController, MediaController.Callback>>()
    private var lastBlocked = ""

    private val sessions = MediaSessionManager.OnActiveSessionsChangedListener { list -> update(list ?: emptyList()) }

    override fun onListenerConnected() {
        val m = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        msm = m
        val me = ComponentName(this, MediaWatch::class.java)
        runCatching {
            m.addOnActiveSessionsChangedListener(sessions, me, h)
            update(m.getActiveSessions(me))
        }
    }

    override fun onListenerDisconnected() {
        runCatching { msm?.removeOnActiveSessionsChangedListener(sessions) }
        watched.values.forEach { (c, cb) -> runCatching { c.unregisterCallback(cb) } }
        watched.clear()
    }

    private fun isYouTube(pkg: String) =
        pkg == FocusService.YT || pkg == FocusService.YT_MUSIC ||
            (pkg in FocusService.BROWSERS && FocusService.lastHost.let { it == "youtube.com" || it.endsWith(".youtube.com") || it == "youtu.be" })

    private fun update(list: List<MediaController>) {
        val keep = HashSet<MediaSession.Token>()
        for (c in list) {
            val pkg = c.packageName
            if (pkg != FocusService.YT && pkg != FocusService.YT_MUSIC && pkg !in FocusService.BROWSERS) continue
            val k = c.sessionToken
            keep += k
            if (k in watched) continue
            val cb = object : MediaController.Callback() {
                override fun onMetadataChanged(metadata: MediaMetadata?) = check(c)
                override fun onPlaybackStateChanged(state: PlaybackState?) = check(c)
            }
            c.registerCallback(cb, h)
            watched[k] = c to cb
            check(c)
        }
        watched.keys.filter { it !in keep }.forEach { k -> watched.remove(k)?.let { (c, cb) -> runCatching { c.unregisterCallback(cb) } } }
    }

    private fun check(c: MediaController) {
        val cfg = FocusConfig.load(this)
        if (!cfg.enabled || !cfg.ytStudy || !isYouTube(c.packageName)) return
        if (c.playbackState?.state != PlaybackState.STATE_PLAYING) return
        val md = c.metadata ?: return
        val title = md.getString(MediaMetadata.METADATA_KEY_TITLE) ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: return
        if (title.isBlank()) return
        val who = listOfNotNull(
            md.getString(MediaMetadata.METADATA_KEY_ARTIST), md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
            md.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE), md.getString(MediaMetadata.METADATA_KEY_ALBUM),
        ).joinToString(" ")
        if (StudyFilter.isStudy("$title $who", cfg.ytAllow)) return
        runCatching { c.transportControls.pause() }
        // the same video keeps sending updates: leave it only once
        val key = c.packageName + "|" + title
        if (key == lastBlocked) return
        lastBlocked = key
        h.postDelayed({ if (lastBlocked == key) lastBlocked = "" }, 4000)
        FocusService.instance?.blockVideo(title)
    }
}
