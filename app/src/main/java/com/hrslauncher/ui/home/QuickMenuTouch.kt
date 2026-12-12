package com.hrslauncher.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.hrslauncher.ui.theme.u
import kotlin.math.abs

/**
 * Opening the quick menu by touch (a controller uses the Home / PS button).
 *
 * [pullDownFromTop] watches the whole screen: a finger that starts near the top and pulls down
 * opens the menu. It only watches, so taps and scrolling everywhere else work as before.
 */
fun pullDownFromTop(onOpen: () -> Unit): Modifier = Modifier.pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (down.position.y > size.height * 0.12f) return@awaitEachGesture
        val pull = 70.dp.toPx()
        val sideways = 90.dp.toPx()
        while (true) {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            val c = ev.changes.firstOrNull { it.id == down.id } ?: break
            if (!c.pressed) break
            val dy = c.position.y - down.position.y
            if (abs(c.position.x - down.position.x) > sideways || dy < -pull / 3) break
            if (dy > pull) {
                c.consume()
                onOpen()
                break
            }
        }
    }
}

/** A small bar at the top middle of the screen: tap it, or pull it down, to open the quick menu. */
@Composable
fun QuickMenuHandle(onOpen: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .size(220.u, 56.u)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        while (true) {
                            val ev = awaitPointerEvent()
                            val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                            c.consume()
                            // a tap, or a pull downwards
                            if (!c.pressed || c.position.y - down.position.y > 24.dp.toPx()) {
                                onOpen()
                                break
                            }
                        }
                    }
                },
        ) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 14.u)
                    .size(110.u, 9.u)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.45f)),
            )
        }
    }
}
