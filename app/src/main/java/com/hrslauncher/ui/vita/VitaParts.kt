package com.hrslauncher.ui.vita

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.font.FontWeight
import com.hrslauncher.data.GameEntry
import com.hrslauncher.ui.components.ArtImage
import com.hrslauncher.ui.components.psStyle
import com.hrslauncher.ui.nintendo.StatusCluster
import com.hrslauncher.ui.theme.u

internal val VitaBlue = Color(0xFF2F8BFF)

/**
 * The PS Vita's default home wallpaper: deep blue at the top and bottom, a bright band across the
 * middle, and soft white light streaks sweeping diagonally. The streaks drift very slowly.
 */
@Composable
fun VitaWallpaper(modifier: Modifier = Modifier) {
    val drift by rememberInfiniteTransition(label = "vitaWall")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(24_000, easing = LinearEasing)), label = "drift")
    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        drawRect(
            Brush.verticalGradient(
                0f to Color(0xFF0A1F8F),
                0.38f to Color(0xFF1E5BEA),
                0.62f to Color(0xFF3C86FF),
                0.82f to Color(0xFF1546D2),
                1f to Color(0xFF0A1F8F),
            )
        )
        // big soft glow low on the right, like light hitting the screen
        drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.35f), Color.Transparent), center = Offset(w * 0.72f, h * 0.78f), radius = w * 0.45f))
        // diagonal light streaks
        rotate(-12f, pivot = Offset(w / 2, h / 2)) {
            val shift = (drift - 0.5f) * w * 0.06f
            listOf(
                Triple(0.60f, 0.10f, 0.55f), Triple(0.68f, 0.035f, 0.75f), Triple(0.73f, 0.015f, 0.9f), Triple(0.47f, 0.05f, 0.25f),
            ).forEach { (y, thick, a) ->
                val cy = h * y
                drawRect(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.55f * a), Color.Transparent),
                        startY = cy - h * thick, endY = cy + h * thick,
                    ),
                    topLeft = Offset(-w * 0.2f + shift, cy - h * thick),
                    size = androidx.compose.ui.geometry.Size(w * 1.4f, h * thick * 2),
                )
            }
        }
        // the top and bottom edges darken a little
        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.25f), Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.2f))))
    }
}

/** White label with a soft drop shadow, readable on the wallpaper. */
@Composable
internal fun vitaLabel(size: Int, weight: FontWeight = FontWeight.SemiBold): TextStyle =
    psStyle(size, weight, Color.White).copy(shadow = Shadow(Color.Black.copy(alpha = 0.65f), Offset(0f, 2f), 6f))

/** Glossy glass highlight and rim drawn over a round bubble, like the Vita's icons. */
internal fun Modifier.vitaGloss(): Modifier = drawWithContent {
    drawContent()
    val w = size.width
    // top-left shine
    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.55f), Color.Transparent), center = Offset(w * 0.34f, w * 0.24f), radius = w * 0.5f))
    // a crisp crescent highlight along the top edge
    val p = Path().apply {
        addOval(androidx.compose.ui.geometry.Rect(w * 0.12f, w * 0.04f, w * 0.88f, w * 0.52f))
    }
    drawPath(p, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.42f), Color.Transparent), startY = w * 0.04f, endY = w * 0.4f))
    // darker lower edge gives the sphere its depth
    drawCircle(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.28f)), startY = w * 0.55f, endY = w))
    // thin bright rim
    drawCircle(Color.White.copy(alpha = 0.55f), radius = w / 2 - 1.5f, style = Stroke(3f))
}

/** The Vita's top row (no bar behind it): signal on the left, small round icons in the middle, clock and battery on the right. */
@Composable
internal fun VitaTopBar(use24h: Boolean, recent: List<GameEntry>, rightPad: Int, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(64.u)
    ) {
        // signal bars
        Row(Modifier.align(Alignment.CenterStart).padding(start = 30.u), verticalAlignment = Alignment.Bottom) {
            listOf(10, 16, 22, 28).forEach { hgt ->
                Box(Modifier.width(7.u).height(hgt.u).shadow(3.u, RectangleShape).background(Color.White))
                Spacer(Modifier.width(5.u))
            }
        }
        // the row of open apps: home first, then the most recent games
        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Home, null, tint = Color.White, modifier = Modifier.size(44.u))
            recent.take(6).forEach { g ->
                Spacer(Modifier.width(10.u))
                ArtImage(g.packageName, g.iconPath, Modifier.size(42.u).clip(CircleShape).vitaSphere())
            }
        }
        StatusCluster(use24h, Modifier.align(Alignment.CenterEnd).padding(end = rightPad.u), color = Color.White)
    }
}

/**
 * Wraps a bubble's picture around a real 3D ball (Android 13+): the middle bulges toward you, the
 * edges curve away, light comes from the top-left with a bright specular spot, and the rim falls
 * into shadow with a little blue sky light bouncing on the bottom edge. Older Android versions get
 * the flat glossy look instead.
 */
internal fun Modifier.vitaSphere(): Modifier =
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) sphereLayer() else vitaGloss()

private const val SPHERE_AGSL = """
uniform shader content;
uniform float2 size;
half4 main(float2 p) {
    float2 c = size * 0.5;
    float r = min(size.x, size.y) * 0.5;
    float2 n = (p - c) / r;
    float d = length(n);
    if (d > 1.0) return half4(0.0);
    float z = sqrt(max(0.0, 1.0 - d * d));
    // equidistant sphere mapping: the centre is magnified, the edges are squeezed round the back
    float th = asin(min(d, 1.0));
    float k = d > 0.0001 ? (th / 1.5707963) / d : 1.0;
    half4 col = content.eval(c + n * k * r * 0.985);
    float3 N = float3(n.x, n.y, z);
    float3 L = normalize(float3(-0.45, -0.62, 0.85));
    float diff = 0.6 + 0.5 * max(dot(N, L), 0.0);
    float3 R = reflect(-L, N);
    float spec = pow(max(R.z, 0.0), 26.0) * 0.9;
    float rim = pow(1.0 - z, 2.6);
    float3 rgb = col.rgb * diff;
    rgb = mix(rgb, rgb * 0.45, rim * 0.85);
    rgb += float3(0.55, 0.75, 1.0) * rim * 0.4 * smoothstep(-0.2, 1.0, n.y) * col.a;
    rgb += spec * col.a;
    float edge = smoothstep(1.0, 1.0 - 2.5 / r, d);
    return half4(rgb * edge, col.a * edge);
}
"""

@androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.TIRAMISU)
private fun Modifier.sphereLayer(): Modifier = composed {
    val shader = androidx.compose.runtime.remember { android.graphics.RuntimeShader(SPHERE_AGSL) }
    this
        // a glassy crescent on top of the ball, drawn after the shading so it stays crisp
        .drawWithContent {
            drawContent()
            val w = size.width
            drawPath(
                Path().apply { addOval(androidx.compose.ui.geometry.Rect(w * 0.18f, w * 0.05f, w * 0.82f, w * 0.44f)) },
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.5f), Color.Transparent), startY = w * 0.05f, endY = w * 0.36f),
            )
        }
        .graphicsLayer {
            shader.setFloatUniform("size", size.width, size.height)
            renderEffect = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
        }
}
