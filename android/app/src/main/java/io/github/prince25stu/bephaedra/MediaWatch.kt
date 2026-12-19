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
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat

/**
 * YouTube study filter. With notification access the app may see which media is playing (the same
 * title and channel the media notification shows). When YouTube plays a video whose title and channel
 * have no NEET/JEE study word, it is paused and Focus mode leaves it. Other apps' notifications are
 * not read; only the system's warning about this app is cleared (see dismissWarning).
 */
class MediaWatch : NotificationListenerService() {
    companion object {
        fun on(c: Context) = NotificationManagerCompat.getEnabledListenerPackages(c).contains(c.packageName)

        /** YouTube is playing a study video right now (Block (Private) then lets a teacher's face pass) */
        @Volatile var studyVideo = false

        /** length (ms) of the video the YouTube app is playing right now; 0 = nothing playing, -1 = unknown length */
        @Volatile var ytPlayingMs = 0L
        @Volatile var ytTitle = ""
    }

    private val h = Handler(Looper.getMainLooper())
    private var msm: MediaSessionManager? = null
    private val watched = HashMap<MediaSession.Token, Pair<MediaController, MediaController.Callback>>()
    private var lastBlocked = ""
    private var lastLogged = ""

    private val sessions = MediaSessionManager.OnActiveSessionsChangedListener { list -> update(list ?: emptyList()) }

    /** the blocker being switched off in Settings is noticed here (this service keeps running) */
    private val accWatch = object : android.database.ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { Keeper.ensure(this@MediaWatch) }
    }

    override fun onListenerConnected() {
        Keeper.watch(this, accWatch)
        Keeper.ensure(this)
        val m = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        msm = m
        val me = ComponentName(this, MediaWatch::class.java)
        runCatching {
            m.addOnActiveSessionsChangedListener(sessions, me, h)
            update(m.getActiveSessions(me))
        }
        runCatching { activeNotifications?.forEach { dismissWarning(it) } }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn?.let { dismissWarning(it) }
    }

    /**
     * Android's own "Be Phaedra Focus can view and control your screen / Remove access" notification
     * (from the system's permission and safety apps) is cleared while Accessibility is a protected page.
     * Only those system apps' notifications are looked at; no other notification is read.
     */
    private fun dismissWarning(sbn: StatusBarNotification) {
        val p = sbn.packageName ?: return
        if (p != "android" && !FocusService.isSettingsPkg(p)) return
        if ("accessibility" !in FocusConfig.load(this).settingsBlocked()) return
        val ex = sbn.notification?.extras ?: return
        val text = listOf("android.title", "android.text", "android.bigText", "android.subText")
            .joinToString(" ") { ex.getCharSequence(it)?.toString().orEmpty() }.lowercase()
        if (!text.contains(getString(R.string.app_name).lowercase())) return
        runCatching { cancelNotification(sbn.key) }
    }

    override fun onListenerDisconnected() {
        runCatching { contentResolver.unregisterContentObserver(accWatch) }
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
        watched.keys.filter { it !in keep }.forEach { k -> watched.remove(k)?.let { (c, cb) ->
            runCatching { c.unregisterCallback(cb) }
            if (c.packageName == FocusService.YT) { ytPlayingMs = 0L; ytTitle = "" }   // its session is gone
        } }
    }

    private fun check(c: MediaController) {
        val cfg = FocusConfig.load(this)
        if (!cfg.enabled || !isYouTube(c.packageName)) return
        val app = c.packageName == FocusService.YT
        if (c.playbackState?.state != PlaybackState.STATE_PLAYING) {
            studyVideo = false
            if (app) { ytPlayingMs = 0L; ytTitle = "" }
            return
        }
        val md = c.metadata ?: return
        val title = md.getString(MediaMetadata.METADATA_KEY_TITLE) ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: return
        if (title.isBlank()) return
        if (app) {
            val d = md.getLong(MediaMetadata.METADATA_KEY_DURATION)
            ytPlayingMs = if (d > 0) d else -1L
            ytTitle = title
        }
        val who = listOfNotNull(
            md.getString(MediaMetadata.METADATA_KEY_ARTIST), md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
            md.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE), md.getString(MediaMetadata.METADATA_KEY_ALBUM),
        ).joinToString(" ")
        val why = StudyFilter.why("$title $who", cfg.ytAllow)
        studyVideo = why != null
        // the Jaanch log: what was decided for this video and why (once per video)
        val logKey = c.packageName + "|" + title
        if (logKey != lastLogged) {
            lastLogged = logKey
            val t = title.take(30)
            FocusService.note(when {
                why != null -> "YouTube video «$t» → padhai (“$why”) → chalega"
                !cfg.ytStudy -> "YouTube video «$t» → padhai nahi, par “Sirf study videos” band hai → chalega"
                else -> "YouTube video «$t» → padhai nahi" + (StudyFilter.musicWord("$title $who")?.let { " (music: “$it”)" } ?: "") + " → roka"
            })
        }
        if (studyVideo || !cfg.ytStudy) return
        runCatching { c.transportControls.pause() }
        // the same video keeps sending updates: leave it only once
        val key = c.packageName + "|" + title
        if (key == lastBlocked) return
        lastBlocked = key
        h.postDelayed({ if (lastBlocked == key) lastBlocked = "" }, 4000)
        FocusService.instance?.blockVideo(title)
    }
}
