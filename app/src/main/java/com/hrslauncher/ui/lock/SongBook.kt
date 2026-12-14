package com.hrslauncher.ui.lock

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hrslauncher.R
import com.hrslauncher.data.ImageStore
import com.hrslauncher.data.Ocarina
import com.hrslauncher.data.Ocarina.Note
import com.hrslauncher.ui.components.PsPillButton
import com.hrslauncher.ui.components.RequestInitialFocus
import com.hrslauncher.ui.components.UiSounds
import com.hrslauncher.ui.components.animateFocus
import com.hrslauncher.ui.components.focusRing
import com.hrslauncher.ui.components.focusSound
import com.hrslauncher.ui.components.psStyle
import com.hrslauncher.ui.theme.u
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val Parchment = Color(0xFFE8C9A0)
private val ParchmentDark = Color(0xFFD9B585)
private val Ink = Color(0xFF1A140E)
private val NoteYellow = Color(0xFFF2CE1C)
private val NoteBlue = Color(0xFF2B66D4)
val SongBookFont = FontFamily(Font(R.font.songbook_title, FontWeight.Bold))

@Composable
private fun bookStyle(size: Int, color: Color = Ink) = psStyle(size, FontWeight.Bold, color).copy(fontFamily = SongBookFont)

/** Which note a button plays (the UI's own key codes: Confirm = A, North = X, West = Y). */
fun ocarinaNoteFor(keyCode: Int): Note? = when (keyCode) {
    KeyEvent.KEYCODE_BUTTON_L1 -> Note.L
    KeyEvent.KEYCODE_BUTTON_R1 -> Note.R
    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> Note.A
    KeyEvent.KEYCODE_BUTTON_Y -> Note.X
    KeyEvent.KEYCODE_BUTTON_X -> Note.Y
    else -> null
}

fun parseOcarina(code: String): List<Note> = code.split(",").mapNotNull { k -> Note.entries.find { it.key == k } }

/** One note: a gold coin with its button letter (L is blue, like the old A note). */
@Composable
fun NoteCoin(note: Note, size: Dp, lit: Boolean = false) {
    val fill = if (note.blue) NoteBlue else NoteYellow
    Box(
        Modifier
            .size(size)
            .shadow(if (lit) 14.dp else 3.dp, CircleShape, ambientColor = fill, spotColor = fill)
            .clip(CircleShape)
            .background(Brush.radialGradient(listOf(Color.White.copy(alpha = if (lit) 0.9f else 0.45f), fill, fill.copy(alpha = 0.92f)), radius = size.value * 1.6f))
            .border(2.dp, Color.Black.copy(alpha = 0.55f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            note.label,
            style = psStyle((size.value * 0.5f).roundToInt().coerceAtLeast(10), FontWeight.Bold, if (note.blue) Color.White else Color(0xFF3A2A00)),
        )
    }
}

/**
 * Five staff lines with notes on them, like the Song Book. [lit] = index of the note playing right now.
 * [slots] spreads the notes out as if there were that many (so a short song doesn't stretch).
 */
@Composable
fun OcarinaStaff(
    notes: List<Note>,
    modifier: Modifier = Modifier,
    lineColor: Color = Ink,
    lit: Int = -1,
    slots: Int = 8,
    clef: Boolean = true,
    gap: Dp = 20.u,
) {
    BoxWithConstraints(modifier.height(gap * 8)) {
        val w = maxWidth
        val top = gap * 2                 // room above for the high notes
        val bottomLine = top + gap * 4
        val coin = gap * 1.35f
        val clefW = if (clef) gap * 3.2f else 0.dp
        Canvas(Modifier.fillMaxSize()) {
            for (i in 0..4) {
                val y = (top + gap * i).toPx()
                drawLine(lineColor, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), strokeWidth = 2.2f)
            }
        }
        if (clef) {
            Text(
                "𝄞",        // the treble clef sign
                style = TextStyle(color = lineColor, fontSize = (gap.value * 4.6f).sp),
                modifier = Modifier.offset(x = gap * 0.1f, y = top - gap * 1.6f),
            )
        }
        val spacing = (w - clefW - coin) / slots.coerceAtLeast(notes.size).coerceAtLeast(1)
        notes.forEachIndexed { i, n ->
            val y = bottomLine - gap / 2 * n.step - coin / 2
            val x = clefW + spacing * i + spacing / 2 - coin / 2 + coin / 2
            Box(Modifier.offset(x = x, y = y).graphicsLayer { val s = if (i == lit) 1.25f else 1f; scaleX = s; scaleY = s }) {
                NoteCoin(n, coin, lit = i == lit)
            }
        }
    }
}

