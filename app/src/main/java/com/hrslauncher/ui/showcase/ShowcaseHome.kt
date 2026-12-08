@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)

package com.hrslauncher.ui.showcase

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.hrslauncher.data.Category
import com.hrslauncher.data.GameEntry
import com.hrslauncher.data.LauncherData
import com.hrslauncher.ui.LauncherViewModel
import com.hrslauncher.ui.Screen
import com.hrslauncher.ui.components.ArtImage
import com.hrslauncher.ui.components.Avatar
import com.hrslauncher.ui.components.LocalCustomBackground
import com.hrslauncher.ui.components.OptionsKeys
import com.hrslauncher.ui.components.RequestInitialFocus
import com.hrslauncher.ui.components.TemplateBackground
import com.hrslauncher.ui.components.animateFocus
import com.hrslauncher.ui.components.focusRing
import com.hrslauncher.ui.components.focusSound
import com.hrslauncher.ui.components.onKeysDown
import com.hrslauncher.ui.components.psStyle
import com.hrslauncher.ui.components.rememberScreenFocusKey
import com.hrslauncher.ui.components.safeRequest
import com.hrslauncher.ui.nintendo.NintendoHomeOverlays
import com.hrslauncher.ui.nintendo.NintendoHomeState
import com.hrslauncher.ui.nintendo.StatusCluster
import com.hrslauncher.ui.nintendo.nintendoClickable
import com.hrslauncher.ui.theme.u
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

private const val ADD = "__add"
private const val ALL = "__all"
private const val TILE_W = 172
private const val TILE_H = 212
private const val SEL_W = 232
private const val SEL_H = 290
private val CursorA = Color(0xFF4FA3FF)
private val CursorB = Color(0xFF9A6BFF)

/**
 * "Showcase UI": the selected game's title logo big in the middle of your wallpaper, an optional
 * 3D model turning slowly above it, and a row of box art along the bottom with a glowing
 * corner-bracket cursor. Glass pills at the top hold shortcuts and the clock.
 */
