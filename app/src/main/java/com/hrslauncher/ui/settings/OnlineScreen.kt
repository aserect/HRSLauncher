package com.hrslauncher.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import com.hrslauncher.data.LauncherData
import com.hrslauncher.data.Online
import com.hrslauncher.data.OnlineAccount
import com.hrslauncher.data.OnlineActivity
import com.hrslauncher.data.OnlineFriend
import com.hrslauncher.data.OnlineGame
import com.hrslauncher.data.OnlineMessage
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.asImageBitmap
import com.hrslauncher.ui.components.focusRing
import com.hrslauncher.ui.components.PsDialog
import com.hrslauncher.data.OnlineRoom
import com.hrslauncher.ui.LauncherViewModel
import com.hrslauncher.ui.components.BeamBackground
import com.hrslauncher.ui.components.PsPillButton
import com.hrslauncher.ui.components.PsTextField
import com.hrslauncher.ui.components.RequestInitialFocus
import com.hrslauncher.ui.components.psStyle
import com.hrslauncher.ui.theme.Ps
import com.hrslauncher.ui.theme.u
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** "2h 15m" */
internal fun playTime(ms: Long): String {
    val m = ms / 60_000
    return when {
        m < 1 -> "< 1m"
        m < 60 -> "${m}m"
        else -> "${m / 60}h ${m % 60}m"
    }
}

private fun ago(at: Long?): String {
    if (at == null || at == 0L) return "a while ago"
    val s = (System.currentTimeMillis() - at) / 1000
    return when {
        s < 90 -> "just now"
        s < 3600 -> "${s / 60}m ago"
        s < 86400 -> "${s / 3600}h ago"
        else -> "${s / 86400}d ago"
    }
}

/** "Playing X · 20m", "Online" or "Last seen 2h ago". Playing counts for up to 12 hours. */
private fun statusOf(f: OnlineFriend): Pair<String, Boolean> {
    val now = System.currentTimeMillis()
    return when {
        f.playing != null && f.since != null && now - f.since < 12 * 3600_000L -> "Playing ${f.playing} · ${playTime(now - f.since)}" to true
        f.lastSeen != null && now - f.lastSeen < 3 * 60_000L -> "Online" to false
        else -> "Last seen ${ago(f.lastSeen)}" to false
    }
}

/**
 * HRS Online in the launcher: link your account, friends and what they're playing, their games and
 * hours, private messages, community chats (read here, post on the website) and your Activity Log.
 */
@Composable
fun OnlineScreen(vm: LauncherViewModel, data: LauncherData) {
    val acct = data.settings.account
    var page by remember { mutableStateOf(if (acct == null) "account" else "friends") }
    BackHandler {
        page = when {
            page.startsWith("friend:") -> "friends"
            page.startsWith("chat:") -> "friend:" + page.substringAfter(':')
            page.startsWith("room:") -> "community"
            else -> { vm.back(); page }
        }
    }
    val first = remember { FocusRequester() }
    RequestInitialFocus(first)
    Box(Modifier.fillMaxSize()) {
        BeamBackground(particles = false)
        Text("HRS Online", style = psStyle(40, FontWeight.Light), modifier = Modifier.padding(start = 86.u, top = 78.u))
        Row(Modifier.fillMaxSize().padding(start = 70.u, end = 70.u, top = 170.u, bottom = 40.u)) {
            Column(Modifier.width(430.u)) {
                SettingsRow(Icons.Filled.People, "Friends", null, Modifier.focusRequester(first), divider = false) { page = "friends" }
                SettingsRow(Icons.Filled.Forum, "Community", null, divider = false) { page = "community" }
                SettingsRow(Icons.Filled.History, "Activity Log", null, divider = false) { page = "activity" }
                SettingsRow(Icons.Filled.Person, "Account", acct?.username ?: "Link", divider = false) { page = "account" }
            }
            Spacer(Modifier.width(40.u))
            Column(Modifier.weight(1f).widthIn(max = 1200.u).verticalScroll(rememberScrollState())) {
                when {
                    page == "activity" -> ActivityPage(vm, data)
                    page == "account" || acct == null -> AccountPage(vm, acct) { page = "friends" }
                    page == "friends" -> FriendsPage(vm, acct) { page = "friend:$it" }
                    page.startsWith("friend:") -> FriendPage(acct, page.substringAfter(':')) { page = "chat:" + page.substringAfter(':') }
                    page.startsWith("chat:") -> ChatPage(acct, page.substringAfter(':'))
                    page == "community" -> CommunityPage(acct) { page = "room:$it" }
                    page.startsWith("room:") -> RoomPage(acct, page.substringAfter(':'))
                }
            }
        }
    }
}

