package com.hrslauncher.ui.customize

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material.icons.filled.PlayArrow
import com.hrslauncher.data.WebArt
import com.hrslauncher.ui.components.UiSounds
import com.hrslauncher.ui.components.animateFocus
import com.hrslauncher.ui.components.focusRing
import com.hrslauncher.ui.components.focusSound
import com.hrslauncher.ui.components.psStyle
import com.hrslauncher.ui.theme.Ps
import com.hrslauncher.ui.theme.u

/**
 * A row of pictures from the web under an Icon / Background / Title section of Customize.
 * [items] null = still loading. Picking one downloads it and uses it, like Choose Image does.
 */
@Composable
fun WebArtRow(kind: WebArt.Kind, items: List<WebArt.Art>?, active: Boolean, downloading: String?, onPick: (WebArt.Art) -> Unit) {
    if (!active) return
    Spacer(Modifier.height(16.u))
    when {
        items == null -> Text("Finding pictures…", style = psStyle(20, color = Ps.TextDim))
        items.isEmpty() -> Text(
            when (kind) {
                WebArt.Kind.ICON -> "No icons found online for this game."
                WebArt.Kind.BACKGROUND -> "No backgrounds found online for this game."
                WebArt.Kind.TITLE -> "No title images found online for this game."
            },
            style = psStyle(20, color = Ps.TextDim),
        )
        else -> Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 10.u, horizontal = 4.u)) {
            items.forEachIndexed { i, art ->
                if (i > 0) Spacer(Modifier.size(16.u))
                WebThumb(kind, art, downloading == art.full) { onPick(art) }
            }
        }
    }
}

@Composable
private fun WebThumb(kind: WebArt.Kind, art: WebArt.Art, busy: Boolean, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val ring by animateFocus(focused)
    val shape = RoundedCornerShape(12.u)
    val (w, h) = when (kind) {
        WebArt.Kind.ICON -> 130 to 130
        WebArt.Kind.BACKGROUND -> 340 to 130
        WebArt.Kind.TITLE -> 320 to 130
    }
    Box(
        Modifier
            .size(w.u, h.u)
            .focusRing(ring, shape, 2.u, 6.u)
            .clip(shape)
            // logos are see-through: a dark backing so white ones still show
            .background(if (kind == WebArt.Kind.TITLE) Color(0xFF1B1F27) else Color.White.copy(alpha = 0.08f))
            .focusSound()
            .clickable(interactionSource = src, indication = null) {
                UiSounds.select()
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        coil.compose.AsyncImage(
            model = art.thumb,
            contentDescription = null,
            contentScale = if (kind == WebArt.Kind.TITLE) ContentScale.Fit else ContentScale.Crop,
            modifier = Modifier.fillMaxSize().padding(if (kind == WebArt.Kind.TITLE) 10.u else 0.u),
        )
        if (busy) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 3.u, modifier = Modifier.size(44.u))
            }
        }
    }
}

/** Songs found online for the Jingle section. Selecting a card plays its clip; [heard] is the one playing. */
@Composable
fun SongRow(songs: List<WebArt.Song>?, heard: WebArt.Song?, downloading: Boolean, onHear: (WebArt.Song) -> Unit) {
    Spacer(Modifier.height(16.u))
    when {
        songs == null -> Text("Finding songs…", style = psStyle(20, color = Ps.TextDim))
        songs.isEmpty() -> Text("No songs found. Try other words, like the game's name and \"theme\".", style = psStyle(20, color = Ps.TextDim))
        else -> Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 10.u, horizontal = 4.u)) {
            songs.forEachIndexed { i, song ->
                if (i > 0) Spacer(Modifier.size(16.u))
                SongCard(song, song == heard, downloading && song == heard) { onHear(song) }
            }
        }
    }
}

@Composable
private fun SongCard(song: WebArt.Song, playing: Boolean, busy: Boolean, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val ring by animateFocus(focused)
    val shape = RoundedCornerShape(12.u)
    Row(
        Modifier
            .size(420.u, 120.u)
            .focusRing(ring, shape, 2.u, 6.u)
            .clip(shape)
            .background(if (playing) Color(0xFF2F6FDE).copy(alpha = 0.45f) else Color.White.copy(alpha = 0.08f))
            .focusSound()
            .clickable(interactionSource = src, indication = null) { onClick() }
            .padding(10.u),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(100.u).clip(RoundedCornerShape(8.u)).background(Color.White.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
            coil.compose.AsyncImage(model = song.artwork, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (playing) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                    if (busy) CircularProgressIndicator(color = Color.White, strokeWidth = 3.u, modifier = Modifier.size(40.u))
                    else androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(44.u))
                }
            }
        }
        Spacer(Modifier.size(14.u))
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            Text(song.title, style = psStyle(22, androidx.compose.ui.text.font.FontWeight.SemiBold, Color.White), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(song.artist, style = psStyle(18, color = Ps.TextDim), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(song.album, style = psStyle(16, color = Ps.TextDim), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
}

/** 3D models found online for the Showcase UI. Selecting one downloads it and puts it above the title. */
@Composable
fun ModelRow(models: List<WebArt.Model>?, downloading: String?, onPick: (WebArt.Model) -> Unit) {
    Spacer(Modifier.height(16.u))
    when {
        models == null -> Text("Finding 3D models…", style = psStyle(20, color = Ps.TextDim))
        models.isEmpty() -> Text("No 3D models found. Try other words, like the game's main character.", style = psStyle(20, color = Ps.TextDim))
        else -> Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 10.u, horizontal = 4.u)) {
            models.forEachIndexed { i, m ->
                if (i > 0) Spacer(Modifier.size(16.u))
                ModelCard(m, downloading == m.uid) { onPick(m) }
            }
        }
    }
}

@Composable
private fun ModelCard(m: WebArt.Model, busy: Boolean, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val ring by animateFocus(focused)
    val shape = RoundedCornerShape(12.u)
    androidx.compose.foundation.layout.Column(
        Modifier
            .size(300.u, 250.u)
            .focusRing(ring, shape, 2.u, 6.u)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.08f))
            .focusSound()
            .clickable(interactionSource = src, indication = null) {
                UiSounds.select()
                onClick()
            },
    ) {
        Box(Modifier.size(300.u, 170.u).background(Color(0xFF1B1F27)), contentAlignment = Alignment.Center) {
            coil.compose.AsyncImage(model = m.thumb, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (busy) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 3.u, modifier = Modifier.size(44.u))
                }
            }
        }
        androidx.compose.foundation.layout.Column(Modifier.padding(horizontal = 12.u, vertical = 8.u)) {
            Text(m.name, style = psStyle(20, androidx.compose.ui.text.font.FontWeight.SemiBold, Color.White), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(
                "by ${m.author} · ${String.format(java.util.Locale.US, "%.1f", m.bytes / 1048576.0)} MB",
                style = psStyle(16, color = Ps.TextDim), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
}