@Composable
fun ShowcaseHome(vm: LauncherViewModel, data: LauncherData) {
    val profile = vm.activeProfile(data)
    if (profile == null) {
        LaunchedEffect(Unit) { if (vm.current == Screen.Home) vm.switchUser() }
        return
    }
    val scope = rememberCoroutineScope()
    val state = remember { NintendoHomeState() }
    val games = remember(profile.games) { profile.gamesIn(Category.GAME) }
    val keys = remember(games) { games.map { it.id } + ADD + ALL }
    val apps by vm.apps.collectAsStateWithLifecycle()
    val installed = remember(apps) { apps.map { it.packageName }.toSet() }
    fun isInstalled(g: GameEntry) = !vm.appsLoaded || g.packageName in installed

    var selectedKey by remember { mutableStateOf(vm.homeSelection[Category.GAME]?.takeIf { it in keys } ?: keys.first()) }
    val selected = selectedKey.takeIf { it in keys } ?: keys.first()
    LaunchedEffect(selected) { vm.homeSelection[Category.GAME] = selected }
    val game = games.firstOrNull { it.id == selected }

    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    fun requester(k: String) = requesters.getOrPut(k) { FocusRequester() }
    var lastFocus by rememberScreenFocusKey()
    RequestInitialFocus { listOfNotNull(lastFocus?.let { requester(it) }, requester(selected)) }
    fun refocus() {
        scope.launch {
            delay(40)
            if (lastFocus?.let { requester(it).safeRequest() } != true) requester(selectedKey).safeRequest()
        }
    }
    var pendingFocus by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pendingFocus, keys) {
        val k = pendingFocus ?: return@LaunchedEffect
        delay(40); requester(k).safeRequest(); pendingFocus = null
    }

    fun activate(k: String) {
        when (k) {
            ADD -> vm.navigate(Screen.AddGame(Category.GAME))
            ALL -> vm.navigate(Screen.Library(Category.GAME))
            else -> games.firstOrNull { it.id == k }?.let { state.play(vm, it, isInstalled(it)) }
        }
    }
    val overlayOpen = state.menuFor != null || state.profileMenu || state.statsOpen || state.confirmRemove != null || state.launching != null

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || overlayOpen || e.nativeKeyEvent.repeatCount > 0) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.ButtonY -> { vm.navigate(Screen.Search); true }
                    Key.ButtonX -> { vm.switchUser(); true }
                    else -> false
                }
            }
    ) {
        val stageTop = ((maxHeight - 1080.u) / 2).coerceAtLeast(0.dp)
        // Background: this game's own Showcase background, else your wallpaper, else the default.
        val gameBg = game?.backgroundPath
        Crossfade(targetState = gameBg, animationSpec = tween(450), label = "bg") { bg ->
            if (bg != null) {
                AsyncImage(model = File(bg), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                TemplateBackground()
            }
        }
        // darken the bottom so the box art stands out
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.25f), 0.25f to Color.Transparent, 0.62f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.7f))))

        Box(Modifier.fillMaxWidth().height(1080.u).align(Alignment.Center)) {
            // ---- title logo, with the 3D model turning above it
            val model = game?.modelPath
            Box(Modifier.align(Alignment.TopCenter).offset(y = 80.u).width(1920.u).height(640.u)) {
                if (model != null) {
                    AndroidView(
                        factory = { ModelSpinner(it) },
                        update = { it.show(model) },
                        onRelease = { it.destroy() },
                        modifier = Modifier.align(Alignment.TopCenter).size(700.u, 400.u),
                    )
                }
                AnimatedContent(
                    targetState = game,
                    transitionSpec = { (fadeIn(tween(320)) + scaleIn(tween(380), initialScale = 0.9f)) togetherWith fadeOut(tween(160)) },
                    contentKey = { it?.id ?: selected },
                    modifier = Modifier.align(if (model != null) Alignment.BottomCenter else Alignment.Center).padding(bottom = if (model != null) 10.u else 0.u),
                    label = "title",
                ) { g ->
                    TitleLogo(g, selected)
                }
            }

            // ---- top-left pill: search, you, users
            GlassPill(Modifier.offset(x = 50.u, y = 34.u)) {
                PillIcon(Icons.Filled.Search, requester("pill:search"), { lastFocus = "pill:search" }, downTo = requester(selected)) { vm.navigate(Screen.Search) }
                Spacer(Modifier.width(10.u))
                PillAvatar(profile, requester("pill:me"), { lastFocus = "pill:me" }, downTo = requester(selected)) { state.profileMenu = true }
                Spacer(Modifier.width(10.u))
                PillIcon(Icons.Filled.Group, requester("pill:users"), { lastFocus = "pill:users" }, downTo = requester(selected)) { vm.switchUser() }
            }
            // ---- top-right: status, then Options and Settings pills
            GlassPill(Modifier.align(Alignment.TopEnd).offset(x = (-50).u, y = 34.u)) {
                StatusCluster(data.settings.use24h, Modifier.padding(horizontal = 14.u), color = Color.White)
            }
            Row(Modifier.align(Alignment.TopEnd).offset(x = (-50).u, y = 140.u), verticalAlignment = Alignment.CenterVertically) {
                TextPill("Options", Icons.Filled.Menu, requester("pill:options"), { lastFocus = "pill:options" }, downTo = requester(selected)) {
                    game?.let { state.menuFor = it } ?: vm.navigate(Screen.Library(Category.GAME))
                }
                Spacer(Modifier.width(14.u))
                PillIcon(Icons.Filled.Settings, requester("pill:settings"), { lastFocus = "pill:settings" }, downTo = requester(selected)) { vm.navigate(Screen.Settings) }
            }

            // ---- the box-art row
            Row(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = 70.u)
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 90.u, vertical = 24.u),
                horizontalArrangement = Arrangement.spacedBy(20.u),
                verticalAlignment = Alignment.Bottom,
            ) {
                keys.forEachIndexed { i, k ->
                    key(k) {
                        BoxArt(
                            game = games.firstOrNull { it.id == k },
                            special = k,
                            index = i,
                            selected = k == selected,
                            installed = games.firstOrNull { it.id == k }?.let(::isInstalled) ?: true,
                            requester = requester(k),
                            upTo = requester("pill:options"),
                            isFirst = i == 0,
                            isLast = i == keys.lastIndex,
                            onFocused = { selectedKey = k; lastFocus = k },
                            onClick = { if (k == selected) activate(k) else { selectedKey = k; lastFocus = k } },
                            onOptions = { games.firstOrNull { it.id == k }?.let { state.menuFor = it } },
                        )
                    }
                }
            }
        }

        NintendoHomeOverlays(
            vm = vm,
            profile = profile,
            state = state,
            isInstalled = ::isInstalled,
            restoreFocus = ::refocus,
            onGameLeaving = { g ->
                val i = keys.indexOf(g.id)
                val next = keys.getOrNull(i + 1) ?: keys.getOrNull(i - 1) ?: keys.first()
                selectedKey = next; lastFocus = next; pendingFocus = next
            },
            gameMenuAlignment = Alignment.TopEnd,
            gameMenuOffset = (-50).u to 230.u + stageTop,
            profileMenuAlignment = Alignment.TopStart,
            profileMenuOffset = 50.u to 140.u + stageTop,
        )
    }
}

