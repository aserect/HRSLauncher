package com.hrslauncher.ui.home

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import com.hrslauncher.ui.components.focusRing
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.ContextCompat
import com.hrslauncher.data.Category
import com.hrslauncher.data.GameEntry
import com.hrslauncher.data.LauncherData
import com.hrslauncher.data.Online
import com.hrslauncher.data.OnlineAccount
import com.hrslauncher.data.OnlineFriend
import com.hrslauncher.data.OnlineMessage
import com.hrslauncher.data.VoiceChat
import com.hrslauncher.data.VoiceState
import com.hrslauncher.ui.LauncherViewModel
import com.hrslauncher.ui.Screen
import com.hrslauncher.ui.components.ArtImage
import com.hrslauncher.ui.components.Avatar
import com.hrslauncher.ui.components.ClockText
import com.hrslauncher.ui.components.PsPillButton
import com.hrslauncher.ui.components.PsTextField
import com.hrslauncher.ui.components.RequestInitialFocus
import com.hrslauncher.ui.components.RestoreFocusOnClose
import com.hrslauncher.ui.components.TrackOverlay
import com.hrslauncher.ui.components.UiSounds
import com.hrslauncher.ui.components.absorbTaps
import com.hrslauncher.ui.components.findActivity
import com.hrslauncher.ui.components.focusSound
import com.hrslauncher.ui.components.psStyle
import com.hrslauncher.ui.components.trapFocus
import com.hrslauncher.ui.theme.u
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Panel = Color(0xF0101216)

private fun hm(ms: Long): String {
    val m = ms / 60_000
    return if (m < 60) "${m}m" else "${m / 60}h ${m % 60}m"
}

private fun friendStatus(f: OnlineFriend): Pair<String, Boolean> {
    val now = System.currentTimeMillis()
    return when {
        f.playing != null && f.since != null && now - f.since < 12 * 3600_000L -> "Playing ${f.playing}" to true
        f.lastSeen != null && now - f.lastSeen < 3 * 60_000L -> "Online" to false
        else -> "Offline" to false
    }
}

/**
 * The quick menu (Home or the Control Center button), PS5 style: a row of cards across the middle
 * and a row of icons along the bottom. Each icon shows its own cards: your game, friends (message
 * or voice chat them), voice chat, sound, your profile and power.
 */
