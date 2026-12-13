package com.hrslauncher.ui.customize

import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.viewinterop.AndroidView
import com.hrslauncher.data.ModelPose
import com.hrslauncher.ui.components.PsPillButton
import com.hrslauncher.ui.components.PsSegment
import com.hrslauncher.ui.components.psStyle
import com.hrslauncher.ui.showcase.ModelSpinner
import com.hrslauncher.ui.theme.Ps
import com.hrslauncher.ui.theme.u
import kotlin.math.roundToInt

private const val MIN_SCALE = 0.3f
private const val MAX_SCALE = 3f
private const val MOVE = 40f

fun ModelPose.clamped() = copy(
    scale = scale.coerceIn(MIN_SCALE, MAX_SCALE),
    x = x.coerceIn(-900f, 900f),
    y = y.coerceIn(-300f, 700f),
    tilt = tilt.coerceIn(-80f, 80f),
    turn = ((turn % 360f) + 360f) % 360f,
)

/**
 * The model as it will sit on the Showcase home screen, drawn inside the Customize preview
 * ([k] = preview size / screen size). Drag to move it, pinch to resize, twist to turn it.
 */
@Composable
fun BoxScope.ModelPreview(path: String, pose: ModelPose, k: Float, onChange: (ModelPose) -> Unit) {
    val p by rememberUpdatedState(pose)
    val change by rememberUpdatedState(onChange)
    // pixels in one screen point (the UI is laid out on a 1920-wide grid)
    val unitPx = with(androidx.compose.ui.platform.LocalDensity.current) { 1.u.toPx() }
    Box(
        Modifier.align(Alignment.TopCenter)
            .offset(x = (pose.x * k).u, y = ((80 + pose.y) * k).u)
            .size((700 * pose.scale * k).u, (400 * pose.scale * k).u),
    ) {
        AndroidView(
            factory = { ModelSpinner(it) },
            update = { it.show(path); it.pose = pose },
            onRelease = { it.destroy() },
            modifier = Modifier.fillMaxSize(),
        )
        // touch: drag, pinch and twist (on top of the 3D view, which doesn't take touches itself)
        Box(
            Modifier.fillMaxSize().pointerInput(k, unitPx) {
                detectTransformGestures { _, pan, zoom, rotation ->
                    val pxPerUnit = unitPx * k
                    change(
                        p.copy(
                            x = p.x + pan.x / pxPerUnit,
                            y = p.y + pan.y / pxPerUnit,
                            scale = p.scale * zoom,
                            turn = p.turn + rotation,
                        ).clamped()
                    )
                }
            },
        )
    }
}

/** Buttons for size, place, angle and spin (for the controller; touch can use the preview too). */
@Composable
fun ModelPoseControls(pose: ModelPose, onChange: (ModelPose) -> Unit) {
    fun set(p: ModelPose) = onChange(p.clamped())
    val btn = @Composable { label: String, action: () -> Unit ->
        PsPillButton(label, action, width = 150, height = 60, textSize = 22)
        Spacer(Modifier.width(10.u))
    }
    Column {
        Text("Drag the model in the preview to move it, pinch to resize, twist to turn. Or use these:", style = psStyle(18, color = Ps.TextDim))
        Spacer(Modifier.height(12.u))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Size ${(pose.scale * 100).roundToInt()}%", style = psStyle(22, color = Ps.Text), modifier = Modifier.width(190.u))
            btn("Smaller") { set(pose.copy(scale = pose.scale - 0.1f)) }
            btn("Bigger") { set(pose.copy(scale = pose.scale + 0.1f)) }
        }
        Spacer(Modifier.height(12.u))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Place", style = psStyle(22, color = Ps.Text), modifier = Modifier.width(190.u))
            btn("Left") { set(pose.copy(x = pose.x - MOVE)) }
            btn("Right") { set(pose.copy(x = pose.x + MOVE)) }
            btn("Up") { set(pose.copy(y = pose.y - MOVE)) }
            btn("Down") { set(pose.copy(y = pose.y + MOVE)) }
            btn("Center") { set(pose.copy(x = 0f, y = 0f)) }
        }
        Spacer(Modifier.height(12.u))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Angle", style = psStyle(22, color = Ps.Text), modifier = Modifier.width(190.u))
            btn("Turn Left") { set(pose.copy(turn = pose.turn - 15f)) }
            btn("Turn Right") { set(pose.copy(turn = pose.turn + 15f)) }
            btn("Tilt Up") { set(pose.copy(tilt = pose.tilt - 5f)) }
            btn("Tilt Down") { set(pose.copy(tilt = pose.tilt + 5f)) }
        }
        Text(
            "Facing ${pose.turn.roundToInt()}°   ·   Tilted ${pose.tilt.roundToInt()}°",
            style = psStyle(18, color = Ps.TextDim), modifier = Modifier.offset(x = 190.u),
        )
        Spacer(Modifier.height(12.u))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Spin", style = psStyle(22, color = Ps.Text), modifier = Modifier.width(190.u))
            listOf("Still" to 0f, "Slow" to 12f, "Normal" to 24f, "Fast" to 60f).forEach { (label, v) ->
                PsSegment(label, kotlin.math.abs(pose.spin - v) < 0.5f, { set(pose.copy(spin = v)) })
                Spacer(Modifier.width(10.u))
            }
        }
        Spacer(Modifier.height(12.u))
        PsPillButton("Reset Model Position", { onChange(ModelPose()) }, width = 360, height = 60, textSize = 22)
    }
}
