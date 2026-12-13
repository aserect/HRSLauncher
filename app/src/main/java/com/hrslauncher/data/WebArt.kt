package com.hrslauncher.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Game art from the web for Customize: square icons, wide backgrounds ("heroes") and logos with a
 * transparent background, found by the game's name on SteamGridDB (free artwork made for launchers).
 */
object WebArt {
    private const val TAG = "WebArt"
    private const val API = "https://www.steamgriddb.com/api/v2"
    private const val KEY = "d11d50414411b197d2a0ee6dc6d6a4d5"
    private val json = Json { ignoreUnknownKeys = true }

    enum class Kind(val path: String, val query: String) {
        ICON("icons", "mimes=image/png&types=static"),
        BACKGROUND("heroes", "mimes=image/png,image/jpeg&types=static"),
        TITLE("logos", "mimes=image/png&types=static"),
    }

    /** A game SteamGridDB knows. */
    data class Match(val id: Int, val name: String)

    /** One picture: [thumb] to show in the list, [full] to download when it's picked. */
    data class Art(val thumb: String, val full: String, val width: Int, val height: Int)

    /** Games whose name matches [name], best match first (a few, so the right one can be picked). */
    suspend fun search(name: String): List<Match> = withContext(Dispatchers.IO) {
        val term = name.trim()
        if (term.isEmpty()) return@withContext emptyList()
        val body = get("$API/search/autocomplete/" + URLEncoder.encode(term, "UTF-8").replace("+", "%20")) ?: return@withContext emptyList()
        body["data"]?.jsonArray?.mapNotNull { e ->
            val o = e.jsonObject
            val id = o["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            Match(id, o["name"]?.jsonPrimitive?.content ?: return@mapNotNull null)
        }.orEmpty().take(6)
    }

    /** Pictures of one kind for a game (up to 40, no adult or joke ones). */
    suspend fun art(gameId: Int, kind: Kind): List<Art> = withContext(Dispatchers.IO) {
        val body = get("$API/${kind.path}/game/$gameId?${kind.query}&nsfw=false&humor=false") ?: return@withContext emptyList()
        body["data"]?.jsonArray?.mapNotNull { e ->
            val o = e.jsonObject
            if (o["nsfw"]?.jsonPrimitive?.booleanOrNull == true) return@mapNotNull null
            val url = o["url"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val thumb = o["thumb"]?.jsonPrimitive?.content ?: url
            // .ico icons can't be decoded on Android: their PNG preview is 256 px, big enough for an icon
            val full = if (url.endsWith(".ico", ignoreCase = true)) thumb else url
            Art(thumb, full, o["width"]?.jsonPrimitive?.intOrNull ?: 0, o["height"]?.jsonPrimitive?.intOrNull ?: 0)
        }.orEmpty().take(40)
    }

    /** A song with a short preview clip (from the iTunes Store: free, no account needed). */
    data class Song(val title: String, val artist: String, val album: String, val preview: String, val artwork: String?)

    /** Songs matching [term], e.g. "Minecraft soundtrack": game themes, with a 30 second clip each. */
    suspend fun songs(term: String): List<Song> = withContext(Dispatchers.IO) {
        val t = term.trim()
        if (t.isEmpty()) return@withContext emptyList()
        try {
            val c = URL("https://itunes.apple.com/search?media=music&entity=song&limit=30&term=" + URLEncoder.encode(t, "UTF-8"))
                .openConnection() as HttpURLConnection
            c.connectTimeout = 10_000; c.readTimeout = 15_000
            c.setRequestProperty("User-Agent", "HRSLauncher")
            if (c.responseCode !in 200..299) return@withContext emptyList()
            val body = json.parseToJsonElement(c.inputStream.bufferedReader().readText()).jsonObject
            body["results"]?.jsonArray?.mapNotNull { e ->
                val o = e.jsonObject
                val preview = o["previewUrl"]?.jsonPrimitive?.content ?: return@mapNotNull null
                Song(
                    title = o["trackName"]?.jsonPrimitive?.content ?: return@mapNotNull null,
                    artist = o["artistName"]?.jsonPrimitive?.content.orEmpty(),
                    album = o["collectionName"]?.jsonPrimitive?.content.orEmpty(),
                    preview = preview,
                    artwork = o["artworkUrl100"]?.jsonPrimitive?.content,
                )
            }.orEmpty()
        } catch (e: Exception) {
            Log.w(TAG, "Song search failed: $t", e)
            emptyList()
        }
    }

    // ---------------- 3D models (Sketchfab: free downloadable models; most ask you to credit the maker) ----------------

    private const val SKETCHFAB = "https://api.sketchfab.com/v3"
    private const val SKETCHFAB_TOKEN = "8137b6ecc78e49a1988ea53f5391d7ce"
    /** Bigger models are left out: too heavy to spin on a handheld. */
    const val MAX_MODEL_BYTES = 30L * 1024 * 1024

    data class Model(val uid: String, val name: String, val author: String, val thumb: String?, val bytes: Long, val license: String)

    /** Downloadable models matching [term], small enough to use. */
    suspend fun models(term: String): List<Model> = withContext(Dispatchers.IO) {
        val t = term.trim()
        if (t.isEmpty()) return@withContext emptyList()
        try {
            val c = URL("$SKETCHFAB/search?type=models&downloadable=true&count=24&q=" + URLEncoder.encode(t, "UTF-8"))
                .openConnection() as HttpURLConnection
            c.connectTimeout = 10_000; c.readTimeout = 15_000
            c.setRequestProperty("User-Agent", "HRSLauncher")
            if (c.responseCode !in 200..299) return@withContext emptyList()
            val body = json.parseToJsonElement(c.inputStream.bufferedReader().readText()).jsonObject
            body["results"]?.jsonArray?.mapNotNull { e ->
                val o = e.jsonObject
                val glb = o["archives"]?.jsonObject?.get("glb")?.jsonObject
                val bytes = glb?.get("size")?.jsonPrimitive?.content?.toLongOrNull() ?: return@mapNotNull null
                if (bytes > MAX_MODEL_BYTES) return@mapNotNull null
                // a thumbnail around 400 px wide
                val thumb = o["thumbnails"]?.jsonObject?.get("images")?.jsonArray?.map { it.jsonObject }
                    ?.minByOrNull { kotlin.math.abs((it["width"]?.jsonPrimitive?.intOrNull ?: 0) - 400) }
                    ?.get("url")?.jsonPrimitive?.content
                Model(
                    uid = o["uid"]?.jsonPrimitive?.content ?: return@mapNotNull null,
                    name = o["name"]?.jsonPrimitive?.content ?: "Model",
                    author = o["user"]?.jsonObject?.get("displayName")?.jsonPrimitive?.content
                        ?: o["user"]?.jsonObject?.get("username")?.jsonPrimitive?.content ?: "",
                    thumb = thumb,
                    bytes = bytes,
                    license = o["license"]?.jsonObject?.get("label")?.jsonPrimitive?.content ?: "",
                )
            }.orEmpty()
        } catch (e: Exception) {
            Log.w(TAG, "Model search failed: $t", e)
            emptyList()
        }
    }

    /** A short-lived link to the model's .glb file. */
    suspend fun modelFileUrl(uid: String): String? = withContext(Dispatchers.IO) {
        try {
            val c = URL("$SKETCHFAB/models/$uid/download").openConnection() as HttpURLConnection
            c.connectTimeout = 10_000; c.readTimeout = 15_000
            c.setRequestProperty("Authorization", "Token $SKETCHFAB_TOKEN")
            c.setRequestProperty("User-Agent", "HRSLauncher")
            if (c.responseCode !in 200..299) return@withContext null
            json.parseToJsonElement(c.inputStream.bufferedReader().readText()).jsonObject["glb"]?.jsonObject?.get("url")?.jsonPrimitive?.content
        } catch (e: Exception) {
            Log.w(TAG, "No download for model $uid", e)
            null
        }
    }

    /** Downloads a picture (or a song clip) into the cache; the caller imports it, then deletes the file. */
    suspend fun download(context: Context, url: String): File? = withContext(Dispatchers.IO) {
        val file = File(context.cacheDir, "webart_${System.nanoTime()}")
        try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 10_000; c.readTimeout = 20_000
            c.setRequestProperty("User-Agent", "HRSLauncher")
            if (c.responseCode !in 200..299) return@withContext null
            var total = 0L
            c.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > 40L * 1024 * 1024) { file.delete(); return@withContext null }
                        out.write(buf, 0, n)
                    }
                }
            }
            file
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't download $url", e)
            file.delete()
            null
        }
    }

    private fun get(url: String): JsonObject? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000
        c.setRequestProperty("Authorization", "Bearer $KEY")
        c.setRequestProperty("User-Agent", "HRSLauncher")
        if (c.responseCode in 200..299) json.parseToJsonElement(c.inputStream.bufferedReader().readText()).jsonObject
        else { Log.w(TAG, "HTTP ${c.responseCode} for $url"); null }
    } catch (e: Exception) {
        Log.w(TAG, "Request failed: $url", e)
        null
    }
}
