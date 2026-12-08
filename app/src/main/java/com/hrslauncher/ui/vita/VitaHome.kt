@file:OptIn(ExperimentalComposeUiApi::class)

package com.hrslauncher.ui.vita

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hrslauncher.data.Category
import com.hrslauncher.data.GameEntry
import com.hrslauncher.data.LauncherData
import com.hrslauncher.data.Profile
import com.hrslauncher.input.PadButton
import com.hrslauncher.ui.LauncherViewModel
import com.hrslauncher.ui.Screen
import com.hrslauncher.ui.components.ArtImage
import com.hrslauncher.ui.components.Avatar
import com.hrslauncher.ui.components.ControllerHints
import com.hrslauncher.ui.components.GameBackdrop
import com.hrslauncher.ui.components.Hint
import com.hrslauncher.ui.components.OptionsKeys
import com.hrslauncher.ui.components.RequestInitialFocus
import com.hrslauncher.ui.components.TemplateBackground
import com.hrslauncher.ui.components.animateFocus
import com.hrslauncher.ui.components.focusRing
import com.hrslauncher.ui.components.focusSound
import com.hrslauncher.ui.components.onKeysDown
import com.hrslauncher.ui.components.rememberScreenFocusKey
import com.hrslauncher.ui.components.safeRequest
import com.hrslauncher.ui.components.UiSounds
import com.hrslauncher.ui.nintendo.NintendoHomeOverlays
import com.hrslauncher.ui.nintendo.NintendoHomeState
import com.hrslauncher.ui.nintendo.nintendoClickable
import com.hrslauncher.ui.theme.u
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val PER_PAGE = 10
private const val BUBBLE = 238
private const val AVATAR = "__avatar"
private const val START = "__start"

/** Bubble centres in the 1920x1080 stage: 3, 4, 3, like a Vita home page. */
private val SLOTS = listOf(
    500f to 232f, 960f to 232f, 1420f to 232f,
    262f to 526f, 727f to 526f, 1192f to 526f, 1657f to 526f,
    500f to 820f, 960f to 820f, 1420f to 820f,
)
private fun rowOf(slot: Int) = when { slot < 3 -> 0; slot < 7 -> 1; else -> 2 }

private class VitaBubble(
    val key: String,
    val label: String,
    val game: GameEntry? = null,
    val icon: ImageVector? = null,
    val colors: List<Color> = emptyList(),
    val action: (() -> Unit)? = null,
)

/**
 * "PS Vita UI" home: round, glossy bubbles in pages of ten (3, 4, 3) over the Vita's blue
 * wallpaper, scrolled up and down a page at a time. Opening a game shows its LiveArea, with a big
 * Start button, before it launches.
 */
