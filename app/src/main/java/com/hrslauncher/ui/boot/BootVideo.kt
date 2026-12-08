package com.hrslauncher.ui.boot

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.viewinterop.AndroidView
import com.hrslauncher.ui.components.LoopingVideoView
import com.hrslauncher.ui.components.RequestInitialFocus
import kotlinx.coroutines.delay

/** Your own boot animation: plays the video once, with sound, then fades out. Only X skips it. */
@Composable
fun BootVideo(path: String, onDone: () -> Unit) {
    var done by remember { mutableStateOf(false) }
    val fade = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val finish = {
        if (!done) {
            done = true
            scope.launch { fade.animateTo(0f, tween(700)); onDone() }
        }
    }
    val focus = remember { FocusRequester() }
    RequestInitialFocus(focus)
    // never get stuck here, even if the video can't play
    LaunchedEffect(Unit) { delay(90_000); finish() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .onKeyEvent { e ->
                // ✕ (the confirm button) or the button labelled X
                val code = e.nativeKeyEvent.keyCode
                if (e.type == KeyEventType.KeyUp && (code == android.view.KeyEvent.KEYCODE_DPAD_CENTER || code == android.view.KeyEvent.KEYCODE_BUTTON_X)) { finish(); true } else false
            }
            .focusable()
            .graphicsLayer { alpha = fade.value }
    ) {
        AndroidView(
            factory = { LoopingVideoView(it, loop = false, muted = false, fit = true, onEnd = { finish() }).apply { play(path) } },
            update = { it.setVolume(fade.value) },
            onRelease = { it.release() },
            modifier = Modifier.fillMaxSize(),
        )
    }
}
