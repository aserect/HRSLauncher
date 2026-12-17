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
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.unit.sp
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

/**
 * "Showcase UI": the selected game's title logo big in the middle of your wallpaper, an optional
 * 3D model turning slowly above it, and a row of box art along the bottom with a glowing
 * white outline on the selected one. Small dark bars at the top hold shortcuts and the clock.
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
    // Games or Media, like the PS5 home (L1 / R1 or the tabs at the top left)
    val tab = vm.homeTab
    val games = remember(profile.games, tab) { profile.gamesIn(tab) }
    var musicOpen by remember { mutableStateOf(false) }
    val keys = remember(games) { games.map { it.id } + ADD + ALL }
    val apps by vm.apps.collectAsStateWithLifecycle()
    val installed = remember(apps) { apps.map { it.packageName }.toSet() }
    fun isInstalled(g: GameEntry) = !vm.appsLoaded || g.packageName in installed

    var selectedKey by remember(tab) { mutableStateOf(vm.homeSelection[tab]?.takeIf { it in keys } ?: keys.first()) }
    val selected = selectedKey.takeIf { it in keys } ?: keys.first()
    LaunchedEffect(selected, tab) { vm.homeSelection[tab] = selected }
    LaunchedEffect(selected, games) { vm.hoverGame(games.firstOrNull { it.id == selected }) }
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
            ADD -> vm.navigate(Screen.AddGame(tab))
            ALL -> vm.navigate(Screen.Library(tab))
            else -> games.firstOrNull { it.id == k }?.let { state.play(vm, it, isInstalled(it)) }
        }
    }
    val overlayOpen = state.menuFor != null || state.profileMenu || state.statsOpen || state.confirmRemove != null || state.launching != null || musicOpen
    fun switchTab(to: Category) {
        if (to == tab) return
        vm.homeTab = to
        val k = vm.homeSelection[to]
        lastFocus = null
        scope.launch { delay(60); (k?.let { requester(it) } ?: requester(ADD)).safeRequest() || requester(ALL).safeRequest() }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || overlayOpen || e.nativeKeyEvent.repeatCount > 0) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.ButtonY -> { vm.navigate(Screen.Search); true }
                    Key.ButtonX -> { vm.switchUser(); true }
                    Key.ButtonL1 -> { switchTab(Category.GAME); true }
                    Key.ButtonR1 -> { switchTab(Category.MEDIA); true }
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
            val pose = game?.modelPose ?: com.hrslauncher.data.ModelPose()
            Box(Modifier.align(Alignment.TopCenter).offset(y = 80.u).width(1920.u).height(640.u)) {
                if (model != null) {
                    AndroidView(
                        factory = { ModelSpinner(it) },
                        update = { it.show(model); it.pose = pose },
                        onRelease = { it.destroy() },
                        modifier = Modifier.align(Alignment.TopCenter).offset(x = pose.x.u, y = pose.y.u).size((700 * pose.scale).u, (400 * pose.scale).u),
                    )
                }
                AnimatedContent(
                    targetState = game,
                    transitionSpec = { (fadeIn(tween(320)) + scaleIn(tween(380), initialScale = 0.9f)) togetherWith fadeOut(tween(160)) },
                    contentKey = { it?.id ?: selected },
                    modifier = Modifier.align(if (model != null) Alignment.BottomCenter else Alignment.Center).padding(bottom = if (model != null) 10.u else 0.u),
                    label = "title",
                ) { g ->
                    TitleLogo(g, selected, tab)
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
            // ---- Games / Media tabs, under the left pill
            Row(Modifier.offset(x = 50.u, y = 140.u), verticalAlignment = Alignment.CenterVertically) {
                TabChip("Games", tab == Category.GAME, requester("tab:games"), { lastFocus = "tab:games" }, downTo = requester(selected)) { switchTab(Category.GAME) }
                Spacer(Modifier.width(10.u))
                TabChip("Media", tab == Category.MEDIA, requester("tab:media"), { lastFocus = "tab:media" }, downTo = requester(selected)) { switchTab(Category.MEDIA) }
            }
            // ---- what's playing on this device (a song or a video), top middle; hidden when nothing is
            if (rememberNowPlayingVisible()) {
                NowPlayingPill(
                    requester("pill:music"), downTo = requester(selected), onFocused = { lastFocus = "pill:music" }, onOpen = { musicOpen = true },
                    modifier = Modifier.align(Alignment.TopCenter).offset(y = 34.u),
                )
            }
            // ---- top-right: status, then Options and Settings pills
            GlassPill(Modifier.align(Alignment.TopEnd).offset(x = (-50).u, y = 34.u)) {
                StatusCluster(data.settings.use24h, Modifier.padding(horizontal = 14.u), color = Color.White)
            }
            Row(Modifier.align(Alignment.TopEnd).offset(x = (-50).u, y = 140.u), verticalAlignment = Alignment.CenterVertically) {
                TextPill("Options", Icons.Filled.Menu, requester("pill:options"), { lastFocus = "pill:options" }, downTo = requester(selected)) {
                    game?.let { state.menuFor = it } ?: vm.navigate(Screen.Library(tab))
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
                horizontalArrangement = Arrangement.spacedBy(30.u),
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
                            media = tab == Category.MEDIA,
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
        if (musicOpen) NowPlayingPanel { musicOpen = false; refocus() }
    }
}

/** The game's title picture, or its name in big bold letters when it has none. */
@Composable
private fun TitleLogo(game: GameEntry?, key: String, tab: Category) {
    val title = game?.titlePath
    if (title != null) {
        AsyncImage(
            model = File(title),
            contentDescription = game.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(1150.u, 300.u),
        )
    } else {
        val media = tab == Category.MEDIA
        val text = game?.name ?: if (key == ADD) (if (media) "Add Media" else "Add a Game") else (if (media) "All Media" else "All Games")
        val own = com.hrslauncher.ui.components.rememberCustomFont(game?.titleFont)
        Text(
            if (own != null) text else text.uppercase(),
            style = psStyle(120, FontWeight.Normal, Color.White).copy(
                fontFamily = own ?: com.hrslauncher.ui.components.AntonFont,
                letterSpacing = if (own != null) 0.sp else 2.sp,
                lineHeight = 130.u.value.sp,
                shadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 4f), 12f),
            ),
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
            .height(72.u)
            .clip(RoundedCornerShape(16.u))
            .background(Color(0xCC121216))
            .border(2.u, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.u))
            .padding(horizontal = 8.u),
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
            .size(56.u)
            .focusRequester(requester)
            .focusProperties { down = downTo }
            .onFocusChanged { if (it.isFocused) onFocused() }
            .focusSound()
            .focusRing(ring, RoundedCornerShape(12.u), 3.u, 6.u)
            .clip(RoundedCornerShape(12.u))
            .background(Color.White.copy(alpha = if (focused) 0.22f else 0f))
            .nintendoClickable(src, onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(32.u)) }
}

