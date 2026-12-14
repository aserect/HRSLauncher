@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.hrslauncher.ui.lock

import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Done
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.hrslauncher.data.GameEntry
import com.hrslauncher.data.ImageStore
import com.hrslauncher.data.LauncherData
import com.hrslauncher.data.LockItem
import com.hrslauncher.data.LockScreen
import com.hrslauncher.ui.LauncherViewModel
import com.hrslauncher.ui.components.ArtImage
import com.hrslauncher.ui.components.CustomBackground
import com.hrslauncher.ui.components.PsDialog
import com.hrslauncher.ui.components.PsPillButton
import com.hrslauncher.ui.components.PsTextField
import com.hrslauncher.ui.components.RequestInitialFocus
import com.hrslauncher.ui.components.TemplateBackground
import com.hrslauncher.ui.components.psStyle
import com.hrslauncher.ui.components.safeRequest
import com.hrslauncher.ui.nintendo.isSystemKey
import com.hrslauncher.ui.theme.u
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/** Colours an item can be switched between. */
private val LockColors = listOf(0xFFFFFFFF, 0xFF7FE3FF, 0xFFB79CFF, 0xFFFF8FC8, 0xFFFFD36B, 0xFF8CF0A0, 0xFFFF6B6B, 0xFF111111)

private fun shadowed(style: TextStyle) = style.copy(shadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 3f), 10f))

/** The items of a lock screen, placed on the 1920x1080 stage. [selected] gets a dashed outline (editor only). */
@Composable
private fun LockStage(lock: LockScreen, use24h: Boolean, recent: GameEntry?, selected: String?, onItemTap: ((String) -> Unit)? = null, onDrag: ((String, Float, Float) -> Unit)? = null) {
    val now by produceState(LocalDateTime.now()) { while (true) { value = LocalDateTime.now(); delay(1_000) } }
    val ctx = LocalContext.current
    val battery by produceState(-1) {
        while (true) {
            val b = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            value = b?.let { it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / it.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1) } ?: -1
            delay(30_000)
        }
    }
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val stageW = maxWidth
        val stageH = maxHeight
        lock.items.forEach { item ->
            val color = Color(item.color)
            val isSel = item.id == selected
            val font = com.hrslauncher.ui.components.rememberCustomFont(item.font)
            fun f(style: TextStyle) = if (font != null) style.copy(fontFamily = font) else style
            Box(
                Modifier
                    // centre the item on its x/y; everything after this moves with it
                    .layoutCentered(item.x, item.y, stageW, stageH)
                    .graphicsLayer { scaleX = item.scale; scaleY = item.scale }
                    .then(if (isSel) Modifier.border(3.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(10.dp)).padding(8.dp) else Modifier)
                    .then(
                        if (onItemTap != null) Modifier.pointerInput(item.id) {
                            detectTapGestures { onItemTap(item.id) }
                        } else Modifier
                    )
                    .then(
                        if (onDrag != null) Modifier.pointerInput(item.id, stageW, stageH) {
                            detectDragGestures(onDragStart = { onItemTap?.invoke(item.id) }) { change, d ->
                                change.consume()
                                val w = with(density) { stageW.toPx() }
                                val h = with(density) { stageH.toPx() }
                                onDrag(item.id, d.x / w, d.y / h)
                            }
                        } else Modifier
                    )
            ) {
                when (item.type) {
                    "CLOCK" -> Text(now.format(DateTimeFormatter.ofPattern(if (use24h) "HH:mm" else "h:mm", Locale.getDefault())), style = f(shadowed(psStyle(200, FontWeight.Light, color))))
                    "DATE" -> Text(now.format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault())), style = f(shadowed(psStyle(46, FontWeight.Normal, color))))
                    "BATTERY" -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.BatteryFull, null, tint = color, modifier = Modifier.size(48.u))
                        Spacer(Modifier.width(8.u))
                        Text(if (battery >= 0) "$battery%" else "--", style = f(shadowed(psStyle(40, FontWeight.Medium, color))))
                    }
                    "TEXT" -> Text(item.text.ifBlank { "Your text" }, style = f(shadowed(psStyle(56, FontWeight.SemiBold, color))), textAlign = TextAlign.Center)
                    "IMAGE" -> if (item.path != null) {
                        AsyncImage(model = File(item.path), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size(420.u))
                    }
                    "RECENT" -> if (recent != null) {
                        Row(
                            Modifier.clip(RoundedCornerShape(22.u)).background(Color.Black.copy(alpha = 0.4f)).padding(16.u),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ArtImage(recent.packageName, recent.iconPath, Modifier.size(120.u).clip(RoundedCornerShape(16.u)))
                            Spacer(Modifier.width(20.u))
                            Column {
                                Text("Last played", style = f(psStyle(24, color = color.copy(alpha = 0.75f))))
                                Text(recent.name, style = f(psStyle(38, FontWeight.SemiBold, color)), maxLines = 1)
                            }
                        }
                    } else {
                        Text("Last played game", style = f(shadowed(psStyle(30, color = color))))
                    }
                }
            }
        }
    }
}