@Composable
fun VitaHome(vm: LauncherViewModel, data: LauncherData) {
    val profile = vm.activeProfile(data)
    if (profile == null) {
        LaunchedEffect(Unit) { if (vm.current == Screen.Home) vm.switchUser() }
        return
    }
    val scope = rememberCoroutineScope()
    val state = remember { NintendoHomeState() }
    val games = remember(profile.games) { profile.gamesIn(Category.GAME) }
    val apps by vm.apps.collectAsStateWithLifecycle()
    val installed = remember(apps) { apps.map { it.packageName }.toSet() }
    fun isInstalled(g: GameEntry) = !vm.appsLoaded || g.packageName in installed

    var liveArea by remember { mutableStateOf<GameEntry?>(null) }

    val system = listOf(
        VitaBubble("__lib", "Game Library", icon = Icons.Filled.Apps, colors = listOf(Color(0xFF6FB6FF), Color(0xFF1349C9))) { vm.navigate(Screen.Library(Category.GAME)) },
        VitaBubble("__add", "Add Game", icon = Icons.Filled.Add, colors = listOf(Color(0xFF8BE28B), Color(0xFF1C8A3A))) { vm.navigate(Screen.AddGame(Category.GAME)) },
        VitaBubble("__search", "Search", icon = Icons.Filled.Search, colors = listOf(Color(0xFFFFC46B), Color(0xFFD9640F))) { vm.navigate(Screen.Search) },
        VitaBubble("__media", "Media", icon = Icons.Filled.PlayCircle, colors = listOf(Color(0xFFC59BFF), Color(0xFF5B23C8))) { vm.navigate(Screen.Library(Category.MEDIA)) },
        VitaBubble("__stats", "Play Activity", icon = Icons.Filled.EmojiEvents, colors = listOf(Color(0xFF5A5A5A), Color(0xFF0E0E0E))) { state.statsOpen = true },
        VitaBubble("__users", "Users", icon = Icons.Filled.Group, colors = listOf(Color(0xFF7FE3F2), Color(0xFF0C8FA8))) { vm.switchUser() },
        VitaBubble("__settings", "Settings", icon = Icons.Filled.Settings, colors = listOf(Color(0xFFDCE3EE), Color(0xFF7D8796))) { vm.navigate(Screen.Settings) },
        VitaBubble("__power", "Power", icon = Icons.Filled.PowerSettingsNew, colors = listOf(Color(0xFFFF8A8A), Color(0xFFB3141C))) { vm.toggleControlCenter() },
    )
    val bubbles = remember(games) { games.map { VitaBubble(it.id, it.name, game = it) } } + system
    val pages = bubbles.chunked(PER_PAGE)

    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    fun requester(k: String) = requesters.getOrPut(k) { FocusRequester() }
    var lastFocus by rememberScreenFocusKey()
    val startKey = lastFocus?.takeIf { k -> bubbles.any { it.key == k } } ?: bubbles.first().key
    var page by remember { mutableIntStateOf(bubbles.indexOfFirst { it.key == startKey }.coerceAtLeast(0) / PER_PAGE) }
    if (page > pages.lastIndex) page = pages.lastIndex
    var pageDir by remember { mutableIntStateOf(1) }
    var pendingFocus by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pendingFocus, page) {
        val k = pendingFocus ?: return@LaunchedEffect
        delay(60)
        requester(k).safeRequest()
        pendingFocus = null
    }
    RequestInitialFocus { listOfNotNull(lastFocus?.let { requester(it) }, requester(pages[page].first().key)) }

    fun goPage(to: Int, focusSlot: Int) {
        if (to !in pages.indices || to == page) return
        pageDir = if (to > page) 1 else -1
        page = to
        val list = pages[to]
        pendingFocus = list[focusSlot.coerceIn(0, list.lastIndex)].key
        UiSounds.move()
    }

    fun activate(b: VitaBubble) {
        val g = b.game
        if (g != null) {
            liveArea = g
            lastFocus = b.key
        } else b.action?.invoke()
    }

    fun refocus() {
        scope.launch {
            delay(40)
            if (lastFocus?.let { requester(it).safeRequest() } != true) requester(pages[page].first().key).safeRequest()
        }
    }

    val overlayOpen = state.menuFor != null || state.profileMenu || state.statsOpen || state.confirmRemove != null || state.launching != null || liveArea != null

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || overlayOpen || e.nativeKeyEvent.repeatCount > 0) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.ButtonY -> { vm.navigate(Screen.Search); true }
                    Key.ButtonL1, Key.PageUp -> { goPage(page - 1, 0); true }
                    Key.ButtonR1, Key.PageDown -> { goPage(page + 1, 0); true }
                    else -> false
                }
            }
    ) {
        val stageTop = ((maxHeight - 1080.u) / 2).coerceAtLeast(0.dp)
        TemplateBackground()
        Box(Modifier.fillMaxWidth().height(1080.u).align(Alignment.Center)) {
            // swipe up and down to change pages, like the Vita's touch screen
            var drag by remember { mutableFloatStateOf(0f) }
            AnimatedContent(
                targetState = page,
                transitionSpec = {
                    (slideInVertically(tween(380)) { it * pageDir } + fadeIn(tween(260))) togetherWith
                        (slideOutVertically(tween(380)) { -it * pageDir } + fadeOut(tween(220)))
                },
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(pages.size) {
                        detectVerticalDragGestures(
                            onDragStart = { drag = 0f },
                            onVerticalDrag = { _, d -> drag += d },
                            onDragEnd = { if (drag < -120) goPage(page + 1, 0) else if (drag > 120) goPage(page - 1, 0) },
                        )
                    },
                contentAlignment = Alignment.TopCenter,
                label = "vitaPage",
            ) { p ->
                val list = pages.getOrElse(p) { emptyList() }
                val lastRow = list.indices.maxOfOrNull { rowOf(it) } ?: 0
                // the 1920-wide page is centred, so wider screens get even margins on both sides
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) { Box(Modifier.width(1920.u).height(1080.u)) {
                    list.forEachIndexed { slot, b ->
                        key(b.key) {
                            Bubble(
                                bubble = b,
                                slot = slot,
                                installed = b.game == null || isInstalled(b.game),
                                requester = requester(b.key),
                                onFocused = { lastFocus = b.key },
                                onClick = {
                                    if (lastFocus == b.key) activate(b) else { lastFocus = b.key; requester(b.key).safeRequest() }
                                },
                                onOptions = { b.game?.let { state.menuFor = it } },
                                onEdge = { down ->
                                    val row = rowOf(slot)
                                    when {
                                        down && row == lastRow -> { if (p < pages.lastIndex) { goPage(p + 1, if (slot <= 2) slot else 0); true } else false }
                                        !down && row == 0 -> {
                                            if (p > 0) { goPage(p - 1, 7 + slot.coerceAtMost(2)); true }
                                            else { requester(AVATAR).safeRequest(); true }
                                        }
                                        else -> false
                                    }
                                },
                            )
                        }
                    }
                } }
            }

            // page dots down the right edge
            if (pages.size > 1) {
                Column(Modifier.align(Alignment.CenterEnd).padding(end = 26.u)) {
                    pages.indices.forEach { i ->
                        Box(
                            Modifier
                                .padding(vertical = 9.u)
                                .size(if (i == page) 20.u else 14.u)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = if (i == page) 1f else 0.45f))
                        )
                    }
                }
            }

            VitaTopBar(data.settings.use24h, games, rightPad = 230)
            NoticeBubble(profile, requester(AVATAR), onDown = { requester(pages[page].first().key).safeRequest() }) { state.profileMenu = true }
        }

        liveArea?.let { g ->
            LiveArea(
                game = g,
                installed = isInstalled(g),
                use24h = data.settings.use24h,
                recent = games,
                onStart = {
                    liveArea = null
                    state.play(vm, g, isInstalled(g))
                },
                onOptions = { liveArea = null; state.menuFor = g },
                onClose = { liveArea = null; refocus() },
            )
        }

        NintendoHomeOverlays(
            vm = vm,
            profile = profile,
            state = state,
            isInstalled = ::isInstalled,
            restoreFocus = ::refocus,
            onGameLeaving = { g ->
                val i = bubbles.indexOfFirst { it.key == g.id }
                val next = bubbles.getOrNull(i + 1) ?: bubbles.getOrNull(i - 1) ?: bubbles.first()
                lastFocus = next.key
                page = (bubbles.indexOf(next).coerceAtLeast(0)) / PER_PAGE
                pendingFocus = next.key
            },
            gameMenuAlignment = Alignment.TopStart,
            gameMenuOffset = 640.u to 240.u + stageTop,
            profileMenuAlignment = Alignment.TopEnd,
            profileMenuOffset = (-60).u to 150.u + stageTop,
        )
    }
}