@Composable
private fun PillAvatar(profile: com.hrslauncher.data.Profile, requester: FocusRequester, onFocused: () -> Unit, downTo: FocusRequester, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val ring by animateFocus(focused)
    Box(
        Modifier
            .size(56.u)
            .focusRequester(requester)
            .focusProperties { down = downTo }
            .onFocusChanged { if (it.isFocused) onFocused() }
            .focusSound()
            .focusRing(ring, CircleShape, 3.u, 6.u)
            .clip(CircleShape)
            .border(2.u, Color.White.copy(alpha = 0.85f), CircleShape)
            .nintendoClickable(src, onClick),
        contentAlignment = Alignment.Center,
    ) { Avatar(profile, 50.u) }
}

@Composable
private fun TextPill(label: String, icon: ImageVector, requester: FocusRequester, onFocused: () -> Unit, downTo: FocusRequester, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val ring by animateFocus(focused)
    val shape = RoundedCornerShape(14.u)
    Row(
        Modifier
            .height(60.u)
            .focusRequester(requester)
            .focusProperties { down = downTo }
            .onFocusChanged { if (it.isFocused) onFocused() }
            .focusSound()
            .focusRing(ring, shape, 3.u, 8.u)
            .clip(shape)
            .background(if (focused) Color.White.copy(alpha = 0.92f) else Color(0xCC121216))
            .border(2.u, Color.White.copy(alpha = 0.12f), shape)
            .nintendoClickable(src, onClick)
            .padding(horizontal = 20.u),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fg = if (focused) Color(0xFF121216) else Color.White
        Icon(icon, null, tint = fg, modifier = Modifier.size(28.u))
        Spacer(Modifier.width(10.u))
        Text(label, style = psStyle(26, FontWeight.SemiBold, fg).copy(fontFamily = com.hrslauncher.ui.components.BarlowFont))
    }
}