@Composable
private fun Note(text: String, color: Color = Ps.TextDim) {
    Text(text, style = psStyle(22, color = color), modifier = Modifier.padding(start = 26.u, top = 8.u, bottom = 8.u))
}

// ---------- account ----------

@Composable
private fun AccountPage(vm: LauncherViewModel, acct: OnlineAccount?, onLinked: () -> Unit) {
    val scope = rememberCoroutineScope()
    if (acct != null) {
        SectionTitle("Your Account")
        SettingsRow(Icons.Filled.Person, acct.username, null, subtitle = acct.email) {}
        SettingsRow(Icons.Filled.Sync, "Sync My Games Now", null, subtitle = "Uploads your games and hours. Hidden games stay hidden") {
            vm.syncOnline(); vm.showToast("Syncing your games…")
        }
        SettingsRow(Icons.Filled.Public, "Website", Online.WEBSITE.removePrefix("https://"), subtitle = "Sign in there to message friends and post in community chats") {}
        SettingsRow(Icons.Filled.LinkOff, "Unlink Account", null, subtitle = "HRSLauncher goes back to fully offline", divider = false) { vm.unlinkAccount() }
        return
    }
    var creating by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<OnlineAccount?>(null) }   // signed in, still needs a username
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    SectionTitle(if (pending != null) "Pick a Username" else if (creating) "Create an HRS Online Account" else "Link Your HRS Online Account")
    Note("Optional. Linking lets friends see what you're playing and your hours. Without it, HRSLauncher stays fully offline.")
    val fieldMod = Modifier.fillMaxWidth().padding(horizontal = 26.u, vertical = 8.u)
    if (pending == null) {
        PsTextField(email, { email = it.trim() }, "Email", fieldMod, maxLength = 80)
        PsTextField(password, { password = it }, "Password (6 or more characters)", fieldMod, title = "Password", maxLength = 60, secret = true)
    }
    if (creating || pending != null) PsTextField(name, { name = it.trim() }, "Username (3 to 20 letters, numbers or _)", fieldMod, title = "Username", maxLength = 20)
    if (error.isNotEmpty()) Note(error, Color(0xFFFF7A70))
    Row(Modifier.padding(start = 26.u, top = 12.u), horizontalArrangement = Arrangement.spacedBy(18.u)) {
        PsPillButton(
            if (busy) "Please wait…" else if (pending != null) "Save Username" else if (creating) "Create Account" else "Sign In",
            {
                if (busy) return@PsPillButton
                busy = true; error = ""
                scope.launch {
                    try {
                        val p = pending
                        val done = when {
                            p != null -> { Online.claimUsername(p, name); p.copy(username = name) }
                            creating -> Online.signUp(email, password, name)
                            else -> Online.signIn(email, password)
                        }
                        if (done.username.isEmpty()) pending = done
                        else { vm.linkAccount(done); onLinked() }
                    } catch (e: Exception) {
                        error = e.message ?: "Couldn't connect. Check your internet."
                    }
                    busy = false
                }
            },
            strong = true, width = 380, height = 76, textSize = 26,
        )
        if (pending == null) PsPillButton(if (creating) "I Have an Account" else "Create an Account", { creating = !creating; error = "" }, width = 380, height = 76, textSize = 26)
    }
    Note("Forgot your password? Reset it on ${Online.WEBSITE.removePrefix("https://")}")
}

// ---------- friends ----------