/** Places a child so that its centre sits at (fx, fy) of the stage. */
private fun Modifier.layoutCentered(fx: Float, fy: Float, w: Dp, h: Dp): Modifier = this.layout { measurable, _ ->
    val p = measurable.measure(androidx.compose.ui.unit.Constraints())
    layout(0, 0) {
        p.place((w.roundToPx() * fx - p.width / 2f).toInt(), (h.roundToPx() * fy - p.height / 2f).toInt())
    }
}

@Composable
private fun LockBackground(lock: LockScreen) {
    val bg = lock.background
    if (bg != null) CustomBackground(bg) else TemplateBackground()
}

/** The lock screen shown when HRSLauncher opens (when turned on in Settings). Any button or a tap unlocks. */
@Composable
fun CustomLockScreen(vm: LauncherViewModel, data: LauncherData, onContinue: () -> Unit) {
    val lock = data.settings.lockScreen
    val focus = remember { FocusRequester() }
    RequestInitialFocus(focus)
    val scope = rememberCoroutineScope()
    val out = remember { Animatable(0f) }
    var done by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf(0) }
    var solved by remember { mutableStateOf<String?>(null) }
    val unlock = {
        if (!done) {
            done = true
            scope.launch { out.animateTo(1f, tween(380)); onContinue() }
        }
    }
    // with a passcode, any button asks for it first
    val go = { if (lock.hasPasscode) asking = true else unlock() }
    val recent = remember(data) { data.profiles.find { it.id == data.lastProfileId }?.games?.maxByOrNull { it.lastPlayedAt }?.takeIf { it.lastPlayedAt > 0 } }
    val hint by rememberInfiniteTransition(label = "hint").animateFloat(0.45f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "h")
    Box(
        Modifier
            .fillMaxSize()
            .focusRequester(focus)
            .onKeyEvent { e -> if (!asking && e.type == KeyEventType.KeyDown && e.key != Key.Back && !isSystemKey(e.nativeKeyEvent.keyCode)) { go(); true } else false }
            .focusable()
            .pointerInput(Unit) { detectTapGestures { if (!asking) go() } }
            .graphicsLayer { alpha = 1f - out.value; translationY = -size.height * 0.08f * out.value }
    ) {
        LockBackground(lock)
        LockStage(lock, data.settings.use24h, recent, selected = null)
        val code = solved
        if (code != null) {
            OcarinaSolved(parseOcarina(code), lock.ocarinaSong?.takeIf { java.io.File(it).exists() }) { unlock() }
        } else if (asking) {
            PasscodeEntry(
                type = lock.passType,
                title = if (lock.passType == "OCARINA") "Play Your Song" else "Enter Passcode",
                hint = passHint(lock.passType),
                length = lock.passLength,
                wrong = wrong,
                onEntered = { code ->
                    when {
                        passcodeHash(lock.passType, code) != lock.passHash -> wrong++
                        lock.passType == "OCARINA" -> solved = code
                        else -> unlock()
                    }
                },
                onCancel = { asking = false; scope.launch { delay(60); focus.safeRequest() } },
            )
        } else Text(
            "Press any button",
            style = shadowed(psStyle(30, FontWeight.Medium, Color.White)),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 60.u).graphicsLayer { alpha = hint },
        )
    }
}

/**
 * Lock screen editor. Controller: L1/R1 pick an item, the D-pad moves it, Y makes it bigger, X
 * smaller, Options opens the menu (add clock, date, battery, text, picture or last game played,
 * change colour, font or text, delete, background). Touch: drag items, tap to pick, use the buttons.
 * Back saves and leaves.
 */
