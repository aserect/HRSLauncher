package com.hrslauncher.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Only here so Android lets HRSLauncher see which song is playing ("Notification access").
 * It doesn't read or keep any notifications.
 */
class MediaListener : NotificationListenerService() {
    override fun onListenerConnected() { NowPlaying.refresh(this) }
}

/** What's playing on this device right now (a song or a video, in any app), read from Android's media controls. */
object NowPlaying {

    data class Track(
        val app: String,
        /** The app's name, e.g. "YouTube". */
        val appName: String,
        val title: String,
        val artist: String,
        val art: Bitmap?,
        val durationMs: Long,
        /** Position when [at] was taken; while playing it moves on in real time. */
        val positionMs: Long,
        val at: Long,
        val playing: Boolean,
    ) {
        fun positionNow(): Long =
            (if (playing) positionMs + (SystemClock.elapsedRealtime() - at) else positionMs).coerceIn(0, if (durationMs > 0) durationMs else Long.MAX_VALUE)
    }

    private val _track = MutableStateFlow<Track?>(null)
    val track: StateFlow<Track?> = _track

    private var manager: MediaSessionManager? = null
    private var controller: MediaController? = null
    private val main = Handler(Looper.getMainLooper())

    fun hasAccess(ctx: Context) = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

    /** Opens Android's "Notification access" page so you can turn HRSLauncher on there. */
    fun requestAccess(ctx: Context) {
        val i = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(i) }
    }

    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { list -> pick(list ?: emptyList()) }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
        override fun onSessionDestroyed() { controller = null; _track.value = null; refreshLater() }
    }

    /** Starts (or restarts) following the music app. Safe to call often. */
    fun refresh(ctx: Context) {
        val app = ctx.applicationContext
        if (!hasAccess(app)) { _track.value = null; return }
        runCatching {
            val m = manager ?: (app.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager).also {
                it.addOnActiveSessionsChangedListener(sessionsChanged, ComponentName(app, MediaListener::class.java), main)
                manager = it
            }
            pick(m.getActiveSessions(ComponentName(app, MediaListener::class.java)))
        }
    }

    private var lastCtx: Context? = null
    private fun refreshLater() { lastCtx?.let { c -> main.postDelayed({ refresh(c) }, 500) } }

    /** Whichever app is playing; otherwise the most recent one that has something loaded. */
    private fun pick(list: List<MediaController>) {
        val best = list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: list.firstOrNull { it.metadata != null }
        if (best?.sessionToken == controller?.sessionToken) { publish(); return }
        controller?.unregisterCallback(callback)
        controller = best
        best?.registerCallback(callback, main)
        publish()
    }

    private fun publish() {
        val c = controller
        val md = c?.metadata
        if (c == null || md == null) { _track.value = null; return }
        val st = c.playbackState
        val label = lastCtx?.let { ctx -> runCatching { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(c.packageName, 0)).toString() }.getOrNull() } ?: ""
        _track.value = Track(
            app = c.packageName,
            appName = label,
            title = md.getString(MediaMetadata.METADATA_KEY_TITLE) ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: "",
            artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: "",
            art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART),
            durationMs = md.getLong(MediaMetadata.METADATA_KEY_DURATION),
            positionMs = st?.position ?: 0L,
            at = st?.lastPositionUpdateTime?.takeIf { it > 0 } ?: SystemClock.elapsedRealtime(),
            playing = st?.state == PlaybackState.STATE_PLAYING,
        )
    }

    fun next() { controller?.transportControls?.skipToNext() }
    fun previous() { controller?.transportControls?.skipToPrevious() }
    fun playPause() {
        val c = controller ?: return
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause() else c.transportControls.play()
    }
    fun seekTo(ms: Long) { controller?.transportControls?.seekTo(ms) }

    fun remember(ctx: Context) { lastCtx = ctx.applicationContext }
}
