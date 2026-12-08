package com.hrslauncher.ui.boot

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.viewinterop.AndroidView
import com.hrslauncher.ui.components.LoopingVideoView
import com.hrslauncher.ui.components.RequestInitialFocus
import kotlinx.coroutines.delay

/** Your own boot animation: plays the video once, with sound. Any button or a tap skips it. */
@Composable
fun BootVideo(path: String, onDone: () -> Unit) {
    var done by remember { mutableStateOf(false) }
    val finish = { if (!done) { done = true; onDone() } }
    val focus = remember { FocusRequester() }
    RequestInitialFocus(focus)
    // never get stuck here, even if the video can't play
    LaunchedEffect(Unit) { delay(90_000); finish() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .onKeyEvent { e -> if (e.type == KeyEventType.KeyUp) { finish(); true } else false }
            .focusable()
            .pointerInput(Unit) { detectTapGestures { finish() } }
    ) {
        AndroidView(
            factory = { LoopingVideoView(it, loop = false, muted = false, fit = true, onEnd = { finish() }).apply { play(path) } },
            onRelease = { it.release() },
            modifier = Modifier.fillMaxSize(),
        )
    }
}
