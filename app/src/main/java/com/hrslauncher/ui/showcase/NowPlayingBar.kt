package com.hrslauncher.ui.showcase

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.hrslauncher.data.NowPlaying
import com.hrslauncher.data.WebArt
import com.hrslauncher.ui.LauncherViewModel
import com.hrslauncher.ui.components.PsPillButton
import com.hrslauncher.ui.components.PsTextField
import com.hrslauncher.ui.components.RequestInitialFocus
import com.hrslauncher.ui.components.RestoreFocusOnClose
import com.hrslauncher.ui.components.TrackOverlay
import com.hrslauncher.ui.components.animateFocus
import com.hrslauncher.ui.components.focusRing
import com.hrslauncher.ui.components.focusSound
import com.hrslauncher.ui.components.psStyle
import com.hrslauncher.ui.nintendo.nintendoClickable
import com.hrslauncher.ui.theme.u
import kotlinx.coroutines.delay

private val SpotifyGreen = Color(0xFF1ED760)

private fun time(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

/** Ticks every half second so the song position moves. */
@Composable
private fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { now = android.os.SystemClock.elapsedRealtime(); delay(500) } }
    return now
}

@Composable
private fun Progress(fraction: Float, modifier: Modifier = Modifier, height: Int = 6) {
    Box(modifier.height(height.u).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.22f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).clip(RoundedCornerShape(50)).background(Color.White))
    }
}

