package com.hrslauncher.data

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaPlayer
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.File

/**
 * Game jingles: like the 3DS HOME Menu, landing on a game plays its short jingle once.
 * Any file with sound works: ogg, mp3, m4a, wav, flac, or a video (only its sound is played).
 * Long files are cut off after [MAX_MS] with a quick fade.
 *
 * The screens just say which game's jingle they want with [want]; this decides whether it should
 * actually play (jingles on, a home/library screen showing, the launcher in front) and fades
 * between jingles. Everything runs on the main thread.
 */
object Jingles {
    private const val TAG = "Jingles"
    /** Wait this long on a game before its jingle starts, so scrolling past games stays quiet. */
    private const val DWELL_MS = 250L
    private const val FADE_IN_MS = 40L
    private const val FADE_OUT_MS = 200L
    /** A jingle is short: anything longer fades out after this. */
    private const val MAX_MS = 8000L
    private const val END_FADE_MS = 800L
    /** The longest a trimmed jingle can be. */
    const val MAX_TRIM_MS = 30_000L

    private val main = Handler(Looper.getMainLooper())
    private var audio: AudioManager? = null

    private var wanted: String? = null
    private var wantedGain = 1f
    private var wantedStart = 0L
    private var wantedEnd = 0L
    private var previewStart = 0L
    private var previewEnd = 0L
    /** How long the playing jingle fades out at its end. */
    private var endFadeMs = END_FADE_MS
    private var preview: String? = null
    private var previewGain = 1f
    private var foreground = true
    private var onHome = false
    var enabled = true
        set(v) { field = v; update() }
    /** Volume of every jingle (Settings): 1 = normal, up to 2 = twice as loud. */
    var volume = 0.7f
        set(v) { field = v.coerceIn(0f, 2f); current?.let { applyVolume(it) } }

    private class Track(val path: String, val player: MediaPlayer, val gain: Float, val startMs: Long, val endMs: Long) {
        var level = 0f
        var fadeGen = 0
        var booster: LoudnessEnhancer? = null
    }

    /** The game's own jingle volume (Customize) times the Settings volume. */
    private fun loudness(t: Track) = (volume * t.gain).coerceIn(0f, 4f)

    /** Up to 100% is the player's volume; louder than that boosts the sound itself. */
    private fun applyVolume(t: Track) {
        val total = loudness(t)
        val v = t.level * total.coerceAtMost(1f)
        runCatching { t.player.setVolume(v, v) }
        if (total > 1.01f) {
            runCatching {
                val b = t.booster ?: LoudnessEnhancer(t.player.audioSessionId).also { t.booster = it }
                b.setTargetGain((2000 * kotlin.math.log10(total)).toInt())   // in millibels
                b.enabled = true
            }
        } else t.booster?.let { runCatching { it.enabled = false } }
    }

    private var current: Track? = null
    /** The jingle that already played for the game still selected; it plays again only after moving away. */
    private var finished: String? = null
    private val cutOff = Runnable { current?.let { t -> finish(t, endFadeMs) } }
    private var pending: String? = null
    private val startPending = Runnable { pending?.let { start(it) }; pending = null }