@Composable
private fun FriendsPage(vm: LauncherViewModel, acct: OnlineAccount, onOpen: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var friends by remember { mutableStateOf<List<OnlineFriend>?>(null) }
    var requests by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var refresh by remember { mutableStateOf(0) }
    var add by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    LaunchedEffect(acct.uid, refresh) {
        while (true) {
            // friends first, and on their own: a problem with requests mustn't keep the list from showing
            runCatching { Online.friends(acct) }
                .onSuccess { friends = it; error = "" }
                .onFailure { error = it.message ?: "Couldn't connect. Check your internet." }
            runCatching { requests = Online.requests(acct) }
            delay(30_000)
        }
    }
    SectionTitle("Add a Friend")
    Row(Modifier.padding(horizontal = 26.u, vertical = 8.u), verticalAlignment = Alignment.CenterVertically) {
        PsTextField(add, { add = it.trim() }, "Their username", Modifier.weight(1f), title = "Friend's username", maxLength = 20)
        Spacer(Modifier.width(18.u))
        PsPillButton("Send Request", {
            if (add.isNotBlank()) scope.launch {
                vm.showToast(runCatching { Online.addFriend(acct, add) }.getOrElse { it.message ?: "Couldn't send it." })
                add = ""; refresh++
            }
        }, icon = Icons.Filled.PersonAdd, width = 340, height = 76, textSize = 26)
    }
    if (error.isNotEmpty()) Note(error, Color(0xFFFF7A70))
    if (requests.isNotEmpty()) {
        SectionTitle("Friend Requests")
        requests.forEach { (uid, name) ->
            SettingsRow(Icons.Filled.PersonAdd, name, "Accept", subtitle = "Wants to be friends. Options button: decline") {
                scope.launch { runCatching { Online.accept(acct, uid) }; vm.showToast("You and $name are now friends."); refresh++ }
            }
            SettingsRow(null, "Decline $name", null) { scope.launch { runCatching { Online.decline(acct, uid) }; refresh++ } }
        }
    }
    SectionTitle("Friends")
    val list = friends
    when {
        list == null -> Note("Loading…")
        list.isEmpty() -> Note("No friends yet. Add one by username above, or on the website.")
        else -> list.forEach { f ->
            val (text, playing) = statusOf(f)
            SettingsRow(if (playing) Icons.Filled.SportsEsports else Icons.Filled.Person, f.username, null, subtitle = text) { onOpen(f.uid) }
        }
    }
}

@Composable
private fun FriendPage(acct: OnlineAccount, uid: String, onMessage: () -> Unit) {
    var friend by remember { mutableStateOf<OnlineFriend?>(null) }
    var games by remember { mutableStateOf<List<OnlineGame>?>(null) }
    var acts by remember { mutableStateOf<List<OnlineActivity>>(emptyList()) }
    LaunchedEffect(uid) {
        runCatching { friend = Online.friends(acct).find { it.uid == uid } }
        runCatching { games = Online.friendGames(acct, uid) }.onFailure { games = emptyList() }
        runCatching { acts = Online.friendActivity(acct, uid) }
    }
    val f = friend
    SectionTitle(f?.username ?: "…")
    if (f != null) Note(statusOf(f).first, if (statusOf(f).second) Color(0xFF5BD68F) else Ps.TextDim)
    SettingsRow(Icons.Filled.Chat, "Message", null) { onMessage() }
    VoiceChatRow(acct, uid, f?.username ?: "")
    SectionTitle("Games")
    val g = games
    when {
        g == null -> Note("Loading…")
        g.isEmpty() -> Note("No games to show.")
        else -> g.forEach {
            GameRow(acct, uid, it.id, it.name, playTime(it.playMs), listOfNotNull(it.emulator, it.lastPlayed?.let { t -> "Last played ${ago(t)}" }).joinToString(" · ").ifEmpty { null })
        }
    }
    if (acts.isNotEmpty()) {
        SectionTitle("Recent Activity")
        acts.forEach { GameRow(acct, uid, it.gameId, it.name, playTime(it.ms), ago(it.at)) }
    }
}

/** Pictures friends set up for their games, kept while HRSLauncher is open. */
private object FriendArt {
    val cache = mutableMapOf<String, Pair<android.graphics.Bitmap?, android.graphics.Bitmap?>>()
}