@Composable
fun LockEditorScreen(vm: LauncherViewModel, data: LauncherData) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var lock by remember { mutableStateOf(data.settings.lockScreen) }
    var selected by remember { mutableStateOf(lock.items.firstOrNull()?.id) }
    var menuOpen by remember { mutableStateOf(false) }
    var textFor by remember { mutableStateOf<String?>(null) }   // item id being given text, or "new"
    var textValue by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    RequestInitialFocus(focus)
    fun refocus() { scope.launch { delay(60); focus.safeRequest() } }

    fun save() { vm.updateSettings { it.copy(lockScreen = lock) } }
    fun leave() { save(); vm.back() }
    BackHandler(enabled = !menuOpen && textFor == null) { leave() }

    fun update(id: String?, change: (LockItem) -> LockItem) {
        if (id == null) return
        lock = lock.copy(items = lock.items.map { if (it.id == id) change(it) else it })
    }
    fun add(type: String, text: String = "", path: String? = null) {
        val item = LockItem(UUID.randomUUID().toString(), type, 0.5f, 0.5f, 1f, text, path)
        lock = lock.copy(items = lock.items + item)
        selected = item.id
    }
    fun cycle(d: Int) {
        val ids = lock.items.map { it.id }
        if (ids.isEmpty()) return
        val i = ids.indexOf(selected)
        selected = ids[((if (i < 0) 0 else i + d) % ids.size + ids.size) % ids.size]
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val p = ImageStore.importFit(ctx, uri, 1400, 1400, "lock")
            if (p == null) vm.showToast("Couldn't use that picture.") else add("IMAGE", path = p)
            refocus()
        } else refocus()
    }
    val bgPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val p = if (ImageStore.isVideo(ImageStore.extensionOf(ctx, uri).let { "x.$it" })) {
                ImageStore.importFile(ctx, uri, "lockbg", ImageStore.extensionOf(ctx, uri))
            } else ImageStore.importCover(ctx, uri, "lockbg")
            if (p == null) vm.showToast("Couldn't use that file.") else { ImageStore.delete(lock.background); lock = lock.copy(background = p) }
            refocus()
        } else refocus()
    }

    // a font file for the selected item's text; the old one is removed if nothing else uses it
    fun dropFont(path: String?, except: String) {
        if (path != null && lock.items.none { it.id != except && it.font == path }) ImageStore.delete(path)
    }
    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val target = selected
        if (uri != null && target != null) scope.launch {
            val p = ImageStore.importFont(ctx, uri)
            if (p == null) vm.showToast("Pick a .ttf or .otf font file.")
            else {
                lock.items.find { it.id == target }?.let { dropFont(it.font, target) }
                update(target) { it.copy(font = p) }
            }
            refocus()
        } else refocus()
    }

    val recent = remember(data) { vm.activeProfile(data)?.games?.maxByOrNull { it.lastPlayedAt }?.takeIf { it.lastPlayedAt > 0 } }

    Box(
        Modifier
            .fillMaxSize()
            .focusRequester(focus)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || menuOpen || textFor != null) return@onPreviewKeyEvent false
                val step = 0.012f
                when (e.key) {
                    Key.DirectionLeft -> { update(selected) { it.copy(x = (it.x - step).coerceIn(0f, 1f)) }; true }
                    Key.DirectionRight -> { update(selected) { it.copy(x = (it.x + step).coerceIn(0f, 1f)) }; true }
                    Key.DirectionUp -> { update(selected) { it.copy(y = (it.y - step).coerceIn(0f, 1f)) }; true }
                    Key.DirectionDown -> { update(selected) { it.copy(y = (it.y + step).coerceIn(0f, 1f)) }; true }
                    Key.ButtonL1 -> { cycle(-1); true }
                    Key.ButtonR1 -> { cycle(1); true }
                    Key.ButtonY -> { update(selected) { it.copy(scale = (it.scale * 1.1f).coerceAtMost(4f)) }; true }
                    Key.ButtonX -> { update(selected) { it.copy(scale = (it.scale / 1.1f).coerceAtLeast(0.25f)) }; true }
                    Key.ButtonStart, Key.Menu, Key.ButtonA, Key.DirectionCenter, Key.Enter -> { menuOpen = true; true }
                    else -> false
                }
            }
            .focusable()
    ) {
        LockBackground(lock)
        LockStage(
            lock, data.settings.use24h, recent, selected,
            onItemTap = { selected = it },
            onDrag = { id, dx, dy -> update(id) { it.copy(x = (it.x + dx).coerceIn(0f, 1f), y = (it.y + dy).coerceIn(0f, 1f)) } },
        )
        // help and touch buttons along the bottom
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 26.u), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "D-pad move  ·  L1 / R1 pick item  ·  Y bigger  ·  X smaller  ·  A or Options: menu  ·  Back: save",
                style = shadowed(psStyle(22, color = Color.White)),
            )
            Spacer(Modifier.height(12.u))
            Row(horizontalArrangement = Arrangement.spacedBy(12.u)) {
                listOf(
                    "Menu" to { menuOpen = true },
                    "Bigger" to { update(selected) { it.copy(scale = (it.scale * 1.1f).coerceAtMost(4f)) } },
                    "Smaller" to { update(selected) { it.copy(scale = (it.scale / 1.1f).coerceAtLeast(0.25f)) } },
                    "Done" to { leave() },
                ).forEach { (label, action) ->
                    Box(
                        Modifier.clip(RoundedCornerShape(30.u)).background(Color.Black.copy(alpha = 0.55f))
                            .border(2.u, Color.White.copy(alpha = 0.3f), RoundedCornerShape(30.u))
                            .clickable { action() }.padding(horizontal = 26.u, vertical = 12.u)
                    ) { Text(label, style = psStyle(24, FontWeight.SemiBold, Color.White)) }
                }
            }
        }

        if (menuOpen) {
            val first = remember { FocusRequester() }
            RequestInitialFocus(first)
            BackHandler { menuOpen = false; refocus() }
            val sel = lock.items.find { it.id == selected }
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).pointerInput(Unit) { detectTapGestures { menuOpen = false; refocus() } })
            Column(
                Modifier.align(Alignment.Center).width(720.u).clip(RoundedCornerShape(28.u)).background(Color(0xFF1C1F27)).padding(28.u)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.u),
            ) {
                Text("Lock Screen", style = psStyle(36, FontWeight.Light, Color.White))
                fun close() { menuOpen = false; refocus() }
                val actions = buildList<Pair<String, () -> Unit>> {
                    add("Add Clock" to { add("CLOCK"); close() })
                    add("Add Date" to { add("DATE"); close() })
                    add("Add Battery" to { add("BATTERY"); close() })
                    add("Add Text…" to { textValue = ""; textFor = "new"; menuOpen = false })
                    add("Add Picture…" to { menuOpen = false; imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
                    add("Add Last Played Game" to { add("RECENT"); close() })
                    if (sel != null) {
                        add("Change Colour" to {
                            val i = LockColors.indexOf(sel.color)
                            update(sel.id) { it.copy(color = LockColors[(i + 1) % LockColors.size]) }
                        })
                        if (sel.type != "IMAGE") add("Change Font…" to { menuOpen = false; fontPicker.launch(arrayOf("*/*")) })
                        if (sel.font != null) add("Use the Normal Font" to { dropFont(sel.font, sel.id); update(sel.id) { it.copy(font = null) } })
                        if (sel.type == "TEXT") add("Change Text…" to { textValue = sel.text; textFor = sel.id; menuOpen = false })
                        add("Delete This Item" to {
                            if (sel.type == "IMAGE") ImageStore.delete(sel.path)
                            dropFont(sel.font, sel.id)
                            lock = lock.copy(items = lock.items.filterNot { it.id == sel.id })
                            selected = lock.items.firstOrNull()?.id
                            close()
                        })
                    }
                    add("Background Picture or Video…" to { menuOpen = false; bgPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) })
                    if (lock.background != null) add("Use the UI's Background" to { ImageStore.delete(lock.background); lock = lock.copy(background = null); close() })
                    add("Save and Close" to { menuOpen = false; leave() })
                }
                actions.forEachIndexed { i, (label, action) ->
                    PsPillButton(label, action, if (i == 0) Modifier.focusRequester(first) else Modifier, width = 664, height = 70, textSize = 26)
                }
            }
        }

        textFor?.let { target ->
            PsDialog(
                title = if (target == "new") "Add Text" else "Change Text",
                message = null,
                confirmLabel = "OK",
                onConfirm = {
                    if (target == "new") add("TEXT", text = textValue.trim()) else update(target) { it.copy(text = textValue.trim()) }
                    textFor = null; refocus()
                },
                onDismiss = { textFor = null; refocus() },
                extra = {
                    PsTextField(value = textValue, onValueChange = { textValue = it }, placeholder = "Type something", maxLength = 60, modifier = Modifier.fillMaxWidth(), autoOpen = true)
                },
            )
        }
    }
}
