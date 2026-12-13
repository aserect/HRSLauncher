package com.hrslauncher.ui.customize

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import com.hrslauncher.ui.components.PsPillButton
import com.hrslauncher.ui.components.psStyle
import com.hrslauncher.ui.theme.LocalPalette
import com.hrslauncher.ui.theme.Ps
import com.hrslauncher.ui.theme.u
import kotlin.math.abs

private const val STEP_MS = 250L
private const val MIN_LENGTH_MS = 500L

private fun secs(ms: Long) = String.format(java.util.Locale.US, "%.2fs", ms / 1000.0)

/**
 * Cut a jingle down to the part you want: drag the two handles on the bar (touch), or move the
 * start and end with the buttons (controller). [onCommit] runs when a change is finished, so the
 * trimmed part can be played straight away.
 */
@Composable
fun JingleTrimmer(
    durationMs: Long,
    startMs: Long,
    endMs: Long,
    maxLengthMs: Long,
    onChange: (start: Long, end: Long) -> Unit,
    onCommit: () -> Unit,
) {
    if (durationMs <= 0) {
        Text("Reading the jingle…", style = psStyle(20, color = Ps.TextDim))
        return
    }
    val accent = LocalPalette.current.pillStrongBg
    val start by rememberUpdatedState(startMs)
    val end by rememberUpdatedState(endMs)
    val change by rememberUpdatedState(onChange)

    fun set(s: Long, e: Long) {
        var ns = s.coerceIn(0, (durationMs - MIN_LENGTH_MS).coerceAtLeast(0))
        var ne = e.coerceIn(ns + MIN_LENGTH_MS, durationMs)
        if (ne - ns > maxLengthMs) { if (s != start) ne = ns + maxLengthMs else ns = ne - maxLengthMs }
        change(ns, ne.coerceAtMost(durationMs))
    }

    Column {
        var dragging by remember { mutableStateOf(0) }   // 1 = start handle, 2 = end handle
        Canvas(
            Modifier.fillMaxWidth().height(84.u)
                .pointerInput(durationMs) {
                    detectDragGestures(
                        onDragStart = { o ->
                            val t = (o.x / size.width * durationMs).toLong()
                            dragging = if (abs(t - start) <= abs(t - end)) 1 else 2
                        },
                        onDragEnd = { dragging = 0; onCommit() },
                        onDragCancel = { dragging = 0 },
                    ) { change, _ ->
                        val t = (change.position.x / size.width * durationMs).toLong().coerceIn(0, durationMs)
                        if (dragging == 1) set(t, end) else set(start, t)
                    }
                }
                .pointerInput(durationMs) {
                    // a tap moves the nearest handle there
                    detectTapGestures { o ->
                        val t = (o.x / size.width * durationMs).toLong()
                        if (abs(t - start) <= abs(t - end)) set(t, end) else set(start, t)
                        onCommit()
                    }
                },
        ) {
            val w = size.width
            val h = size.height
            val trackTop = h * 0.3f
            val trackH = h * 0.4f
            val r = CornerRadius(trackH / 2, trackH / 2)
            drawRoundRect(Color.White.copy(alpha = 0.12f), Offset(0f, trackTop), Size(w, trackH), r)
            val x0 = w * start / durationMs
            val x1 = w * end / durationMs
            drawRoundRect(accent.copy(alpha = 0.85f), Offset(x0, trackTop), Size((x1 - x0).coerceAtLeast(2f), trackH), CornerRadius(6f, 6f))
            // second marks
            var s = 1000L
            while (s < durationMs) {
                val x = w * s / durationMs
                drawLine(Color.White.copy(alpha = if (s % 5000 == 0L) 0.35f else 0.12f), Offset(x, trackTop + trackH + 4), Offset(x, trackTop + trackH + 12), 2f)
                s += 1000
            }
            // handles
            for ((x, active) in listOf(x0 to (dragging == 1), x1 to (dragging == 2))) {
                val hw = if (active) 14f else 10f
                drawRoundRect(Color.White, Offset(x - hw / 2, 2f), Size(hw, h - 4f), CornerRadius(hw / 2, hw / 2))
            }
        }
        Text(
            "Start ${secs(startMs)}   ·   End ${secs(endMs)}   ·   Length ${secs(endMs - startMs)}   (of ${secs(durationMs)})",
            style = psStyle(20, color = Ps.TextDim),
        )
        Spacer(Modifier.height(12.u))
        Row(verticalAlignment = Alignment.CenterVertically) {
            PsPillButton("Start −", { set(startMs - STEP_MS, endMs); onCommit() }, width = 170, height = 64, textSize = 22)
            Spacer(Modifier.width(12.u))
            PsPillButton("Start +", { set(startMs + STEP_MS, endMs); onCommit() }, width = 170, height = 64, textSize = 22)
            Spacer(Modifier.width(30.u))
            PsPillButton("End −", { set(startMs, endMs - STEP_MS); onCommit() }, width = 170, height = 64, textSize = 22)
            Spacer(Modifier.width(12.u))
            PsPillButton("End +", { set(startMs, endMs + STEP_MS); onCommit() }, width = 170, height = 64, textSize = 22)
            Spacer(Modifier.width(30.u))
            PsPillButton("Play", onCommit, icon = Icons.Filled.PlayArrow, width = 170, height = 64, textSize = 22)
        }
    }
}