/** A Song Book page entry: coloured eighth note, title and staff. Focusable; A picks it. */
@Composable
private fun SongCard(
    title: String,
    noteColor: Color,
    notes: List<Note>,
    selected: Boolean,
    lit: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val ring by animateFocus(focused)
    val shape = RoundedCornerShape(18.u)
    Box(
        modifier
            .focusRing(ring, shape, 3.u, 10.u)
            .clip(shape)
            .background(if (focused) ParchmentDark else if (selected) ParchmentDark.copy(alpha = 0.6f) else Color.Transparent)
            .focusSound()
            .clickable(interactionSource = src, indication = null) { UiSounds.select(); onClick() }
            .padding(horizontal = 18.u, vertical = 10.u)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "♪",
                style = TextStyle(color = noteColor, fontSize = 64.sp),
                modifier = Modifier.width(70.u).graphicsLayer { shadowElevation = 4f },
            )
            Column(Modifier.weight(1f)) {
                Text(
                    title + if (selected) "  ✓" else "",
                    style = bookStyle(30),
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth(),
                )
                OcarinaStaff(notes, Modifier.fillMaxWidth(), lit = lit, slots = 8, gap = 13.u)
            }
        }
    }
}

/**
 * The Song Book: pick the song that unlocks HRSLauncher, write your own, and choose music that
 * plays after it's played right. [currentCode] = the song now set, if it's an Ocarina passcode.
 */
@Composable
fun SongBookScreen(
    afterSong: String?,
    onPick: (List<Note>) -> Unit,
    onOwnSong: () -> Unit,
    onAfterSong: (String?) -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var playing by remember { mutableStateOf<String?>(null) }
    var lit by remember { mutableIntStateOf(-1) }
    var busy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val ext = ctx.contentResolver.getType(uri)?.substringAfter('/')?.substringBefore(';')?.takeIf { it.length in 2..5 } ?: "m4a"
            val path = ImageStore.importFile(ctx, uri, "ocarina", ext, maxBytes = 60L * 1024 * 1024)
            onAfterSong(path)
        }
    }
    fun choose(song: Ocarina.Song) {
        if (busy) return
        busy = true; playing = song.name
        Ocarina.playSong(song.notes, onNote = { lit = it }) {
            lit = -1; playing = null; busy = false
            scope.launch { onPick(song.notes) }
        }
    }
    val first = remember { FocusRequester() }
    RequestInitialFocus(first)
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.radialGradient(listOf(Color(0xFFF0D6B0), Parchment, Color(0xFFCFAE7E)), radius = 2400f))
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 70.u, vertical = 40.u)
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text("Choose the song that unlocks HRSLauncher.", style = psStyle(24, FontWeight.Medium, Ink.copy(alpha = 0.75f)))
                    Text("Play its notes on the lock screen: L, R, A, Y and X.", style = psStyle(22, color = Ink.copy(alpha = 0.6f)))
                }
                Text("Song Book", style = bookStyle(84))
            }
            Spacer(Modifier.height(20.u))
            Row(horizontalArrangement = Arrangement.spacedBy(60.u)) {
                // your own song, like the scarecrow's: an empty staff you fill in
                SongCard("Your Own Song", Color(0xFF8B5A2B), emptyList(), false, -1, Modifier.weight(1f).focusRequester(first)) { onOwnSong() }
                Column(Modifier.weight(1f).padding(top = 8.u)) {
                    Text("Song After Unlocking", style = bookStyle(30), textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth())
                    Text(
                        if (afterSong != null) "Your music plays once you play the right song." else "Plays your own music once you play the right song.",
                        style = psStyle(20, color = Ink.copy(alpha = 0.65f)), textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.u))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        PsPillButton(if (afterSong != null) "Change Music" else "Import Music", { picker.launch(arrayOf("audio/*", "video/*", "application/ogg")) }, width = 280, height = 66, textSize = 24)
                        if (afterSong != null) {
                            Spacer(Modifier.width(14.u))
                            PsPillButton("No Music", { onAfterSong(null) }, width = 220, height = 66, textSize = 24)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.u))
            val left = Ocarina.SONGS.take(6)
            val right = Ocarina.SONGS.drop(6)
            left.indices.forEach { i ->
                Row(horizontalArrangement = Arrangement.spacedBy(60.u)) {
                    listOf(left[i], right[i]).forEach { song ->
                        SongCard(song.name, Color(song.color), song.notes, false, if (playing == song.name) lit else -1, Modifier.weight(1f)) { choose(song) }
                    }
                }
            }
            Spacer(Modifier.height(20.u))
            Text("Back to cancel", style = psStyle(20, color = Ink.copy(alpha = 0.5f)))
        }
    }
}

/**
 * Play the Ocarina passcode: each button plays its note and lands on the staff. [length] = how many
 * notes the song has when checking (checked as soon as it's complete); null while writing your own song.
 */