/** A game on a friend's page, shown with the icon and banner they use in their launcher. */
@Composable
private fun GameRow(acct: OnlineAccount, uid: String, gameId: String?, name: String, value: String, subtitle: String?) {
    val key = "$uid/$gameId"
    var art by remember(key) { mutableStateOf(FriendArt.cache[key]) }
    LaunchedEffect(key) {
        if (gameId == null || art != null) return@LaunchedEffect
        val r = runCatching { Online.gameArt(acct, uid, gameId) }.getOrNull()
        val decoded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.hrslauncher.data.GameArtSync.decode(r?.first) to com.hrslauncher.data.GameArtSync.decode(r?.second)
        }
        FriendArt.cache[key] = decoded
        art = decoded
    }
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val ring by com.hrslauncher.ui.components.animateFocus(focused)
    val shape = RoundedCornerShape(16.u)
    Box(
        Modifier.padding(horizontal = 26.u, vertical = 8.u).fillMaxWidth().height(130.u)
            .focusRing(ring, shape, 2.u, 6.u)
            .clip(shape).background(Color.White.copy(alpha = 0.06f))
            .clickable(interactionSource = src, indication = null) {},
    ) {
        art?.second?.let { b ->
            androidx.compose.foundation.Image(b.asImageBitmap(), null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.85f), Color.Black.copy(alpha = 0.35f)))))
        }
        Row(Modifier.fillMaxSize().padding(horizontal = 18.u), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(94.u).clip(RoundedCornerShape(14.u)).background(Color.White.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
                art?.first?.let { b -> androidx.compose.foundation.Image(b.asImageBitmap(), null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                    ?: androidx.compose.material3.Icon(Icons.Filled.SportsEsports, null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(48.u))
            }
            Spacer(Modifier.width(22.u))
            Column(Modifier.weight(1f)) {
                Text(name, style = psStyle(28, FontWeight.Medium, Color.White), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, style = psStyle(20, color = Color.White.copy(alpha = 0.7f)), maxLines = 1)
            }
            Text(value, style = psStyle(24, color = Color.White.copy(alpha = 0.85f)))
        }
    }
}

// ---------- chats ----------

@Composable
private fun Bubble(m: OnlineMessage, mine: Boolean, onDelete: (() -> Unit)? = null) {
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val ring by com.hrslauncher.ui.components.animateFocus(focused)
    val shape = RoundedCornerShape(18.u)
    Box(Modifier.fillMaxWidth().padding(horizontal = 26.u, vertical = 6.u), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(
            Modifier.widthIn(max = 860.u)
                // your own message: select it to delete it
                .then(if (onDelete != null) Modifier.focusRing(ring, shape, 2.u, 6.u).clickable(interactionSource = src, indication = null) { onDelete() } else Modifier)
                .clip(shape)
                .background(if (mine) Color(0xFF2F6FDE) else Color.White.copy(alpha = 0.1f))
                .padding(horizontal = 22.u, vertical = 12.u)
        ) {
            if (!mine && m.fromName != null) Text(m.fromName, style = psStyle(18, FontWeight.SemiBold, Color.White.copy(alpha = 0.7f)))
            Text(m.text, style = psStyle(24, color = Color.White))
        }
    }
}

@Composable
private fun ChatPage(acct: OnlineAccount, uid: String) {
    val scope = rememberCoroutineScope()
    var msgs by remember { mutableStateOf<List<OnlineMessage>>(emptyList()) }
    var name by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(uid) { runCatching { name = Online.friends(acct).find { it.uid == uid }?.username ?: "" } }
    LaunchedEffect(uid, tick) {
        while (true) { runCatching { msgs = Online.chat(acct, uid) }; delay(3_000) }
    }
    var deleting by remember { mutableStateOf<OnlineMessage?>(null) }
    SectionTitle(if (name.isEmpty()) "Messages" else "Messages with $name")
    if (msgs.isEmpty()) Note("No messages yet. Say hi!")
    else Note("Select one of your messages to delete it.")
    msgs.forEach { m -> Bubble(m, m.from == acct.uid, if (m.from == acct.uid) ({ deleting = m }) else null) }
    deleting?.let { m ->
        PsDialog(
            title = "Delete Message?",
            message = "\"${m.text.take(120)}\"\n\nIt's deleted for both of you.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                deleting = null
                msgs = msgs.filter { it.id != m.id }
                scope.launch { runCatching { Online.deleteMessage(acct, uid, m.id) } }
            },
            onDismiss = { deleting = null },
        )
    }
    Row(Modifier.padding(horizontal = 26.u, vertical = 14.u), verticalAlignment = Alignment.CenterVertically) {
        PsTextField(text, { text = it }, "Write a message", Modifier.weight(1f), title = "Message", maxLength = 1000, singleLine = false, onDone = {})
        Spacer(Modifier.width(18.u))
        PsPillButton("Send", {
            val t = text.trim()
            if (t.isNotEmpty()) scope.launch {
                runCatching { Online.send(acct, uid, t) }.onSuccess { text = ""; tick++ }
            }
        }, icon = Icons.Filled.Chat, strong = true, width = 220, height = 76, textSize = 26)
    }
}

