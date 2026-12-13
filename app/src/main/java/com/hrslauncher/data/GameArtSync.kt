package com.hrslauncher.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.Base64
import android.util.Log
import com.hrslauncher.ui.components.ArtCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max

/**
 * Sends each game's icon and banner (the ones set up in the launcher) to HRS Online, so friends
 * see the game the way you see it on their activity pages. Pictures are shrunk to a few KB and only
 * uploaded again when they change. Games hidden from friends are skipped.
 */
object GameArtSync {
    private const val TAG = "GameArtSync"
    private const val VERSION = "1"

    suspend fun sync(context: Context, acct: OnlineAccount, games: List<GameEntry>) = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences("game_art_sync", Context.MODE_PRIVATE)
        games.filter { !it.hiddenOnline && (it.category == Category.GAME || it.rom != null) }.forEach { g ->
            val sig = signature(g)
            val key = "${acct.uid}/${g.id}"
            if (prefs.getString(key, null) == sig) return@forEach
            try {
                val icon = ArtCache.load(context, g.packageName, g.iconPath)?.let { dataUrl(scale(it, 128, 128), true) }
                val banner = bannerBitmap(context, g.backgroundPath)?.let { dataUrl(cover(it, 640, 360), false) }
                Online.setGameArt(acct, g.id, icon, banner, sig)
                prefs.edit().putString(key, sig).apply()
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't upload art for ${g.name}", e)
            }
        }
    }

    private fun signature(g: GameEntry): String {
        fun f(p: String?) = p?.let { "$it@${File(it).lastModified()}" } ?: "-"
        return "$VERSION|${g.packageName}|${f(g.iconPath)}|${f(g.backgroundPath)}"
    }

    private fun bannerBitmap(context: Context, path: String?): Bitmap? {
        if (path == null || !File(path).exists()) return null
        return if (ImageStore.isVideo(path)) {
            val r = MediaMetadataRetriever()
            try { r.setDataSource(path); r.getFrameAtTime(1_000_000) } catch (e: Exception) { null } finally { r.release() }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 640) sample *= 2
            BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }

    private fun scale(b: Bitmap, w: Int, h: Int) = Bitmap.createScaledBitmap(b, w, h, true)

    /** Crops to fill [w]x[h] (like a banner), keeping the middle. */
    private fun cover(b: Bitmap, w: Int, h: Int): Bitmap {
        val k = max(w.toFloat() / b.width, h.toFloat() / b.height)
        val sw = (w / k).toInt().coerceAtMost(b.width)
        val sh = (h / k).toInt().coerceAtMost(b.height)
        val cropped = Bitmap.createBitmap(b, (b.width - sw) / 2, (b.height - sh) / 2, sw, sh)
        return Bitmap.createScaledBitmap(cropped, w, h, true)
    }

    private fun dataUrl(b: Bitmap, png: Boolean): String {
        val out = ByteArrayOutputStream()
        b.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, if (png) 100 else 72, out)
        return "data:image/${if (png) "png" else "jpeg"};base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    /** Turns a data: URL from HRS Online back into a picture. */
    fun decode(url: String?): Bitmap? {
        val b64 = url?.substringAfter("base64,", "")?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { Base64.decode(b64, Base64.DEFAULT).let { BitmapFactory.decodeByteArray(it, 0, it.size) } }.getOrNull()
    }
}