/** The game's title picture, or its name in big bold letters when it has none. */
@Composable
private fun TitleLogo(game: GameEntry?, key: String) {
    val title = game?.titlePath
    if (title != null) {
        AsyncImage(
            model = File(title),
            contentDescription = game.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(1150.u, 300.u),
        )
    } else {
        val text = game?.name ?: if (key == ADD) "Add a Game" else "All Games"
        Text(
            text.uppercase(),
            style = psStyle(110, FontWeight.Black, Color.White).copy(shadow = Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 6f), 18f)),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(1400.u),
        )
    }
}

@Composable
private fun GlassPill(modifier: Modifier, content: @Composable () -> Unit) {
    Row(
        modifier
            .height(84.u)
            .clip(RoundedCornerShape(42.u))
            .background(Color.Black.copy(alpha = 0.38f))
            .border(2.u, Color.White.copy(alpha = 0.22f), RoundedCornerShape(42.u))
            .padding(horizontal = 10.u),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
private fun PillIcon(icon: ImageVector, requester: FocusRequester, onFocused: () -> Unit, downTo: FocusRequester, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val ring by animateFocus(focused)
    Box(
        Modifier
            .size(64.u)
            .focusRequester(requester)
            .focusProperties { down = downTo }
            .onFocusChanged { if (it.isFocused) onFocused() }
            .focusSound()
            .focusRing(ring, CircleShape, 3.u, 8.u)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (focused) 0.3f else 0.12f))
            .nintendoClickable(src, onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(36.u)) }
}

@Composable
private fun PillAvatar(profile: com.hrslauncher.data.Profile, requester: FocusRequester, onFocused: () -> Unit, downTo: FocusRequester, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val ring by animateFocus(focused)
    Box(
        Modifier
            .size(64.u)
            .focusRequester(requester)
            .focusProperties { down = downTo }
            .onFocusChanged { if (it.isFocused) onFocused() }
            .focusSound()
            .focusRing(ring, CircleShape, 3.u, 8.u)
            .clip(CircleShape)
            .border(4.u, Brush.linearGradient(listOf(CursorA, CursorB)), CircleShape)
            .nintendoClickable(src, onClick),
        contentAlignment = Alignment.Center,
    ) { Avatar(profile, 54.u) }
}

@Composable
private fun TextPill(label: String, icon: ImageVector, requester: FocusRequester, onFocused: () -> Unit, downTo: FocusRequester, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val ring by animateFocus(focused)
    val shape = RoundedCornerShape(32.u)
    Row(
        Modifier
            .height(64.u)
            .focusRequester(requester)
            .focusProperties { down = downTo }
            .onFocusChanged { if (it.isFocused) onFocused() }
            .focusSound()
            .focusRing(ring, shape, 3.u, 8.u)
            .clip(shape)
            .background(Color.White.copy(alpha = if (focused) 0.32f else 0.16f))
            .border(2.u, Color.White.copy(alpha = 0.25f), shape)
            .nintendoClickable(src, onClick)
            .padding(horizontal = 22.u),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(32.u))
        Spacer(Modifier.width(10.u))
        Text(label, style = psStyle(28, FontWeight.SemiBold, Color.White))
    }
}