@Composable
fun ControlCenter(vm: LauncherViewModel, data: LauncherData) {
    val ctx = LocalContext.current
    val activity = ctx.findActivity()
    val scope = rememberCoroutineScope()
    val profile = vm.activeProfile(data)
    val acct = data.settings.account
    val voice by VoiceChat.state.collectAsState()
    val close = { vm.controlCenterOpen = false }
    var chatWith by remember { mutableStateOf<OnlineFriend?>(null) }
    BackHandler { if (chatWith != null) chatWith = null else close() }
    RestoreFocusOnClose()
    TrackOverlay()

    var tab by remember { mutableStateOf("home") }
    val homeIcon = remember { FocusRequester() }
    val firstCard = remember { FocusRequester() }
    RequestInitialFocus(homeIcon)

    // friends, refreshed while the menu is open
    var friends by remember { mutableStateOf<List<OnlineFriend>?>(null) }
    var friendsError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(acct?.uid) {
        if (acct == null) return@LaunchedEffect
        while (true) {
            runCatching { Online.friends(acct) }
                .onSuccess { friends = it; friendsError = null }
                .onFailure { friendsError = it.message ?: "Couldn't connect. Check your internet." }
            delay(30_000)
        }
    }
    // the microphone is asked for the first time you voice chat
    var pendingCall by remember { mutableStateOf<OnlineFriend?>(null) }
    val micAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val f = pendingCall
        pendingCall = null
        if (ok && f != null && acct != null) VoiceChat.call(acct, f.uid, f.username)
        else if (!ok) vm.showToast("Voice chat needs the microphone.")
    }
    fun voiceCall(f: OnlineFriend) {
        val a = acct ?: return
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) VoiceChat.call(a, f.uid, f.username)
        else { pendingCall = f; micAsk.launch(Manifest.permission.RECORD_AUDIO) }
    }

    val game: GameEntry? = remember(data) { vm.quickGame(data) }
    val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Black.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.92f))))) {
        Box(Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { close() })
        ClockText(data.settings.use24h, Modifier.align(Alignment.TopEnd).padding(top = 50.u, end = 80.u), size = 48)

        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().absorbTaps().trapFocus()) {
            // ---------- the cards ----------
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 80.u, end = 80.u),
                horizontalArrangement = Arrangement.spacedBy(20.u),
            ) {
                var first = true
                fun mod(): Modifier = if (first) { first = false; Modifier.focusRequester(firstCard) } else Modifier
                when (tab) {
                    "home", "game" -> {
                        if (game != null) {
                            QCard(game.name, if (data.session?.gameId == game.id) "Playing now" else "Last played", mod(), art = game, big = "Resume", icon = Icons.Filled.PlayArrow) {
                                close(); vm.resumeGame(activity, game)
                            }
                            QCard("Close Game", game.name, mod(), icon = Icons.Filled.Close) { close(); vm.closeGame(game, activity) }
                        }
                        vm.activeProfile(data)?.games?.filter { it.id != game?.id && it.lastPlayedAt > 0 }?.sortedByDescending { it.lastPlayedAt }?.take(3)?.forEach { g ->
                            QCard(g.name, "Recently played · ${hm(g.playTimeMs)}", mod(), art = g, icon = Icons.Filled.PlayArrow) { close(); vm.launch(activity, g) }
                        }
                        QCard("Activity Log", "What you played and for how long", mod(), icon = Icons.Filled.History) { vm.resetTo(Screen.Home, Screen.Online) }
                        QCard("Game Library", "All your games", mod(), icon = Icons.Filled.Apps) { vm.resetTo(Screen.Home, Screen.Library(Category.GAME)) }
                    }
                    "friends" -> when {
                        acct == null -> QCard("HRS Online", "Link your account to see friends", mod(), icon = Icons.Filled.Public) { vm.resetTo(Screen.Home, Screen.Online) }
                        friends == null && friendsError != null -> QCard("Friends", friendsError!!, mod(), icon = Icons.Filled.Group) {}
                        friends == null -> QCard("Friends", "Loading…", mod(), icon = Icons.Filled.Group) {}
                        friends!!.isEmpty() -> QCard("No friends yet", "Add friends in HRS Online", mod(), icon = Icons.Filled.Group) { vm.resetTo(Screen.Home, Screen.Online) }
                        else -> friends!!.forEach { f ->
                            val (st, playing) = friendStatus(f)
                            QCard(f.username, st, mod(), letter = f.username, highlight = playing) { chatWith = f }
                        }
                    }
                    "voice" -> when (val v = voice) {
                        is VoiceState.Connected -> {
                            val elapsed by produceState(0L, v.since) { while (true) { value = System.currentTimeMillis() - v.since; delay(1000) } }
                            QCard(v.name, "Voice chat · ${hm(elapsed).let { if (elapsed < 60_000) "${elapsed / 1000}s" else it }}", mod(), letter = v.name, highlight = true) {}
                            QCard(if (v.muted) "Unmute" else "Mute", "Your microphone", mod(), icon = if (v.muted) Icons.Filled.Mic else Icons.Filled.MicOff) { VoiceChat.toggleMute() }
                            QCard("Leave Voice Chat", v.name, mod(), icon = Icons.Filled.CallEnd) { VoiceChat.hangUp() }
                        }
                        is VoiceState.Calling -> {
                            QCard("Calling ${v.name}…", "Waiting for them to answer", mod(), letter = v.name) {}
                            QCard("Cancel", "", mod(), icon = Icons.Filled.CallEnd) { VoiceChat.hangUp() }
                        }
                        is VoiceState.Incoming -> {
                            QCard("${v.name} is calling", "Voice chat", mod(), letter = v.name, highlight = true) {}
                            QCard("Answer", "", mod(), icon = Icons.Filled.Mic) {
                                if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) VoiceChat.accept()
                                else micAsk.launch(Manifest.permission.RECORD_AUDIO)
                            }
                            QCard("Decline", "", mod(), icon = Icons.Filled.CallEnd) { VoiceChat.decline() }
                        }
                        VoiceState.Idle -> QCard("Voice Chat", if (acct == null) "Link HRS Online first" else "Pick a friend to talk to", mod(), icon = Icons.Filled.Mic) {
                            if (acct == null) vm.resetTo(Screen.Home, Screen.Online) else tab = "friends"
                        }
                    }
                    "sound" -> {
                        QCard("Volume Up", "Media volume", mod(), icon = Icons.Filled.Add) { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI) }
                        QCard("Volume Down", "Media volume", mod(), icon = Icons.Filled.Remove) { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI) }
                        QCard(if (data.settings.sounds) "Menu Sounds On" else "Menu Sounds Off", "HRSLauncher's own sounds", mod(),
                            icon = if (data.settings.sounds) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff) {
                            vm.updateSettings { it.copy(sounds = !it.sounds) }
                        }
                    }
                    "profile" -> {
                        QCard(profile?.name ?: "You", acct?.let { "HRS Online: ${it.username}" } ?: "Not linked to HRS Online", mod(), letter = profile?.name ?: "?") { vm.resetTo(Screen.Home, Screen.Online) }
                        QCard("Switch User", "", mod(), icon = Icons.Filled.SwitchAccount) { vm.switchUser() }
                        QCard("Search", "", mod(), icon = Icons.Filled.Search) { vm.resetTo(Screen.Home, Screen.Search) }
                        QCard("Settings", "", mod(), icon = Icons.Filled.Settings) { vm.resetTo(Screen.Home, Screen.Settings) }
                    }
                    "power" -> {
                        QCard("Exit HRSLauncher", "", mod(), icon = Icons.Filled.PowerSettingsNew) { vm.controlCenterOpen = false; vm.confirmExit = true }
                        QCard("Switch User", "", mod(), icon = Icons.Filled.SwitchAccount) { vm.switchUser() }
                    }
                }
            }
            Spacer(Modifier.height(50.u))
            // ---------- the icon bar ----------
            val label = mapOf("home" to "Home", "game" to (game?.name ?: "Game"), "friends" to "Friends", "voice" to "Voice Chat", "sound" to "Sound", "profile" to (profile?.name ?: "Profile"), "power" to "Power")[tab] ?: ""
            Text(label, style = psStyle(26, color = Color.White), modifier = Modifier.padding(start = 300.u))
            Spacer(Modifier.height(12.u))
            Row(Modifier.fillMaxWidth().padding(start = 290.u, bottom = 40.u), horizontalArrangement = Arrangement.spacedBy(30.u), verticalAlignment = Alignment.CenterVertically) {
                val up = Modifier.focusProperties { up = firstCard }
                BarIcon(Icons.Filled.Home, up.focusRequester(homeIcon), selected = tab == "home") { tab = "home" }
                if (game != null) BarIcon(null, up, selected = tab == "game", art = game) { tab = "game" }
                val online = friends?.count { friendStatus(it).first != "Offline" } ?: 0
                BarIcon(Icons.Filled.Group, up, selected = tab == "friends", badge = if (online > 0) "$online" else null) { tab = "friends" }
                BarIcon(if (voice is VoiceState.Connected && (voice as VoiceState.Connected).muted) Icons.Filled.MicOff else Icons.Filled.Mic, up,
                    selected = tab == "voice", badge = if (voice is VoiceState.Connected || voice is VoiceState.Incoming) "•" else null) { tab = "voice" }
                BarIcon(Icons.AutoMirrored.Filled.VolumeUp, up, selected = tab == "sound") { tab = "sound" }
                BarIcon(null, up, selected = tab == "profile", avatar = true, profileName = profile?.name) { tab = "profile" }
                BarIcon(Icons.Filled.PowerSettingsNew, up, selected = tab == "power") { tab = "power" }
            }
        }

        chatWith?.let { f -> if (acct != null) QuickChat(acct, f, onCall = { voiceCall(f); chatWith = null; tab = "voice" }, onClose = { chatWith = null }) }
    }
}