@Composable
private fun CommunityPage(acct: OnlineAccount, onOpen: (String) -> Unit) {
    var rooms by remember { mutableStateOf<List<OnlineRoom>?>(null) }
    LaunchedEffect(Unit) { rooms = runCatching { Online.rooms(acct) }.getOrDefault(emptyList()) }
    SectionTitle("Community Chats")
    Note("Read them here. To post, use the website: ${Online.WEBSITE.removePrefix("https://")}")
    rooms?.forEach { r -> SettingsRow(Icons.Filled.Forum, "# ${r.name}", null, subtitle = r.description) { onOpen(r.id) } } ?: Note("Loading…")
}

@Composable
private fun RoomPage(acct: OnlineAccount, id: String) {
    val scope = rememberCoroutineScope()
    var msgs by remember { mutableStateOf<List<OnlineMessage>?>(null) }
    var deleting by remember { mutableStateOf<OnlineMessage?>(null) }
    deleting?.let { dm ->
        PsDialog(
            title = "Delete Message?",
            message = "\"${dm.text.take(120)}\"\n\nIt's deleted for everyone.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                deleting = null
                msgs = msgs?.filter { it.id != dm.id }
                scope.launch { runCatching { Online.deleteRoomMessage(acct, id, dm.id) } }
            },
            onDismiss = { deleting = null },
        )
    }
    LaunchedEffect(id) { while (true) { runCatching { msgs = Online.room(acct, id) }; delay(5_000) } }
    SectionTitle("# $id")
    Note("Posting is on the website: ${Online.WEBSITE.removePrefix("https://")}")
    val m = msgs
    when {
        m == null -> Note("Loading…")
        m.isEmpty() -> Note("No messages yet.")
        else -> m.forEach { x -> Bubble(x, x.from == acct.uid, if (x.from == acct.uid) ({ deleting = x }) else null) }
    }
}

// ---------- activity log ----------

@Composable
private fun ActivityPage(vm: LauncherViewModel, data: LauncherData) {
    val pid = vm.activeProfile(data)?.id
    val mine = remember(data.activity, pid) { data.activity.filter { it.profileId == pid }.asReversed() }
    val now = System.currentTimeMillis()
    val day = 24 * 3600_000L
    SectionTitle("Activity Log")
    Note("Today ${playTime(mine.filter { now - it.startedAt < day }.sumOf { it.ms })}   ·   This week ${playTime(mine.filter { now - it.startedAt < 7 * day }.sumOf { it.ms })}   ·   All time ${playTime(mine.sumOf { it.ms })}")
    if (mine.isEmpty()) Note("Nothing yet. Play something from HRSLauncher and it shows up here.")
    val fmt = java.text.SimpleDateFormat("EEE d MMM, h:mm a", java.util.Locale.getDefault())
    mine.take(200).forEach { r ->
        SettingsRow(Icons.Filled.SportsEsports, r.name, playTime(r.ms), subtitle = fmt.format(java.util.Date(r.startedAt))) {}
    }
}

/** "Voice Chat" with a friend (asks for the microphone the first time). */
@Composable
private fun VoiceChatRow(acct: OnlineAccount, uid: String, name: String) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val voice by com.hrslauncher.data.VoiceChat.state.collectAsState()
    val mic = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) com.hrslauncher.data.VoiceChat.call(acct, uid, name)
    }
    val inThisCall = when (val v = voice) {
        is com.hrslauncher.data.VoiceState.Connected -> v.uid == uid
        is com.hrslauncher.data.VoiceState.Calling -> v.uid == uid
        else -> false
    }
    SettingsRow(
        if (inThisCall) Icons.Filled.CallEnd else Icons.Filled.Mic,
        if (inThisCall) "Leave Voice Chat" else "Voice Chat",
        when (voice) { is com.hrslauncher.data.VoiceState.Calling -> if (inThisCall) "Calling…" else null; is com.hrslauncher.data.VoiceState.Connected -> if (inThisCall) "Connected" else null; else -> null },
        subtitle = "Talk with $name. Keeps going while you play",
    ) {
        when {
            inThisCall -> com.hrslauncher.data.VoiceChat.hangUp()
            androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED ->
                com.hrslauncher.data.VoiceChat.call(acct, uid, name)
            else -> mic.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }
}