/** One box-art tile. The selected one is taller, with glowing corner brackets that breathe in and out. */
@Composable
private fun BoxArt(
    game: GameEntry?,
    special: String,
    index: Int,
    selected: Boolean,
    installed: Boolean,
    requester: FocusRequester,
    upTo: FocusRequester,
    isFirst: Boolean,
    isLast: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onOptions: () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val w by animateDpAsState(if (selected) SEL_W.u else TILE_W.u, tween(200), label = "w")
    val h by animateDpAsState(if (selected) SEL_H.u else TILE_H.u, tween(200), label = "h")
    val bring = remember { BringIntoViewRequester() }
    val keep = with(LocalDensity.current) { Rect(-300.u.toPx(), 0f, (SEL_W + 300).u.toPx(), SEL_H.u.toPx()) }
    LaunchedEffect(selected, index) { if (selected) { delay(40); bring.bringIntoView(keep) } }
    val breathe by rememberInfiniteTransition(label = "cursor").animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "b")
    val shape = RoundedCornerShape(12.u)
    Box(
        Modifier
            .bringIntoViewRequester(bring)
            .size(w, h)
            .focusRequester(requester)
            .focusProperties {
                up = upTo
                down = FocusRequester.Cancel
                if (isFirst) left = FocusRequester.Cancel
                if (isLast) right = FocusRequester.Cancel
            }
            .onFocusChanged { if (it.isFocused) onFocused() }
            .focusSound()
            .onKeysDown(OptionsKeys) { onOptions() }
            .drawWithContent {
                drawContent()
                if (!selected) return@drawWithContent
                // corner brackets, a little outside the tile, gently pulsing
                val pad = 12.dp.toPx() + breathe * 5.dp.toPx()
                val len = size.minDimension * 0.24f
                val sw = 5.dp.toPx()
                val brush = Brush.linearGradient(listOf(CursorA, CursorB), Offset.Zero, Offset(size.width, size.height))
                val l = -pad; val t = -pad; val r = size.width + pad; val b = size.height + pad
                listOf(
                    listOf(Offset(l, t + len), Offset(l, t), Offset(l + len, t)),
                    listOf(Offset(r - len, t), Offset(r, t), Offset(r, t + len)),
                    listOf(Offset(l, b - len), Offset(l, b), Offset(l + len, b)),
                    listOf(Offset(r - len, b), Offset(r, b), Offset(r, b - len)),
                ).forEach { pts ->
                    // soft glow behind, then the crisp bracket
                    drawLine(brush, pts[0], pts[1], sw * 3.2f, StrokeCap.Round, alpha = 0.25f)
                    drawLine(brush, pts[1], pts[2], sw * 3.2f, StrokeCap.Round, alpha = 0.25f)
                    drawLine(brush, pts[0], pts[1], sw, StrokeCap.Round)
                    drawLine(brush, pts[1], pts[2], sw, StrokeCap.Round)
                }
            }
            .clip(shape)
            .border(2.u, Color.White.copy(alpha = if (selected) 0.6f else 0.18f), shape)
            .nintendoClickable(src, onClick, onOptions),
        contentAlignment = Alignment.Center,
    ) {
        if (game != null) {
            ArtImage(game.packageName, game.iconPath, Modifier.fillMaxSize(), dim = !installed)
        } else {
            Column(
                Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2B2640), Color(0xFF15121F)))),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(if (special == ADD) Icons.Filled.Add else Icons.Filled.Apps, null, tint = Color.White, modifier = Modifier.size(70.u))
                Spacer(Modifier.height(10.u))
                Text(if (special == ADD) "Add Game" else "All Games", style = psStyle(24, FontWeight.SemiBold, Color.White))
            }
        }
    }
}

/** Default Showcase wallpaper (when no custom background is set): a dark scene with a warm ember glow. */
@Composable
fun ShowcaseWallpaper(modifier: Modifier = Modifier) {
    val t by rememberInfiniteTransition(label = "embers").animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "t")
    Canvas(modifier.fillMaxSize()) {
        drawRect(Brush.linearGradient(listOf(Color(0xFF14101C), Color(0xFF2A1420), Color(0xFF0D0B12)), Offset.Zero, Offset(size.width, size.height)))
        drawRect(Brush.radialGradient(listOf(Color(0xAAFF7A1A), Color.Transparent), center = Offset(size.width * 0.82f, size.height * 0.7f), radius = size.width * 0.42f))
        drawRect(Brush.radialGradient(listOf(Color(0x557A5CFF), Color.Transparent), center = Offset(size.width * 0.15f, size.height * 0.25f), radius = size.width * 0.38f))
        // drifting embers
        val r = java.util.Random(4)
        repeat(46) {
            val x0 = r.nextFloat(); val y0 = r.nextFloat(); val sp = 0.4f + r.nextFloat()
            val y = ((y0 - t * sp) % 1f + 1f) % 1f
            val x = x0 + 0.02f * kotlin.math.sin((t * 6.28f * sp + x0 * 10f).toDouble()).toFloat()
            drawCircle(Color(0xFFFFA040).copy(alpha = 0.25f + 0.5f * r.nextFloat()), radius = 2f + 4f * r.nextFloat(), center = Offset(x * size.width, y * size.height))
        }
    }
}
