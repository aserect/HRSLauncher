package com.hrslauncher.ui.vita

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import com.hrslauncher.ui.components.RequestInitialFocus
import com.hrslauncher.ui.nintendo.isSystemKey
import com.hrslauncher.ui.theme.u
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * PS Vita-style lock screen: the blue wallpaper, a big clock and date on the left, and the page
 * corner curling in the top-right. Any button (or a tap) peels the page away.
 */
@Composable
fun VitaBoot(use24h: Boolean, onContinue: () -> Unit) {
    val focus = remember { FocusRequester() }
    RequestInitialFocus(focus)
    val scope = rememberCoroutineScope()
    val peel = remember { Animatable(0f) }
    var done by remember { mutableStateOf(false) }
    val go = {
        if (!done) {
            done = true
            scope.launch {
                peel.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
                onContinue()
            }
        }
    }
    val now by produceState(LocalDateTime.now()) {
        while (true) { value = LocalDateTime.now(); delay(1_000) }
    }
    val wiggle by rememberInfiniteTransition(label = "corner").animateFloat(0f, 1f, infiniteRepeatable(tween(1300), RepeatMode.Reverse), label = "c")

    Box(
        Modifier
            .fillMaxSize()
            .focusRequester(focus)
            .onKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && e.key != Key.Back && !isSystemKey(e.nativeKeyEvent.keyCode)) { go(); true } else false
            }
            .focusable()
            .pointerInput(Unit) { detectTapGestures { go() } }
            // peeling the page off towards the top-right corner
            .graphicsLayer {
                val p = peel.value
                transformOrigin = TransformOrigin(1f, 0f)
                rotationZ = -18f * p
                translationX = size.width * 0.6f * p
                translationY = -size.height * 0.5f * p
                alpha = 1f - p * 0.85f
            }
    ) {
        VitaWallpaper()
        VitaTopBar(use24h, emptyList(), rightPad = 40)
        Column(Modifier.align(Alignment.TopStart).padding(start = 110.u, top = 150.u)) {
            Text(
                now.format(DateTimeFormatter.ofPattern(if (use24h) "HH:mm" else "h:mm", Locale.getDefault())),
                style = vitaLabel(180, FontWeight.Light),
            )
            Text(now.format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault())), style = vitaLabel(42, FontWeight.Normal))
        }
        // the curled page corner
        val curl = 230f + 26f * wiggle
        Canvas(Modifier.align(Alignment.TopEnd).offset(y = 64.u).size(curl.u)) {
            val s = size.width
            val fold = Path().apply { moveTo(0f, 0f); lineTo(s, s); lineTo(0f, s); close() }
            drawPath(Path().apply { moveTo(0f, 0f); lineTo(s, 0f); lineTo(s, s); close() }, Brush.linearGradient(listOf(Color(0xFF0A1F8F), Color(0xFF1C49C8)), Offset(s, 0f), Offset(s / 2, s / 2)))
            drawPath(fold, Brush.linearGradient(listOf(Color(0xFFF4F7FC), Color(0xFFB9C6DC)), Offset(0f, s), Offset(s / 2, s / 2)))
            drawLine(Color.Black.copy(alpha = 0.25f), Offset(0f, 0f), Offset(s, s), strokeWidth = 4f)
        }
        Text(
            "Press any button",
            style = vitaLabel(32, FontWeight.Medium),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 80.u).graphicsLayer { alpha = 0.55f + 0.45f * wiggle },
        )
    }
}