@Composable
fun OcarinaEntry(
    title: String,
    hint: String,
    length: Int?,
    wrong: Int,
    onEntered: (String) -> Unit,
    onCancel: () -> Unit,
) {
    BackHandler(onBack = onCancel)
    val entered = remember(title) { mutableStateListOf<Note>() }
    var lit by remember { mutableIntStateOf(-1) }
    val shake = remember { Animatable(0f) }
    LaunchedEffect(wrong) {
        if (wrong > 0) {
            delay(250)
            entered.clear()
            shake.snapTo(1f)
            shake.animateTo(0f, spring(dampingRatio = 0.2f, stiffness = 900f))
        }
    }
    LaunchedEffect(lit) { if (lit >= 0) { delay(260); lit = -1 } }
    val setup = length == null
    fun submit() {
        if (setup && entered.size < Ocarina.MIN) return
        onEntered(Ocarina.code(entered))
        if (setup) entered.clear()
    }
    fun add(n: Note) {
        Ocarina.play(n)
        if (entered.size >= (length ?: Ocarina.MAX)) return
        entered.add(n)
        lit = entered.lastIndex
        if (length != null && entered.size == length) submit()
    }
    val catcher = remember { FocusRequester() }
    RequestInitialFocus(catcher)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .focusRequester(catcher)
            .onPreviewKeyEvent { e ->
                val code = e.nativeKeyEvent.keyCode
                val note = ocarinaNoteFor(code)
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent note != null || code == KeyEvent.KEYCODE_BUTTON_START
                if (e.nativeKeyEvent.repeatCount > 0) return@onPreviewKeyEvent true
                when {
                    setup && code == KeyEvent.KEYCODE_BUTTON_START -> { submit(); true }
                    note != null -> { add(note); true }
                    else -> true      // the D-pad does nothing here
                }
            }
            .focusable(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 1300.u)
                .fillMaxWidth(0.82f)
                .shadow(24.dp, RoundedCornerShape(28.u))
                .clip(RoundedCornerShape(28.u))
                .background(Brush.verticalGradient(listOf(Color(0xFFF0D6B0), Parchment)))
                .padding(horizontal = 50.u, vertical = 34.u),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, style = bookStyle(52))
            Spacer(Modifier.height(4.u))
            Text(hint, style = psStyle(22, color = Ink.copy(alpha = 0.7f)), textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.u))
            OcarinaStaff(
                entered.toList(),
                Modifier.fillMaxWidth().offset { IntOffset((kotlin.math.sin(shake.value * 30f) * shake.value * 40f).roundToInt(), 0) },
                lit = lit,
                slots = maxOf(8, length ?: 8, entered.size),
                gap = 22.u,
            )
            Spacer(Modifier.height(10.u))
            // touch: tap the notes
            Row(horizontalArrangement = Arrangement.spacedBy(22.u), verticalAlignment = Alignment.CenterVertically) {
                Note.entries.forEach { n ->
                    Box(Modifier.clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { add(n) }) { NoteCoin(n, 64.u) }
                }
            }
            Spacer(Modifier.height(20.u))
            Row(horizontalArrangement = Arrangement.spacedBy(14.u)) {
                if (setup) {
                    PsPillButton("Start Over", { entered.clear() }, width = 240, height = 70, textSize = 24)
                    PsPillButton("Done", { submit() }, width = 240, height = 70, textSize = 24, strong = true)
                }
                PsPillButton("Cancel", onCancel, width = 240, height = 70, textSize = 24)
            }
        }
    }
}

/** Shown after the right song: the notes play back and light up, then your music (any button skips it). */
@Composable
fun OcarinaSolved(notes: List<Note>, afterSong: String?, onDone: () -> Unit) {
    var lit by remember { mutableIntStateOf(-1) }
    var music by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    val finish = { if (!finished) { finished = true; Ocarina.stopAfter(); onDone() } }
    LaunchedEffect(Unit) {
        delay(300)
        Ocarina.playSong(notes, gapMs = 260, onNote = { lit = it }) {
            lit = -1
            if (afterSong != null) { music = true; Ocarina.playAfter(afterSong) { finish() } } else finish()
        }
    }
    val catcher = remember { FocusRequester() }
    RequestInitialFocus(catcher)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .focusRequester(catcher)
            .onPreviewKeyEvent { e -> if (music && e.type == KeyEventType.KeyDown) finish(); true }
            .focusable()
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { if (music) finish() },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 1300.u)
                .fillMaxWidth(0.82f)
                .shadow(24.dp, RoundedCornerShape(28.u))
                .clip(RoundedCornerShape(28.u))
                .background(Brush.verticalGradient(listOf(Color(0xFFF0D6B0), Parchment)))
                .padding(horizontal = 50.u, vertical = 34.u),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val name = Ocarina.SONGS.find { it.notes == notes }?.name
            Text(name ?: "Your Song", style = bookStyle(52))
            Spacer(Modifier.height(10.u))
            OcarinaStaff(notes, Modifier.fillMaxWidth(), lit = lit, slots = maxOf(8, notes.size), gap = 22.u)
            Spacer(Modifier.height(10.u))
            Text(if (music) "Press any button to skip" else "You played the song!", style = psStyle(24, FontWeight.Medium, Ink.copy(alpha = 0.7f)))
        }
    }
}
