package com.hrslauncher.data

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * The secret Ocarina passcode: five buttons, five notes (the classic ocarina scale), played with a
 * soft flute tone made in code. Buttons use the Switch layout: L, R, A, Y, X from low to high.
 */
object Ocarina {
    /** One note. [step] = where it sits on the staff (0 = bottom line, each step is a line or a space). */
    enum class Note(val key: String, val label: String, val hz: Double, val step: Int, val blue: Boolean) {
        L("L", "L", 293.66, -1, true),     // D
        R("R", "R", 349.23, 1, false),     // F
        A("A", "A", 440.00, 3, false),     // A
        Y("Y", "Y", 493.88, 4, false),     // B
        X("X", "X", 587.33, 6, false),     // high D
    }

    data class Song(val name: String, val notes: List<Note>, val color: Long)

    private fun s(name: String, color: Long, vararg k: String) = Song(name, k.map { n -> Note.valueOf(n) }, color)

    /** The Song Book. */
    val SONGS = listOf(
        s("Zelda's Lullaby", 0xFFE8E8E8, "Y", "X", "A", "Y", "X", "A"),
        s("Epona's Song", 0xFFE8E8E8, "X", "Y", "A", "X", "Y", "A"),
        s("Saria's Song", 0xFFE8E8E8, "R", "A", "Y", "R", "A", "Y"),
        s("Sun's Song", 0xFFE8E8E8, "A", "R", "X", "A", "R", "X"),
        s("Song of Time", 0xFFE8E8E8, "A", "L", "R", "A", "L", "R"),
        s("Song of Storms", 0xFFE8E8E8, "L", "R", "X", "L", "R", "X"),
        s("Minuet of Forest", 0xFF6BCB3C, "L", "X", "Y", "A", "Y", "A"),
        s("Bolero of Fire", 0xFFE0484C, "R", "L", "R", "L", "A", "R", "A", "R"),
        s("Serenade of Water", 0xFF4D78E8, "L", "R", "A", "A", "Y"),
        s("Requiem of Spirit", 0xFFE8A82E, "L", "R", "L", "A", "R", "L"),
        s("Nocturne of Shadow", 0xFFC24DE0, "Y", "A", "A", "L", "Y", "A", "R"),
        s("Prelude of Light", 0xFFD8EC5A, "X", "A", "X", "A", "Y", "X"),
    )

    /** The code saved for a song (hashed like any passcode). */
    fun code(notes: List<Note>) = notes.joinToString(",") { it.key }

    const val MIN = 3
    const val MAX = 16

    // ---------- sound ----------
    private const val RATE = 44100
    private val audio = Executors.newSingleThreadExecutor()
    private val cache = HashMap<Note, ShortArray>()
    private var current: AudioTrack? = null

    private fun synth(note: Note, seconds: Double = 0.75): ShortArray {
        val n = (RATE * seconds).toInt()
        val out = ShortArray(n)
        var phase = 0.0
        val rnd = java.util.Random(note.ordinal.toLong())
        for (i in 0 until n) {
            val t = i.toDouble() / RATE
            val vib = 1 + 0.004 * sin(2 * PI * 5.5 * t) * min(1.0, t / 0.25)          // vibrato fades in
            phase += 2 * PI * note.hz * vib / RATE
            val env = min(1.0, t / 0.035) * (if (t < seconds - 0.25) 1.0 else exp(-(t - (seconds - 0.25)) * 14))
            val breath = (rnd.nextDouble() * 2 - 1) * 0.035 * exp(-t * 6)             // a little air at the start
            val v = sin(phase) + 0.22 * sin(2 * phase) + 0.06 * sin(3 * phase) + breath
            out[i] = (v * env * 0.32 * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    /** Plays one note (cuts off the one before, like an ocarina). */
    fun play(note: Note) = audio.execute {
        runCatching {
            val pcm = cache.getOrPut(note) { synth(note) }
            current?.let { runCatching { it.stop(); it.release() } }
            val track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size * 2)
                .build()
            track.write(pcm, 0, pcm.size)
            track.play()
            current = track
        }
    }

    /** Plays a whole song, note by note; [onNote] gets the index as each one plays (on a background thread). */
    fun playSong(notes: List<Note>, gapMs: Long = 330, onNote: (Int) -> Unit = {}, done: () -> Unit = {}) = Thread {
        notes.forEachIndexed { i, n -> onNote(i); play(n); Thread.sleep(gapMs) }
        Thread.sleep(350)
        done()
    }.start()

    // ---------- the song you chose to play after unlocking ----------
    private var player: MediaPlayer? = null

    /** Plays [path] once; [done] runs when it ends, fails or is stopped. */
    fun playAfter(path: String, done: () -> Unit) {
        stopAfter()
        val p = MediaPlayer()
        player = p
        var finished = false
        val end = { if (!finished) { finished = true; done() } }
        try {
            p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            p.setDataSource(path)
            p.setOnCompletionListener { stopAfter(); end() }
            p.setOnErrorListener { _, _, _ -> stopAfter(); end(); true }
            p.setOnPreparedListener { it.start() }
            p.prepareAsync()
        } catch (e: Exception) { stopAfter(); end() }
    }

    fun stopAfter() {
        player?.let { runCatching { it.stop() }; runCatching { it.release() } }
        player = null
    }
}
