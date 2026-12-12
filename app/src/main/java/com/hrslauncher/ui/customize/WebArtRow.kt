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
