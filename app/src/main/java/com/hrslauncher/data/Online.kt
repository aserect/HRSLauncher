package com.hrslauncher.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant

/** The HRS Online account this launcher is linked to. Only the refresh token is kept, never the password. */
@Serializable
data class OnlineAccount(
    val uid: String,
    val username: String,
    val email: String,
    val refreshToken: String,
)

/** A message in a chat or community room. */
data class OnlineMessage(val id: String, val from: String, val fromName: String?, val text: String, val at: Long)

/** A friend with what they're doing. */
data class OnlineFriend(val uid: String, val username: String, val playing: String?, val since: Long?, val lastSeen: Long?)

data class OnlineGame(val id: String, val name: String, val playMs: Long, val lastPlayed: Long?, val hidden: Boolean, val emulator: String?)

data class OnlineActivity(val name: String, val ms: Long, val at: Long, val gameId: String? = null)

data class OnlineRoom(val id: String, val name: String, val description: String)

class OnlineException(message: String) : Exception(message)

/**
 * Talks to HRS Online (Firebase Auth + Firestore, over their REST APIs, so no Google Play
 * services are needed). Everything here runs off the main thread.
 */
object Online {
    const val WEBSITE = "https://hrslauncher.github.io/hrs/"
    private const val KEY = "AIzaSyDls5R1SUJ8oUbJmYN38uYKWVBAuMK2a-4"
    private const val PROJECT = "hrs-launcher-online"
    private const val DOCS = "https://firestore.googleapis.com/v1/projects/$PROJECT/databases/(default)/documents"
    private val json = Json { ignoreUnknownKeys = true }

    private var idToken: String? = null
    private var idTokenFor: String? = null
    private var idTokenUntil = 0L

    // ---------------- HTTP ----------------