/** A big card in the quick menu: game art (or a letter, or an icon), a caption and a title. */
@Composable
private fun QCard(
    title: String,
    caption: String,
    modifier: Modifier = Modifier,
    art: GameEntry? = null,
    letter: String? = null,
    icon: ImageVector? = null,
    big: String? = null,
    highlight: Boolean = false,
    onClick: () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) 1.03f else 1f, label = "card")
    val shape = RoundedCornerShape(14.u)
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .size(360.u, 400.u)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF2A2E3A), Color(0xFF15171D))))
            .then(if (focused) Modifier.border(4.u, Color.White, shape) else Modifier)
            .focusSound()
            .clickable(interactionSource = src, indication = null) { UiSounds.select(); onClick() },
    ) {
        if (art != null) {
            ArtImage(art.packageName, art.backgroundPath ?: art.iconPath, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)))))
        } else if (letter != null) {
            Box(
                Modifier.align(Alignment.TopCenter).padding(top = 60.u).size(150.u).clip(CircleShape)
                    .background(if (highlight) Color(0xFF2BA36A) else Color(0xFF3B4250)),
                contentAlignment = Alignment.Center,
            ) { Text(letter.take(1).uppercase(), style = psStyle(70, FontWeight.Bold, Color.White)) }
        } else if (icon != null) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.align(Alignment.TopCenter).padding(top = 90.u).size(110.u))
        }
        if (big != null) Text(big, style = psStyle(64, FontWeight.Bold, Color.White), modifier = Modifier.align(Alignment.CenterStart).padding(start = 24.u))
        Column(Modifier.align(Alignment.BottomStart).padding(22.u)) {
            if (caption.isNotEmpty()) Text(caption, style = psStyle(20, color = if (highlight) Color(0xFF7BE3A7) else Color.White.copy(alpha = 0.75f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(title, style = psStyle(28, FontWeight.SemiBold, Color.White), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** An icon in the bottom bar. Focusing it shows its cards. */
@Composable
private fun BarIcon(
    icon: ImageVector?,
    modifier: Modifier,
    selected: Boolean,
    art: GameEntry? = null,
    avatar: Boolean = false,
    profileName: String? = null,
    badge: String? = null,
    onFocus: () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    Box(
        modifier
            .size(86.u)
            .onFocusChanged { if (it.isFocused) onFocus() }
            .focusSound()
            .clip(CircleShape)
            .then(if (focused || selected) Modifier.border(3.u, Color.White, CircleShape) else Modifier)
            .background(if (focused) Color.White.copy(alpha = 0.18f) else Color.Transparent)
            .clickable(interactionSource = src, indication = null) { onFocus() },
        contentAlignment = Alignment.Center,
    ) {
        when {
            art != null -> ArtImage(art.packageName, art.iconPath, Modifier.size(62.u).clip(RoundedCornerShape(10.u)))
            avatar -> Box(Modifier.size(58.u).clip(CircleShape).background(Color(0xFF3B82F6)), contentAlignment = Alignment.Center) {
                Text((profileName ?: "?").take(1).uppercase(), style = psStyle(28, FontWeight.Bold, Color.White))
            }
            icon != null -> Icon(icon, null, tint = Color.White, modifier = Modifier.size(44.u))
        }
        if (badge != null) Text(badge, style = psStyle(18, FontWeight.Bold, Color(0xFF5BD68F)), modifier = Modifier.align(Alignment.BottomEnd).offset(x = (-4).u, y = (-2).u))
    }
}

/** Message a friend from the quick menu: the last few messages, a box to type, Send and Voice Chat. */
@Composable
private fun QuickChat(acct: OnlineAccount, friend: OnlineFriend, onCall: () -> Unit, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var msgs by remember { mutableStateOf<List<OnlineMessage>>(emptyList()) }
    var text by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<OnlineMessage?>(null) }
    LaunchedEffect(friend.uid) { while (true) { runCatching { msgs = Online.chat(acct, friend.uid) }; delay(3_000) } }
    val first = remember { FocusRequester() }
    RequestInitialFocus(first)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onClose() }) {
        Column(
            Modifier.align(Alignment.Center).width(1100.u).clip(RoundedCornerShape(20.u)).background(Panel).absorbTaps().trapFocus().padding(30.u)
        ) {
            Text(friend.username, style = psStyle(36, FontWeight.SemiBold, Color.White))
            Text(friendStatus(friend).first, style = psStyle(22, color = Color.White.copy(alpha = 0.7f)))
            Spacer(Modifier.height(16.u))
            if (msgs.isEmpty()) Text("No messages yet.", style = psStyle(22, color = Color.White.copy(alpha = 0.6f)))
            msgs.takeLast(6).forEach { m ->
                val mine = m.from == acct.uid
                Box(Modifier.fillMaxWidth().padding(vertical = 4.u), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
                    val src = remember { MutableInteractionSource() }
                    val focused by src.collectIsFocusedAsState()
                    val ring by com.hrslauncher.ui.components.animateFocus(focused)
                    val shape = RoundedCornerShape(16.u)
                    Text(
                        m.text, style = psStyle(24, color = Color.White),
                        modifier = Modifier
                            // your own message: select it to delete it
                            .then(if (mine) Modifier.focusRing(ring, shape, 2.u, 6.u).clickable(interactionSource = src, indication = null) { deleting = m } else Modifier)
                            .clip(shape).background(if (mine) Color(0xFF2F6FDE) else Color.White.copy(alpha = 0.1f)).padding(horizontal = 18.u, vertical = 10.u),
                    )
                }
            }
            Spacer(Modifier.height(16.u))
            PsTextField(text, { text = it }, "Write a message", Modifier.fillMaxWidth().focusRequester(first), title = "Message ${friend.username}", maxLength = 1000, singleLine = false)
            Spacer(Modifier.height(16.u))
            Row(horizontalArrangement = Arrangement.spacedBy(16.u)) {
                PsPillButton("Send", {
                    val t = text.trim()
                    if (t.isNotEmpty()) scope.launch { runCatching { Online.send(acct, friend.uid, t) }.onSuccess { text = ""; msgs = runCatching { Online.chat(acct, friend.uid) }.getOrDefault(msgs) } }
                }, icon = Icons.Filled.Chat, strong = true, width = 260, height = 76, textSize = 26)
                PsPillButton("Voice Chat", onCall, icon = Icons.Filled.Mic, width = 300, height = 76, textSize = 26)
                PsPillButton("Close", onClose, width = 220, height = 76, textSize = 26)
            }
        }
        deleting?.let { m ->
            com.hrslauncher.ui.components.PsDialog(
                title = "Delete Message?",
                message = "\"${m.text.take(120)}\"\n\nIt's deleted for both of you.",
                confirmLabel = "Delete",
                destructive = true,
                onConfirm = {
                    deleting = null
                    msgs = msgs.filter { it.id != m.id }
                    scope.launch { runCatching { Online.deleteMessage(acct, friend.uid, m.id) } }
                },
                onDismiss = { deleting = null },
            )
        }
    }
}

/** A call coming in, shown on top of any screen: Answer or Decline. */
@Composable
fun IncomingCallBanner(vm: LauncherViewModel) {
    val ctx = LocalContext.current
    val voice by VoiceChat.state.collectAsState()
    val v = voice as? VoiceState.Incoming ?: return
    val micAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) VoiceChat.accept() else { VoiceChat.decline(); vm.showToast("Voice chat needs the microphone.") }
    }
    val first = remember { FocusRequester() }
    RequestInitialFocus(first)
    Box(Modifier.fillMaxSize()) {
        Row(
            Modifier.align(Alignment.TopCenter).padding(top = 30.u).clip(RoundedCornerShape(20.u)).background(Panel).absorbTaps().trapFocus().padding(horizontal = 28.u, vertical = 18.u),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.u),
        ) {
            Icon(Icons.Filled.Mic, null, tint = Color(0xFF5BD68F), modifier = Modifier.size(44.u))
            Text("${v.name} wants to voice chat", style = psStyle(28, FontWeight.SemiBold, Color.White))
            PsPillButton("Answer", {
                if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) VoiceChat.accept()
                else micAsk.launch(Manifest.permission.RECORD_AUDIO)
            }, Modifier.focusRequester(first), strong = true, width = 220, height = 70, textSize = 24)
            PsPillButton("Decline", { VoiceChat.decline() }, width = 220, height = 70, textSize = 24)
        }
    }
}
