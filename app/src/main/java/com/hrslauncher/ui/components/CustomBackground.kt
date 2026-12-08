package com.hrslauncher.ui.components

import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.hrslauncher.data.ImageStore
import java.io.File

/** The custom background picked for the current UI (a picture or video file), or null for the UI's own. */
val LocalCustomBackground = staticCompositionLocalOf<String?> { null }

/** A user-picked background: a picture filling the screen, or a video playing on a silent loop. */
@Composable
fun CustomBackground(path: String, modifier: Modifier = Modifier) {
    if (ImageStore.isVideo(path)) {
        AndroidView(
            factory = { LoopingVideoView(it).apply { play(path) } },
            update = { it.play(path) },
            onRelease = { it.release() },
            modifier = modifier.fillMaxSize(),
        )
    } else {
        Box(modifier.fillMaxSize()) {
            AsyncImage(model = File(path), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

/** Plays a video muted and looping, cropped to fill the view like a wallpaper. */
class LoopingVideoView(
    context: android.content.Context,
    private val loop: Boolean = true,
    private val muted: Boolean = true,
    /** Fit the whole video on screen (black bars) instead of cropping it to fill. */
    private val fit: Boolean = false,
    private val onEnd: (() -> Unit)? = null,
) : TextureView(context), TextureView.SurfaceTextureListener {
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var path: String? = null

    init { surfaceTextureListener = this }

    fun play(p: String) {
        if (p == path) return
        path = p
        start()
    }

    private fun start() {
        val s = surface ?: return
        val p = path ?: return
        player?.release()
        player = MediaPlayer().apply {
            runCatching {
                setDataSource(p)
                setSurface(s)
                isLooping = loop
                if (muted) setVolume(0f, 0f)
                setOnCompletionListener { if (!loop) onEnd?.invoke() }
                setOnErrorListener { _, _, _ -> onEnd?.invoke(); true }
                setOnVideoSizeChangedListener { _, w, h -> crop(w, h) }
                setOnPreparedListener { it.start() }
                prepareAsync()
            }.onFailure { onEnd?.invoke() }
        }
    }

    private fun crop(vw: Int, vh: Int) {
        if (vw == 0 || vh == 0 || width == 0 || height == 0) return
        val k = if (fit) minOf(width.toFloat() / vw, height.toFloat() / vh) else maxOf(width.toFloat() / vw, height.toFloat() / vh)
        val sx = vw * k / width
        val sy = vh * k / height
        setTransform(android.graphics.Matrix().apply { setScale(sx, sy, width / 2f, height / 2f) })
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) { surface = Surface(st); start() }
    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) { player?.let { crop(it.videoWidth, it.videoHeight) } }
    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean { player?.release(); player = null; surface?.release(); surface = null; return true }
    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}

    /** 0..1, for fading the sound out (ignored when muted). */
    fun setVolume(v: Float) { if (!muted) runCatching { player?.setVolume(v, v) } }

    fun release() { player?.release(); player = null }
}
