package app.cue.tv

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.util.Log

/**
 * Reads the title and position of the video playing in YouTube and automatically advances the
 * current episode for YouTube series in the catalog. Data stays on the device and is never sent anywhere.
 * Only runs while [Settings.youtube] is on; otherwise it unbinds itself and reads nothing.
 * Permission: the notification-listener access is granted once via adb (cmd notification allow_listener).
 */
class MediaWatch : NotificationListenerService() {
    private val main = Handler(Looper.getMainLooper())
    private val controllers = HashMap<MediaSession_Token, MediaController>()
    private var msm: MediaSessionManager? = null
    private var showIds: Map<String, String> = emptyMap()
    private var showEps: Map<String, Int> = emptyMap()

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list -> attach(list ?: emptyList()) }

    override fun onListenerConnected() {
        super.onListenerConnected()
        // The system binds the service again after a restart, whatever the setting
        if (!Settings.youtube) { requestUnbind(); return }
        running = this
        val m = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        msm = m
        val me = ComponentName(this, MediaWatch::class.java)
        runCatching {
            m.addOnActiveSessionsChangedListener(sessionsListener, me, main)
            attach(m.getActiveSessions(me))
        }.onFailure { Log.w(TAG, "sessions", it) }
        main.post(tick)
    }

    override fun onListenerDisconnected() {
        if (running === this) running = null
        runCatching { msm?.removeOnActiveSessionsChangedListener(sessionsListener) }
        controllers.values.forEach { it.unregisterCallback(cb) }
        controllers.clear()
        main.removeCallbacks(tick)
        super.onListenerDisconnected()
    }

    private fun loadShows() {
        val (titles, yt) = YtSync.load(this)
        showIds = titles.associate { norm(it.title) to it.id }
        showEps = yt.mapValues { it.value.episodeCount }
    }

    private fun attach(list: List<MediaController>) {
        val yt = list.filter { it.packageName == YT }
        val keep = yt.map { MediaSession_Token(it.sessionToken) }.toSet()
        controllers.keys.filter { it !in keep }.forEach { controllers.remove(it)?.unregisterCallback(cb) }
        // The series can have been downloaded or refreshed since the service was connected
        if (keep.any { it !in controllers }) loadShows()
        yt.forEach { c ->
            val k = MediaSession_Token(c.sessionToken)
            if (k !in controllers) { controllers[k] = c; c.registerCallback(cb, main) }
            check(c)
        }
    }

    private val cb = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) { controllers.values.forEach { check(it) } }
        override fun onPlaybackStateChanged(state: PlaybackState?) { controllers.values.forEach { check(it) } }
    }

    // While playing, poll every 30 seconds so the end of a long episode is not missed
    private val tick = object : Runnable {
        override fun run() {
            controllers.values.forEach { check(it) }
            main.postDelayed(this, 30_000)
        }
    }

    private fun check(c: MediaController) {
        if (!Settings.youtube) return
        val md = c.metadata ?: return
        val title = md.getString(MediaMetadata.METADATA_KEY_TITLE) ?: md.description?.title?.toString() ?: return
        val m = EP.find(title) ?: return
        val id = showIds[norm(m.groupValues[1])] ?: return
        val n = m.groupValues.drop(2).firstOrNull { it.isNotEmpty() }?.toIntOrNull() ?: return
        val st = c.playbackState
        if (st?.state != PlaybackState.STATE_PLAYING) return // nothing is recorded while paused
        val dur = md.getLong(MediaMetadata.METADATA_KEY_DURATION)
        var pos = st?.position ?: 0L
        if (st != null && st.state == PlaybackState.STATE_PLAYING && st.lastPositionUpdateTime > 0)
            pos += ((SystemClock.elapsedRealtime() - st.lastPositionUpdateTime) * st.playbackSpeed).toLong()
        val nearEnd = dur > 10 * 60_000 && pos >= dur - END_MS
        record(id, n, nearEnd)
    }

    private fun record(id: String, n: Int, finished: Boolean) {
        val h = getSharedPreferences("history", MODE_PRIVATE)
        val cur = h.getInt("ep:$id", 1)
        val total = showEps[id] ?: Int.MAX_VALUE
        val want = if (finished) n + 1 else n
        val e = h.edit()
        if (want > cur) {
            if (want > total) e.putBoolean("d:$id", true) else e.putInt("ep:$id", want)
            Log.i(TAG, "episode $id: $cur -> $want")
        }
        // being watched: move to the front of Continue, do not ask
        e.putLong("o:$id", System.currentTimeMillis()).putBoolean("a:$id", true).remove("x:$id").apply()
    }

    private data class MediaSession_Token(val t: android.media.session.MediaSession.Token)

    companion object {
        @Volatile private var running: MediaWatch? = null

        /** Binds or unbinds the service to match [Settings.youtube]. Without notification access this does nothing. */
        fun followSetting(ctx: Context) {
            runCatching {
                if (Settings.youtube) requestRebind(ComponentName(ctx, MediaWatch::class.java)) else running?.requestUnbind()
            }.onFailure { Log.w(TAG, "bind", it) }
        }

        private const val TAG = "MediaWatch"
        private const val YT = "com.google.android.youtube.tv"
        private const val END_MS = 4 * 60_000L
        // Matches "<Show> Episode 5 | ..." and the localized form "<Show> 5. B\u00f6l\u00fcm | ..." (e.g. Turkish) that YouTube titles use
        private val EP = Regex("""^\s*(.+?)\s+(?:(\d{1,3})\s*\.\s*B[\u00f6o]l[\u00fcu]m|(?:Episode|Ep\.?|B[\u00f6o]l[\u00fcu]m)\s*(\d{1,3}))\b""", RegexOption.IGNORE_CASE)
        private fun norm(s: String) = s.lowercase(java.util.Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]"), "")
    }
}