/** One round, glossy bubble with its name underneath. Pops in when its page appears. */
@Composable
private fun Bubble(
    bubble: VitaBubble,
    slot: Int,
    installed: Boolean,
    requester: FocusRequester,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onOptions: () -> Unit,
    onEdge: (down: Boolean) -> Boolean,
) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val ring by animateFocus(focused)
    val grow by animateFloatAsState(if (focused) 1.1f else 1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow), label = "grow")
    val pop = remember { Animatable(0.55f) }
    LaunchedEffect(Unit) {
        delay(slot * 22L)
        pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium))
    }
    val (cx, cy) = SLOTS[slot]
    val labelW = 380
    Column(
        Modifier
            .offset(x = (cx - labelW / 2).u, y = (cy - BUBBLE / 2).u)
            .width(labelW.u)
            .graphicsLayer { alpha = pop.value.coerceIn(0f, 1f) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(BUBBLE.u)
                .scale(grow * pop.value)
                .focusRequester(requester)
                .onFocusChanged { if (it.isFocused) onFocused() }
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (e.key) {
                        Key.DirectionDown -> onEdge(true)
                        Key.DirectionUp -> onEdge(false)
                        else -> false
                    }
                }
                .focusSound()
                .onKeysDown(OptionsKeys) { onOptions() }
                .focusRing(ring, CircleShape, 5.u, 18.u)
                .shadow(14.u, CircleShape, clip = false)
                .clip(CircleShape)
                .nintendoClickable(src, onClick, onOptions)
                .vitaSphere(),
            contentAlignment = Alignment.Center,
        ) {
            val g = bubble.game
            if (g != null) {
                ArtImage(g.packageName, g.iconPath, Modifier.fillMaxSize(), dim = !installed)
            } else {
                Box(Modifier.fillMaxSize().background(Brush.radialGradient(bubble.colors)), contentAlignment = Alignment.Center) {
                    bubble.icon?.let { Icon(it, null, tint = Color.White, modifier = Modifier.size((BUBBLE * 0.46f).u)) }
                }
            }
        }
        Spacer(Modifier.height(8.u))
        Text(
            bubble.label,
            style = vitaLabel(28),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** The blue bubble in the top-right corner. Here it holds the user's picture and opens the user menu. */
@Composable
private fun NoticeBubble(profile: Profile, requester: FocusRequester, onDown: () -> Unit, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val ring by animateFocus(focused)
    Box(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = 40.u, y = (-40).u)
                .size(190.u)
                .focusRequester(requester)
                .onPreviewKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown) { onDown(); true } else false
                }
                .focusSound()
                .focusRing(ring, CircleShape, 5.u, 16.u)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(Color(0xFF7CC0FF), Color(0xFF1A5BE0), Color(0xFF0B2E9A))))
                .nintendoClickable(src, onClick)
                .vitaSphere(),
        ) {
            Avatar(profile, 92.u, Modifier.align(Alignment.Center).offset(x = (-22).u, y = 22.u).border(3.u, Color.White, CircleShape))
        }
    }
}