    private fun http(method: String, url: String, body: JsonElement? = null, token: String? = null): JsonElement {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = if (method == "PATCH") "POST" else method
        if (method == "PATCH") c.setRequestProperty("X-HTTP-Method-Override", "PATCH")
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.setRequestProperty("Content-Type", "application/json")
        token?.let { c.setRequestProperty("Authorization", "Bearer $it") }
        if (body != null) {
            c.doOutput = true
            c.outputStream.use { it.write(body.toString().toByteArray()) }
        }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) {
            val msg = runCatching { json.parseToJsonElement(text).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull }.getOrNull()
            throw OnlineException(friendly(msg ?: "HTTP $code"))
        }
        return if (text.isBlank()) JsonObject(emptyMap()) else json.parseToJsonElement(text)
    }

    private fun friendly(m: String): String = when {
        m.contains("CONFIGURATION_NOT_FOUND") -> "HRS Online accounts aren't switched on yet. Try again later."
        m.contains("INVALID_LOGIN_CREDENTIALS") || m.contains("INVALID_PASSWORD") || m.contains("EMAIL_NOT_FOUND") -> "Wrong email or password."
        m.contains("EMAIL_EXISTS") -> "That email already has an account. Sign in instead."
        m.contains("WEAK_PASSWORD") -> "Use at least 6 characters for the password."
        m.contains("INVALID_EMAIL") -> "That email doesn't look right."
        m.contains("TOO_MANY_ATTEMPTS") -> "Too many tries. Wait a minute and try again."
        m.contains("RESOURCE_EXHAUSTED") || m.contains("Quota exceeded", ignoreCase = true) ->
            "HRS Online reached its free daily limit. It works again later today."
        m.contains("PERMISSION_DENIED") -> "Not allowed."
        m.contains("ALREADY_EXISTS") -> "That already exists."
        else -> m
    }

    // ---------------- accounts ----------------

    private fun authCall(path: String, body: JsonObject): JsonObject =
        http("POST", "https://identitytoolkit.googleapis.com/v1/accounts:$path?key=$KEY", body).jsonObject

    suspend fun signIn(email: String, password: String): OnlineAccount = withContext(Dispatchers.IO) {
        val r = authCall("signInWithPassword", buildJsonObject { put("email", email); put("password", password); put("returnSecureToken", true) })
        val uid = r.str("localId")!!
        remember(uid, r)
        val user = getDoc("users/$uid")
        // "" = signed up somewhere without picking a username yet: the launcher asks for one
        val name = user?.let { fieldStr(it, "username") } ?: ""
        OnlineAccount(uid, name, email, r.str("refreshToken")!!)
    }

    /** Makes a new account with a unique username. */
    suspend fun signUp(email: String, password: String, username: String): OnlineAccount = withContext(Dispatchers.IO) {
        if (!Regex("^[A-Za-z0-9_]{3,20}$").matches(username)) throw OnlineException("Username: 3 to 20 letters, numbers or _.")
        val r = authCall("signUp", buildJsonObject { put("email", email); put("password", password); put("returnSecureToken", true) })
        val uid = r.str("localId")!!
        remember(uid, r)
        val acct = OnlineAccount(uid, username, email, r.str("refreshToken")!!)
        claimUsername(acct, username)
        acct
    }

    /** For an account made without a username (shouldn't happen, but just in case). */
    suspend fun claimUsername(acct: OnlineAccount, username: String) = withContext(Dispatchers.IO) {
        if (!Regex("^[A-Za-z0-9_]{3,20}$").matches(username)) throw OnlineException("Username: 3 to 20 letters, numbers or _.")
        try {
            http("PATCH", "$DOCS/usernames/${username.lowercase()}?currentDocument.exists=false", fields("uid" to acct.uid), token(acct))
        } catch (e: OnlineException) {
            throw OnlineException("That username is taken. Pick another one.")
        }
        http("PATCH", "$DOCS/users/${acct.uid}", fields("username" to username, "color" to "#3b82f6", "createdAt" to Instant.now()), token(acct))
    }

    private fun remember(uid: String, r: JsonObject) {
        idToken = r.str("idToken")
        idTokenFor = uid
        idTokenUntil = System.currentTimeMillis() + ((r.str("expiresIn")?.toLongOrNull() ?: 3600L) - 120) * 1000
    }

    private fun token(acct: OnlineAccount): String {
        val t = idToken
        if (t != null && idTokenFor == acct.uid && System.currentTimeMillis() < idTokenUntil) return t
        val body = "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(acct.refreshToken, "UTF-8")
        val c = URL("https://securetoken.googleapis.com/v1/token?key=$KEY").openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.doOutput = true
        c.connectTimeout = 10_000
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        c.outputStream.use { it.write(body.toByteArray()) }
        if (c.responseCode !in 200..299) throw OnlineException("Your HRS Online sign-in expired. Link your account again.")
        val r = json.parseToJsonElement(c.inputStream.bufferedReader().use { it.readText() }).jsonObject
        idToken = r.str("id_token")
        idTokenFor = acct.uid
        idTokenUntil = System.currentTimeMillis() + ((r.str("expires_in")?.toLongOrNull() ?: 3600L) - 120) * 1000
        return idToken!!
    }

    fun forget() { idToken = null; idTokenFor = null }

    // ---------------- Firestore values ----------------

    private fun value(v: Any?): JsonObject = when (v) {
        null -> buildJsonObject { put("nullValue", JsonNull) }
        is String -> buildJsonObject { put("stringValue", v) }
        is Boolean -> buildJsonObject { put("booleanValue", v) }
        is Int, is Long -> buildJsonObject { put("integerValue", v.toString()) }
        is Instant -> buildJsonObject { put("timestampValue", v.toString()) }
        else -> buildJsonObject { put("stringValue", v.toString()) }
    }

    private fun fields(vararg pairs: Pair<String, Any?>): JsonObject =
        buildJsonObject { put("fields", buildJsonObject { pairs.forEach { (k, v) -> put(k, value(v)) } }) }

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull

    private fun field(doc: JsonObject, k: String): JsonObject? = doc["fields"]?.jsonObject?.get(k)?.jsonObject
    private fun fieldStr(doc: JsonObject, k: String) = field(doc, k)?.str("stringValue")
    private fun fieldLong(doc: JsonObject, k: String) = field(doc, k)?.str("integerValue")?.toLongOrNull()
    private fun fieldBool(doc: JsonObject, k: String) = (field(doc, k)?.get("booleanValue") as? JsonPrimitive)?.booleanOrNull
    private fun fieldTime(doc: JsonObject, k: String) = field(doc, k)?.str("timestampValue")?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
    private fun docId(doc: JsonObject) = doc.str("name")?.substringAfterLast('/') ?: ""

    private fun getDoc(path: String, acct: OnlineAccount? = null): JsonObject? = try {
        val t = acct?.let { token(it) } ?: idToken
        http("GET", "$DOCS/$path", token = t).jsonObject
    } catch (e: OnlineException) {
        null
    } catch (e: java.io.IOException) {
        null   // no internet / timed out: treat as "not there" rather than failing the whole screen
    }

    private fun list(acct: OnlineAccount, path: String): List<JsonObject> {
        val r = http("GET", "$DOCS/$path?pageSize=300", token = token(acct)).jsonObject
        return r["documents"]?.jsonArray?.map { it.jsonObject } ?: emptyList()
    }

    /** A query on a collection under [parent] ("" = the root). */
    private fun query(acct: OnlineAccount, parent: String, collection: String, where: Triple<String, String, Any?>? = null, orderBy: String? = null, desc: Boolean = true, limit: Int = 50): List<JsonObject> {
        val q = buildJsonObject {
            put("structuredQuery", buildJsonObject {
                put("from", buildJsonArray { add(buildJsonObject { put("collectionId", collection) }) })
                if (where != null) put("where", buildJsonObject {
                    put("fieldFilter", buildJsonObject {
                        put("field", buildJsonObject { put("fieldPath", where.first) })
                        put("op", where.second)
                        put("value", value(where.third))
                    })
                })
                if (orderBy != null) put("orderBy", buildJsonArray {
                    add(buildJsonObject {
                        put("field", buildJsonObject { put("fieldPath", orderBy) })
                        put("direction", if (desc) "DESCENDING" else "ASCENDING")
                    })
                })
                put("limit", limit)
            })
        }
        val url = if (parent.isEmpty()) "$DOCS:runQuery" else "$DOCS/$parent:runQuery"
        val r = http("POST", url, q, token(acct)) as JsonArray
        return r.mapNotNull { it.jsonObject["document"]?.jsonObject }
    }

    private fun add(acct: OnlineAccount, path: String, vararg pairs: Pair<String, Any?>) =
        http("POST", "$DOCS/$path", fields(*pairs), token(acct))

    private fun set(acct: OnlineAccount, path: String, vararg pairs: Pair<String, Any?>) =
        http("PATCH", "$DOCS/$path", fields(*pairs), token(acct))

    private fun delete(acct: OnlineAccount, path: String) = http("DELETE", "$DOCS/$path", token = token(acct))

    /** Writes several changes at once, with "at" fields set to the server's time where listed. */
    private fun commit(acct: OnlineAccount, writes: List<JsonObject>) =
        http("POST", "$DOCS:commit".replace("/documents:commit", "/documents:commit"), buildJsonObject { put("writes", JsonArray(writes)) }, token(acct))

    private fun docName(path: String) = "projects/$PROJECT/databases/(default)/documents/$path"

    private fun createWithServerTime(path: String, timeField: String, vararg pairs: Pair<String, Any?>): JsonObject = buildJsonObject {
        put("update", buildJsonObject {
            put("name", docName(path))
            put("fields", buildJsonObject { pairs.forEach { (k, v) -> put(k, value(v)) } })
        })
        put("updateTransforms", buildJsonArray {
            add(buildJsonObject { put("fieldPath", timeField); put("setToServerValue", "REQUEST_TIME") })
        })
        put("currentDocument", buildJsonObject { put("exists", false) })
    }

    // ---------------- what you play ----------------

    /** "Now playing", or null when you stop. Hidden games show as just being online. */
    suspend fun setPlaying(acct: OnlineAccount, game: GameEntry?) = withContext(Dispatchers.IO) {
        val shown = game?.takeIf { !it.hiddenOnline }
        set(
            acct, "users/${acct.uid}/status/now",
            "playing" to shown?.name, "gameId" to shown?.id,
            "since" to (if (shown != null) Instant.now() else null), "lastSeen" to Instant.now(),
        )
    }

    /** "Online" heartbeat, without changing what you're playing. */
    suspend fun ping(acct: OnlineAccount) = withContext(Dispatchers.IO) {
        http("PATCH", "$DOCS/users/${acct.uid}/status/now?updateMask.fieldPaths=lastSeen", fields("lastSeen" to Instant.now()), token(acct))
    }

    /** Uploads your games and their hours. Games hidden on the website come back hidden here. Returns ids now hidden online. */
    suspend fun syncGames(acct: OnlineAccount, games: List<GameEntry>): Set<String> = withContext(Dispatchers.IO) {
        val remote = list(acct, "users/${acct.uid}/games").associate { docId(it) to (fieldBool(it, "hidden") ?: false) }
        val hidden = mutableSetOf<String>()
        games.filter { it.category == Category.GAME || it.rom != null }.forEach { g ->
            val h = remote[g.id] ?: g.hiddenOnline
            if (h) hidden += g.id
            set(
                acct, "users/${acct.uid}/games/${g.id}",
                "name" to g.name, "playMs" to g.playTimeMs,
                "lastPlayed" to (if (g.lastPlayedAt > 0) Instant.ofEpochMilli(g.lastPlayedAt) else null),
                "hidden" to h, "emulator" to g.rom?.emulatorLabel,
            )
        }
        hidden
    }

    /** A finished play session: adds it to your activity and updates the game's hours. */
    suspend fun recordPlay(acct: OnlineAccount, game: GameEntry, ms: Long, startedAt: Long) = withContext(Dispatchers.IO) {
        set(
            acct, "users/${acct.uid}/games/${game.id}",
            "name" to game.name, "playMs" to game.playTimeMs,
            "lastPlayed" to Instant.now(), "hidden" to game.hiddenOnline, "emulator" to game.rom?.emulatorLabel,
        )
        if (!game.hiddenOnline && ms >= 60_000) {
            add(acct, "users/${acct.uid}/activity", "gameId" to game.id, "name" to game.name, "ms" to ms, "start" to Instant.ofEpochMilli(startedAt), "at" to Instant.now())
        }
    }

    /** Hides or shows a game to friends. Hiding also removes it from your activity. */
    suspend fun setHidden(acct: OnlineAccount, game: GameEntry, hidden: Boolean) = withContext(Dispatchers.IO) {
        set(
            acct, "users/${acct.uid}/games/${game.id}",
            "name" to game.name, "playMs" to game.playTimeMs,
            "lastPlayed" to (if (game.lastPlayedAt > 0) Instant.ofEpochMilli(game.lastPlayedAt) else null),
            "hidden" to hidden, "emulator" to game.rom?.emulatorLabel,
        )
        if (hidden) query(acct, "users/${acct.uid}", "activity", Triple("gameId", "EQUAL", game.id), limit = 300).forEach {
            delete(acct, "users/${acct.uid}/activity/${docId(it)}")
        }
    }

    /** Takes a game off your profile completely: its hours and its activity. */
    suspend fun removeGame(acct: OnlineAccount, gameId: String) = withContext(Dispatchers.IO) {
        query(acct, "users/${acct.uid}", "activity", Triple("gameId", "EQUAL", gameId), limit = 300).forEach {
            delete(acct, "users/${acct.uid}/activity/${docId(it)}")
        }
        delete(acct, "users/${acct.uid}/games/$gameId")
    }

    // ---------------- friends ----------------

    private val names = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun usernameOf(acct: OnlineAccount, uid: String): String =
        names[uid] ?: (getDoc("users/$uid", acct)?.let { fieldStr(it, "username") } ?: "Unknown").also { names[uid] = it }

    suspend fun friends(acct: OnlineAccount): List<OnlineFriend> = withContext(Dispatchers.IO) {
        val ids = list(acct, "users/${acct.uid}/friends").map { docId(it) }
        // every friend at once (not one after another), and one friend failing never hides the others
        kotlinx.coroutines.coroutineScope {
            ids.map { uid ->
                async {
                    val st = runCatching { getDoc("users/$uid/status/now", acct) }.getOrNull()
                    val name = runCatching { usernameOf(acct, uid) }.getOrDefault(names[uid] ?: "Friend")
                    OnlineFriend(uid, name, st?.let { fieldStr(it, "playing") }, st?.let { fieldTime(it, "since") }, st?.let { fieldTime(it, "lastSeen") })
                }
            }.map { it.await() }
        }.sortedWith(compareByDescending<OnlineFriend> { it.playing != null }.thenByDescending { it.lastSeen ?: 0 })
    }

    /** Friend requests sent to you: (uid, username). */
    suspend fun requests(acct: OnlineAccount): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        list(acct, "users/${acct.uid}/requests").map { docId(it) to (fieldStr(it, "fromName") ?: "?") }
    }

    /** Sends a friend request by username (or accepts theirs if they already asked). Returns a message to show. */
    suspend fun addFriend(acct: OnlineAccount, username: String): String = withContext(Dispatchers.IO) {
        val u = getDoc("usernames/${username.trim().lowercase()}", acct) ?: return@withContext "No one has that username."
        val uid = fieldStr(u, "uid") ?: return@withContext "No one has that username."
        if (uid == acct.uid) return@withContext "That's you!"
        if (getDoc("users/${acct.uid}/friends/$uid", acct) != null) return@withContext "You're already friends."
        if (getDoc("users/${acct.uid}/requests/$uid", acct) != null) { acceptBlocking(acct, uid); return@withContext "You're now friends!" }
        set(acct, "users/$uid/requests/${acct.uid}", "fromName" to acct.username, "at" to Instant.now())
        "Friend request sent."
    }

    private fun acceptBlocking(acct: OnlineAccount, from: String) {
        commit(acct, listOf(
            buildJsonObject { put("update", buildJsonObject { put("name", docName("users/${acct.uid}/friends/$from")); put("fields", buildJsonObject { put("since", value(Instant.now())) }) }) },
            buildJsonObject { put("update", buildJsonObject { put("name", docName("users/$from/friends/${acct.uid}")); put("fields", buildJsonObject { put("since", value(Instant.now())) }) }) },
            buildJsonObject { put("delete", docName("users/${acct.uid}/requests/$from")) },
        ))
    }

    suspend fun accept(acct: OnlineAccount, from: String) = withContext(Dispatchers.IO) { acceptBlocking(acct, from) }
    suspend fun decline(acct: OnlineAccount, from: String) = withContext(Dispatchers.IO) { delete(acct, "users/${acct.uid}/requests/$from") }

    /** A friend's games that aren't hidden, most played first. */
    suspend fun friendGames(acct: OnlineAccount, uid: String): List<OnlineGame> = withContext(Dispatchers.IO) {
        query(acct, "users/$uid", "games", Triple("hidden", "EQUAL", false), limit = 300).map {
            OnlineGame(docId(it), fieldStr(it, "name") ?: "?", fieldLong(it, "playMs") ?: 0, fieldTime(it, "lastPlayed"), false, fieldStr(it, "emulator"))
        }.sortedByDescending { it.playMs }
    }

    suspend fun friendActivity(acct: OnlineAccount, uid: String): List<OnlineActivity> = withContext(Dispatchers.IO) {
        query(acct, "users/$uid", "activity", orderBy = "at", limit = 30).map {
            OnlineActivity(fieldStr(it, "name") ?: "?", fieldLong(it, "ms") ?: 0, fieldTime(it, "at") ?: 0, fieldStr(it, "gameId"))
        }
    }

    // ---------------- voice calls (signalling only; the audio goes straight between the two devices) ----------------

    data class CallInfo(val from: String, val to: String, val state: String, val offer: String?, val answer: String?, val at: Long?)
    data class Candidate(val id: String, val candidate: String, val sdpMid: String?, val sdpMLineIndex: Int)

    suspend fun friendIds(acct: OnlineAccount): List<String> = withContext(Dispatchers.IO) { list(acct, "users/${acct.uid}/friends").map { docId(it) } }

    suspend fun nameOf(acct: OnlineAccount, uid: String): String = withContext(Dispatchers.IO) { usernameOf(acct, uid) }

    /** Calls addressed to you, in ONE question to the server (instead of asking about every friend). */
    suspend fun incomingCalls(acct: OnlineAccount): List<CallInfo> = withContext(Dispatchers.IO) {
        query(acct, "", "calls", Triple("to", "EQUAL", acct.uid), limit = 10).map {
            CallInfo(fieldStr(it, "from") ?: "", fieldStr(it, "to") ?: "", fieldStr(it, "state") ?: "", fieldStr(it, "offer"), fieldStr(it, "answer"), fieldTime(it, "at"))
        }
    }

    suspend fun call(acct: OnlineAccount, friend: String): CallInfo? = withContext(Dispatchers.IO) {
        getDoc("calls/${chatId(acct.uid, friend)}", acct)?.let {
            CallInfo(fieldStr(it, "from") ?: "", fieldStr(it, "to") ?: "", fieldStr(it, "state") ?: "", fieldStr(it, "offer"), fieldStr(it, "answer"), fieldTime(it, "at"))
        }
    }

    /** Clears the network addresses left from an earlier call (before a new one starts). */
    suspend fun clearCandidates(acct: OnlineAccount, friend: String) = withContext(Dispatchers.IO) {
        val id = chatId(acct.uid, friend)
        for (side in listOf("callerCandidates", "calleeCandidates")) {
            runCatching { list(acct, "calls/$id/$side").forEach { delete(acct, "calls/$id/$side/${docId(it)}") } }
        }
    }

    /** Rings [friend] with an offer. */
    suspend fun startCall(acct: OnlineAccount, friend: String, offer: String) = withContext(Dispatchers.IO) {
        val id = chatId(acct.uid, friend)
        set(acct, "calls/$id", "from" to acct.uid, "to" to friend, "state" to "ringing", "offer" to offer, "answer" to null, "at" to Instant.now())
    }

    suspend fun answerCall(acct: OnlineAccount, friend: String, answer: String) = withContext(Dispatchers.IO) {
        http("PATCH", "$DOCS/calls/${chatId(acct.uid, friend)}?updateMask.fieldPaths=answer&updateMask.fieldPaths=state", fields("answer" to answer, "state" to "active"), token(acct))
    }

    suspend fun endCall(acct: OnlineAccount, friend: String) = withContext(Dispatchers.IO) {
        runCatching { http("PATCH", "$DOCS/calls/${chatId(acct.uid, friend)}?updateMask.fieldPaths=state", fields("state" to "ended"), token(acct)) }
    }

    suspend fun addCandidate(acct: OnlineAccount, friend: String, side: String, candidate: String, sdpMid: String?, index: Int) = withContext(Dispatchers.IO) {
        add(acct, "calls/${chatId(acct.uid, friend)}/$side", "candidate" to candidate, "sdpMid" to sdpMid, "sdpMLineIndex" to index)
    }

    suspend fun candidates(acct: OnlineAccount, friend: String, side: String): List<Candidate> = withContext(Dispatchers.IO) {
        list(acct, "calls/${chatId(acct.uid, friend)}/$side").map {
            Candidate(docId(it), fieldStr(it, "candidate") ?: "", fieldStr(it, "sdpMid"), (fieldLong(it, "sdpMLineIndex") ?: 0).toInt())
        }
    }

    // ---------------- chats ----------------

    fun chatId(a: String, b: String) = listOf(a, b).sorted().joinToString("_")

    private fun messages(acct: OnlineAccount, parent: String): List<OnlineMessage> =
        query(acct, parent, "messages", orderBy = "at", limit = 100).map {
            OnlineMessage(docId(it), fieldStr(it, "from") ?: "", fieldStr(it, "fromName"), fieldStr(it, "text") ?: "", fieldTime(it, "at") ?: 0)
        }.reversed()

    suspend fun chat(acct: OnlineAccount, friend: String) = withContext(Dispatchers.IO) { messages(acct, "chats/${chatId(acct.uid, friend)}") }

    suspend fun send(acct: OnlineAccount, friend: String, text: String) = withContext(Dispatchers.IO) {
        val id = java.util.UUID.randomUUID().toString().replace("-", "")
        commit(acct, listOf(createWithServerTime("chats/${chatId(acct.uid, friend)}/messages/$id", "at", "from" to acct.uid, "text" to text.take(1000))))
    }

    /** Deletes one of your own messages in a chat with a friend. */
    suspend fun deleteMessage(acct: OnlineAccount, friend: String, id: String) = withContext(Dispatchers.IO) {
        delete(acct, "chats/${chatId(acct.uid, friend)}/messages/$id")
    }

    /** Deletes one of your own messages in a community chat. */
    suspend fun deleteRoomMessage(acct: OnlineAccount, room: String, id: String) = withContext(Dispatchers.IO) {
        delete(acct, "rooms/$room/messages/$id")
    }

    /** The newest message in the chat with a friend (for message notifications). */
    suspend fun latestMessage(acct: OnlineAccount, friend: String): OnlineMessage? = withContext(Dispatchers.IO) {
        query(acct, "chats/${chatId(acct.uid, friend)}", "messages", orderBy = "at", limit = 1).firstOrNull()?.let {
            OnlineMessage(docId(it), fieldStr(it, "from") ?: "", null, fieldStr(it, "text") ?: "", fieldTime(it, "at") ?: 0)
        }
    }

    // ---------------- game pictures (icon + banner, so friends see the game as you set it up) ----------------

    /** Uploads a game's icon and banner (data: URLs, small). [sig] says which pictures they were made from. */
    suspend fun setGameArt(acct: OnlineAccount, gameId: String, icon: String?, banner: String?, sig: String) = withContext(Dispatchers.IO) {
        set(acct, "users/${acct.uid}/gameArt/$gameId", "icon" to icon, "banner" to banner, "sig" to sig)
    }

    /** A friend's (or your own) picture for a game: icon and banner as data: URLs, either may be null. */
    suspend fun gameArt(acct: OnlineAccount, uid: String, gameId: String): Pair<String?, String?>? = withContext(Dispatchers.IO) {
        getDoc("users/$uid/gameArt/$gameId", acct)?.let { fieldStr(it, "icon") to fieldStr(it, "banner") }
    }

    suspend fun rooms(acct: OnlineAccount): List<OnlineRoom> = withContext(Dispatchers.IO) {
        list(acct, "rooms").map { Triple(it, docId(it), fieldLong(it, "order") ?: 99) }.sortedBy { it.third }
            .map { (d, id, _) -> OnlineRoom(id, fieldStr(d, "name") ?: id, fieldStr(d, "description") ?: "") }
    }

    suspend fun room(acct: OnlineAccount, id: String) = withContext(Dispatchers.IO) { messages(acct, "rooms/$id") }
}