    fun init(context: Context) {
        audio = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    /** The jingle file of the game now selected, or null (no game selected, or it has no jingle). */
    fun want(path: String?, gain: Float = 1f, startMs: Long = 0, endMs: Long = 0) {
        wanted = path; wantedGain = gain; wantedStart = startMs; wantedEnd = endMs; update()
    }

    /** True while the launcher is in front of the user. */
    fun setForeground(v: Boolean) { foreground = v; update(quick = !v) }

    /** True while a screen that shows games (Home, Library) is open. */
    fun setOnHome(v: Boolean) { onHome = v; update() }

    /** Plays [path] (a file, or a web address) right away regardless of the screen (Customize's Preview); null ends the preview. */
    fun preview(path: String?, gain: Float = 1f, startMs: Long = 0, endMs: Long = 0) {
        preview = path; previewGain = gain; previewStart = startMs; previewEnd = endMs; update()
    }
    val previewing: String? get() = preview

    private fun target(): String? = when {
        !foreground -> null
        preview != null -> preview
        enabled && onHome -> wanted
        else -> null
    }

    private fun update(quick: Boolean = false) {
        val t = target()
        if (t != finished) finished = null
        if (t != null && t == finished) return                               // already played for this game
        if (t != null && t == current?.path) { cancelPending(); return }   // already playing it
        if (t != null && t == pending) return                                // already on its way
        cancelPending()
        main.removeCallbacks(cutOff)
        current?.let { fadeOutAndRelease(it, if (quick) 0 else FADE_OUT_MS) }
        current = null
        if (t != null) {
            pending = t
            main.postDelayed(startPending, if (t == preview) 0 else DWELL_MS)
        }
    }

    private fun cancelPending() {
        main.removeCallbacks(startPending)
        pending = null
    }

    private fun start(path: String) {
        // a song clip from the web plays straight from its address (Customize's previews)
        if (!path.startsWith("https://") && !File(path).exists()) return
        // Don't talk over the user's own music.
        // (Our own jingle that just faded out can still count as "music" for a moment.)
        val ownRecently = android.os.SystemClock.uptimeMillis() - lastReleaseAt < 1500
        if (audio?.isMusicActive == true && !ownRecently && path != preview) return
        val p = MediaPlayer()
        val isPreview = path == preview
        val track = Track(
            path, p, if (isPreview) previewGain else wantedGain,
            if (isPreview) previewStart else wantedStart, if (isPreview) previewEnd else wantedEnd,
        )
        try {
            p.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            p.setDataSource(path)
            p.isLooping = false
            p.setOnCompletionListener { if (current === track) finish(track, 0) }
            p.setVolume(0f, 0f)
            p.setOnPreparedListener {
                if (current !== track) { release(track); return@setOnPreparedListener }
                if (track.startMs > 0) runCatching { it.seekTo(track.startMs.toInt()) }
                it.start()
                fade(track, 1f, FADE_IN_MS) {}
                // trimmed: stop at its end with a short fade; otherwise after 8 seconds
                val length = if (track.endMs > track.startMs) (track.endMs - track.startMs).coerceAtMost(MAX_TRIM_MS) else MAX_MS
                endFadeMs = if (track.endMs > track.startMs) minOf(250L, length / 4) else END_FADE_MS
                main.removeCallbacks(cutOff)
                main.postDelayed(cutOff, (length - endFadeMs).coerceAtLeast(0))
            }
            p.setOnErrorListener { _, what, extra ->
                Log.w(TAG, "Can't play $path ($what/$extra)")
                if (current === track) current = null
                release(track)
                true
            }
            current = track
            p.prepareAsync()
        } catch (e: Exception) {
            Log.w(TAG, "Can't play $path", e)
            if (current === track) current = null
            release(track)
        }
    }

    /** The jingle is over: stay quiet until another game is selected. */
    private fun finish(t: Track, fadeMs: Long) {
        if (current !== t) return
        current = null
        finished = t.path
        main.removeCallbacks(cutOff)
        fadeOutAndRelease(t, fadeMs)
    }

    private fun fadeOutAndRelease(t: Track, ms: Long) {
        if (ms <= 0) { release(t); return }
        fade(t, 0f, ms) { release(t) }
    }

    private fun fade(t: Track, to: Float, ms: Long, done: () -> Unit) {
        val gen = ++t.fadeGen
        val from = t.level
        val steps = (ms / 30).coerceAtLeast(1)
        var i = 0L
        main.post(object : Runnable {
            override fun run() {
                if (t.fadeGen != gen) return   // a newer fade took over
                i++
                t.level = from + (to - from) * i / steps
                applyVolume(t)
                if (i < steps) main.postDelayed(this, 30) else done()
            }
        })
    }

    private var lastReleaseAt = 0L

    private fun release(t: Track) {
        lastReleaseAt = android.os.SystemClock.uptimeMillis()
        t.fadeGen++
        runCatching { t.player.stop() }
        t.booster?.let { runCatching { it.release() } }
        t.booster = null
        runCatching { t.player.release() }
    }

    /** True if the file at [uri] has a sound track (audio file, or a video with sound). */
    fun hasAudio(context: Context, uri: Uri): Boolean {
        val ex = MediaExtractor()
        return try {
            ex.setDataSource(context, uri, null)
            (0 until ex.trackCount).any { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
        } catch (e: Exception) {
            Log.w(TAG, "Can't read $uri", e)
            false
        } finally {
            ex.release()
        }
    }
}