/**
 * A game's LiveArea: its art across the screen, its bubble and name, and the big Start button.
 * Back closes it; Options opens the game's menu.
 */
@Composable
private fun LiveArea(
    game: GameEntry,
    installed: Boolean,
    use24h: Boolean,
    recent: List<GameEntry>,
    onStart: () -> Unit,
    onOptions: () -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val start = remember { FocusRequester() }
    RequestInitialFocus(start)
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(320)) }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = appear.value; scaleX = 0.94f + 0.06f * appear.value; scaleY = scaleX }
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && (e.key == Key.ButtonB || e.key == Key.Escape)) { onClose(); true } else false
            }
    ) {
        TemplateBackground()
        VitaTopBar(use24h, recent, rightPad = 40)
        Box(Modifier.width(1920.u).height(1080.u).align(Alignment.Center)) {
            // the LiveArea card: the game's background art in a big rounded panel
            Box(
                Modifier
                    .padding(start = 70.u, top = 100.u)
                    .size(1780.u, 900.u)
                    .shadow(24.u, RoundedCornerShape(26.u))
                    .clip(RoundedCornerShape(26.u))
            ) {
                GameBackdrop(game, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.15f), Color.Transparent, Color.Black.copy(alpha = 0.65f)))))
            }
            // game bubble and name, top-left
            Box(
                Modifier
                    .offset(x = 120.u, y = 150.u)
                    .size(170.u)
                    .shadow(14.u, CircleShape)
                    .clip(CircleShape)
                    .vitaSphere()
            ) { ArtImage(game.packageName, game.iconPath, Modifier.fillMaxSize(), dim = !installed) }
            Column(Modifier.offset(x = 320.u, y = 175.u).width(1400.u)) {
                Text(game.name, style = vitaLabel(56, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (game.description.isNotBlank()) {
                    Spacer(Modifier.height(8.u))
                    Text(game.description, style = vitaLabel(28, FontWeight.Normal), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            // the big Start button
            StartGate(
                label = if (installed) "Start" else "Remove",
                requester = start,
                onClick = onStart,
                onOptions = onOptions,
                modifier = Modifier.align(Alignment.Center).offset(y = 170.u),
            )
            ControllerHints(
                listOf(Hint(PadButton.OPTIONS, "Options"), Hint(PadButton.BACK, "Back"), Hint(PadButton.CONFIRM, "Start")),
                Modifier.align(Alignment.BottomEnd).padding(end = 110.u, bottom = 110.u),
            )
        }
    }
}

@Composable
private fun StartGate(label: String, requester: FocusRequester, onClick: () -> Unit, onOptions: () -> Unit, modifier: Modifier) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val ring by animateFocus(focused)
    val shape = RoundedCornerShape(34.u)
    Box(
        modifier
            .size(520.u, 170.u)
            .focusRequester(requester)
            .onKeysDown(OptionsKeys) { onOptions() }
            .focusRing(ring, shape, 5.u, 22.u)
            .shadow(18.u, shape)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.96f), Color(0xFFDDE8F7))))
            .border(3.u, Color.White, shape)
            .nintendoClickable(src, onClick, onOptions),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.PlayArrow, null, tint = VitaBlue, modifier = Modifier.size(64.u))
            Spacer(Modifier.width(10.u))
            Text(label, style = com.hrslauncher.ui.components.psStyle(58, FontWeight.Bold, Color(0xFF1B2A4A)))
        }
    }
}