@Composable
private fun Art(track: NowPlaying.Track?, size: Int) {
    val bmp = track?.art
    Box(Modifier.size(size.u).clip(RoundedCornerShape((size / 8).u)).background(Color(0xFF2A2A30)), contentAlignment = Alignment.Center) {
        if (bmp != null) Image(bmp.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Icon(Icons.Filled.MusicNote, null, tint = SpotifyGreen, modifier = Modifier.size((size / 2).u))
    }
}

/**
 * The little bar at the top of the Showcase home: album cover, song, artist and how far in it is.
 * Tap it (or press A on it) to skip songs or search for one to play.
 */
@Composable
fun NowPlayingPill(requester: FocusRequester, downTo: FocusRequester, onFocused: () -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val track by NowPlaying.track.collectAsStateWithLifecycle()
    var access by remember { mutableStateOf(NowPlaying.hasAccess(ctx)) }
    // check again now and then: access may have just been turned on in Android's settings
    LaunchedEffect(Unit) {
        while (true) {
            access = NowPlaying.hasAccess(ctx)
            NowPlaying.remember(ctx)
            if (access) NowPlaying.refresh(ctx)
            delay(3000)
        }
    }
    val now = rememberNow()
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val ring by animateFocus(focused)
    val shape = RoundedCornerShape(16.u)
    Row(
        modifier
            .height(72.u)
            .width(600.u)
            .focusRequester(requester)
            .focusProperties { down = downTo }
            .onFocusChanged { if (it.isFocused) onFocused() }
            .focusSound()
            .focusRing(ring, shape, 3.u, 8.u)
            .clip(shape)
            .background(if (focused) Color(0xEE24242A) else Color(0xCC121216))
            .border(2.u, Color.White.copy(alpha = 0.12f), shape)
            .nintendoClickable(src, { if (access) onOpen() else NowPlaying.requestAccess(ctx) })
            .padding(horizontal = 8.u),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val t = track
        Art(t, 56)
        Spacer(Modifier.width(14.u))
        Column(Modifier.weight(1f)) {
            when {
                !access -> {
                    Text("Connect Spotify", style = psStyle(24, FontWeight.SemiBold, Color.White), maxLines = 1)
                    Text("Tap, then turn on HRSLauncher Now Playing", style = psStyle(18, color = Color.White.copy(alpha = 0.6f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                t == null -> {
                    Text("Nothing playing", style = psStyle(24, FontWeight.SemiBold, Color.White), maxLines = 1)
                    Text("Tap to search for a song", style = psStyle(18, color = Color.White.copy(alpha = 0.6f)), maxLines = 1)
                }
                else -> {
                    val pos = if (now >= 0) t.positionNow() else 0L
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t.title, style = psStyle(22, FontWeight.SemiBold, Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Text("  ·  " + t.artist, style = psStyle(20, color = Color.White.copy(alpha = 0.65f)), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    }
                    Spacer(Modifier.height(6.u))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(time(pos), style = psStyle(16, color = Color.White.copy(alpha = 0.7f)))
                        Spacer(Modifier.width(8.u))
                        Progress(if (t.durationMs > 0) pos.toFloat() / t.durationMs else 0f, Modifier.weight(1f), 5)
                        Spacer(Modifier.width(8.u))
                        Text(time(t.durationMs), style = psStyle(16, color = Color.White.copy(alpha = 0.7f)))
                    }
                }
            }
        }
        Spacer(Modifier.width(10.u))
        Icon(if (track?.playing == true) Icons.Filled.Pause else Icons.Filled.MusicNote, null, tint = SpotifyGreen, modifier = Modifier.size(30.u))
        Spacer(Modifier.width(8.u))
    }
}

/** Opened from the bar: the song big, skip / play controls, and search to play something else on Spotify. */
@Composable
fun NowPlayingPanel(vm: LauncherViewModel, onClose: () -> Unit) {
    TrackOverlay()
    RestoreFocusOnClose()
    BackHandler(onBack = onClose)
    val ctx = LocalContext.current
    val track by NowPlaying.track.collectAsStateWithLifecycle()
    val now = rememberNow()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<WebArt.Song>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) { results = emptyList(); return@LaunchedEffect }
        delay(450)
        searching = true
        results = runCatching { WebArt.songs(q) }.getOrDefault(emptyList()).take(12)
        searching = false
    }
    val playFocus = remember { FocusRequester() }
    RequestInitialFocus(playFocus)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { onClose() },
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .padding(top = 60.u)
                .width(1300.u)
                .clip(RoundedCornerShape(28.u))
                .background(Color(0xF0141418))
                .border(2.u, Color.White.copy(alpha = 0.1f), RoundedCornerShape(28.u))
                .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { }
                .padding(40.u),
        ) {
            val t = track
            Row(verticalAlignment = Alignment.CenterVertically) {
                Art(t, 200)
                Spacer(Modifier.width(36.u))
                Column(Modifier.weight(1f)) {
                    Text(if (t?.app == NowPlaying.SPOTIFY || t == null) "SPOTIFY" else "NOW PLAYING", style = psStyle(18, FontWeight.Bold, SpotifyGreen))
                    Text(t?.title ?: "Nothing playing", style = psStyle(40, FontWeight.Bold, Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(t?.artist ?: "Search below to play a song", style = psStyle(26, color = Color.White.copy(alpha = 0.7f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (t != null) {
                        val pos = if (now >= 0) t.positionNow() else 0L
                        Spacer(Modifier.height(18.u))
                        Progress(if (t.durationMs > 0) pos.toFloat() / t.durationMs else 0f, Modifier.fillMaxWidth(), 8)
                        Spacer(Modifier.height(6.u))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(time(pos), style = psStyle(18, color = Color.White.copy(alpha = 0.7f)))
                            Text(time(t.durationMs), style = psStyle(18, color = Color.White.copy(alpha = 0.7f)))
                        }
                    }
                    Spacer(Modifier.height(18.u))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.u)) {
                        PsPillButton("Back", { NowPlaying.previous() }, icon = Icons.Filled.SkipPrevious, width = 180, height = 70, textSize = 24)
                        PsPillButton(
                            if (t?.playing == true) "Pause" else "Play", { NowPlaying.playPause() },
                            Modifier.focusRequester(playFocus),
                            icon = if (t?.playing == true) Icons.Filled.Pause else Icons.Filled.PlayArrow, width = 200, height = 70, textSize = 24, strong = true,
                        )
                        PsPillButton("Skip", { NowPlaying.next() }, icon = Icons.Filled.SkipNext, width = 180, height = 70, textSize = 24)
                        if (NowPlaying.spotifyInstalled(ctx)) {
                            PsPillButton("Open Spotify", { NowPlaying.openSpotify(ctx) }, icon = Icons.Filled.OpenInNew, width = 260, height = 70, textSize = 24)
                        }
                    }
                }
            }
            Spacer(Modifier.height(30.u))
            PsTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = "Search for a song or artist",
                title = "Play on Spotify",
                maxLength = 60,
                leading = Icons.Filled.Search,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(16.u))
            when {
                !NowPlaying.spotifyInstalled(ctx) -> Text("Install Spotify and sign in to play songs from here.", style = psStyle(20, color = Color.White.copy(alpha = 0.6f)))
                searching && results.isEmpty() -> Text("Searching…", style = psStyle(20, color = Color.White.copy(alpha = 0.6f)))
                query.isNotBlank() && results.isEmpty() -> Text("No songs found.", style = psStyle(20, color = Color.White.copy(alpha = 0.6f)))
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(18.u)) {
                results.forEach { song ->
                    SongResult(song) {
                        NowPlaying.playSearch(ctx, "${song.title} ${song.artist}")
                        vm.showToast("Playing \"${song.title}\" on Spotify")
                    }
                }
            }
        }
    }
}

@Composable
private fun SongResult(song: WebArt.Song, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val ring by animateFocus(focused)
    val shape = RoundedCornerShape(16.u)
    Column(
        Modifier
            .width(190.u)
            .focusSound()
            .focusRing(ring, shape, 3.u, 8.u)
            .clip(shape)
            .background(Color.White.copy(alpha = if (focused) 0.16f else 0.05f))
            .nintendoClickable(src, onClick)
            .padding(12.u),
    ) {
        AsyncImage(
            model = song.artwork, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(166.u).clip(RoundedCornerShape(10.u)).background(Color(0xFF2A2A30)),
        )
        Spacer(Modifier.height(8.u))
        Text(song.title, style = psStyle(20, FontWeight.SemiBold, Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(song.artist, style = psStyle(17, color = Color.White.copy(alpha = 0.6f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