/** A Games / Media tab: white when it's the one showing. */
@Composable
private fun TabChip(label: String, active: Boolean, requester: FocusRequester, onFocused: () -> Unit, downTo: FocusRequester, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val ring by animateFocus(focused)
    val shape = RoundedCornerShape(14.u)
    Box(
        Modifier
            .height(56.u)
            .focusRequester(requester)
            .focusProperties { down = downTo }
            .onFocusChanged { if (it.isFocused) onFocused() }
            .focusSound()
            .focusRing(ring, shape, 3.u, 8.u)
            .clip(shape)
            .background(if (active) Color.White.copy(alpha = 0.92f) else Color(0xCC121216))
            .border(2.u, Color.White.copy(alpha = 0.12f), shape)
            .nintendoClickable(src, onClick)
            .padding(horizontal = 24.u),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = psStyle(24, FontWeight.SemiBold, if (active) Color(0xFF121216) else Color.White).copy(fontFamily = com.hrslauncher.ui.components.BarlowFont))
    }
}

/** One box-art tile. The selected one is taller and outlined in white. */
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
    media: Boolean = false,
) {
    val src = remember { MutableInteractionSource() }
    val w by animateDpAsState(if (selected) SEL_W.u else TILE_W.u, tween(200), label = "w")
    val h by animateDpAsState(if (selected) SEL_H.u else TILE_H.u, tween(200), label = "h")
    val bring = remember { BringIntoViewRequester() }
    val keep = with(LocalDensity.current) { Rect(-300.u.toPx(), 0f, (SEL_W + 300).u.toPx(), SEL_H.u.toPx()) }
    LaunchedEffect(selected, index) { if (selected) { delay(40); bring.bringIntoView(keep) } }
    val shape = RoundedCornerShape(10.u)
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
                // a plain white outline a little outside the tile
                val gap = 6.dp.toPx()
                val sw = 3.dp.toPx()
                drawRoundRect(
                    Color.White,
                    topLeft = Offset(-gap, -gap),
                    size = androidx.compose.ui.geometry.Size(size.width + gap * 2, size.height + gap * 2),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(16.dp.toPx()),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(sw),
                )
            }
            .graphicsLayer { alpha = if (selected) 1f else 0.78f }
            .clip(shape)
            .nintendoClickable(src, onClick, onOptions),
        contentAlignment = Alignment.Center,
    ) {
        if (game != null) {
            ArtImage(game.packageName, game.iconPath, Modifier.fillMaxSize(), dim = !installed)
        } else {
            Column(
                Modifier.fillMaxSize().background(Color(0xE61A1A1F)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(if (special == ADD) Icons.Filled.Add else Icons.Filled.Apps, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(56.u))
                Spacer(Modifier.height(10.u))
                Text(if (special == ADD) (if (media) "Add Media" else "Add Game") else (if (media) "All Media" else "All Games"), style = psStyle(24, FontWeight.SemiBold, Color.White).copy(fontFamily = com.hrslauncher.ui.components.BarlowFont))
            }
        }
    }
}

/** Default Showcase background (when no custom one is set): plain black. */
@Composable
fun ShowcaseWallpaper(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(Color.Black))
}
