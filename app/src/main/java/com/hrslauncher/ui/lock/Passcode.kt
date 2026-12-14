package com.hrslauncher.ui.lock

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import com.hrslauncher.ui.components.PsPillButton
import com.hrslauncher.ui.components.RequestInitialFocus
import com.hrslauncher.ui.components.psStyle
import com.hrslauncher.ui.theme.u
import java.security.MessageDigest
import kotlin.math.roundToInt

/** What the lock screen asks for. */
fun passHint(type: String) = when (type) { "PIN" -> "Your numpad code"; "OCARINA" -> "Play your song with L, R, A, Y and X"; else -> "Your button combo" }

/** The saved form of a code: a SHA-256 of its type and value, so the code itself is never stored. */
fun passcodeHash(type: String, code: String): String =
    MessageDigest.getInstance("SHA-256").digest("hrs:$type:$code".toByteArray()).joinToString("") { "%02x".format(it) }

/** Buttons that can be part of a button combo, and how they're shown. Back and Control Center can't be used. */
private val ComboKeys = mapOf(
    KeyEvent.KEYCODE_DPAD_UP to "↑",
    KeyEvent.KEYCODE_DPAD_DOWN to "↓",
    KeyEvent.KEYCODE_DPAD_LEFT to "←",
    KeyEvent.KEYCODE_DPAD_RIGHT to "→",
    KeyEvent.KEYCODE_DPAD_CENTER to "A",
    KeyEvent.KEYCODE_BUTTON_X to "X",
    KeyEvent.KEYCODE_BUTTON_Y to "Y",
    KeyEvent.KEYCODE_BUTTON_L1 to "L1",
    KeyEvent.KEYCODE_BUTTON_R1 to "R1",
    KeyEvent.KEYCODE_BUTTON_L2 to "L2",
    KeyEvent.KEYCODE_BUTTON_R2 to "R2",
    KeyEvent.KEYCODE_BUTTON_THUMBL to "L3",
    KeyEvent.KEYCODE_BUTTON_THUMBR to "R3",
)

const val PIN_MIN = 4
const val PIN_MAX = 8
const val COMBO_MIN = 4
const val COMBO_MAX = 12

/**
 * Enter a numpad code ("PIN") or a button combo ("COMBO") on a dark full-screen panel.
 * [length] = how long the code is when checking (it's checked as soon as it's complete); null while
 * creating a new code (then OK, or Start for a combo, finishes it). [wrong] shakes the dots each time it goes up.
 */
@Composable
fun PasscodeEntry(
    type: String,
    title: String,
    hint: String,
    length: Int?,
    wrong: Int,
    onEntered: (String) -> Unit,
    onCancel: () -> Unit,
) {
    if (type == "OCARINA") {
        OcarinaEntry(title, hint, length, wrong, onEntered, onCancel)
        return
    }
    BackHandler(onBack = onCancel)
    val entered = remember(type, title) { mutableStateListOf<String>() }
    val shake = remember { Animatable(0f) }
    LaunchedEffect(wrong) {
        if (wrong > 0) {
            entered.clear()
            shake.snapTo(1f)
            shake.animateTo(0f, spring(dampingRatio = 0.2f, stiffness = 900f))
        }
    }
    val setup = length == null
    val min = if (type == "PIN") PIN_MIN else COMBO_MIN
    val max = if (type == "PIN") PIN_MAX else COMBO_MAX
    fun submit() {
        if (setup && entered.size < min) return
        val code = entered.joinToString(if (type == "PIN") "" else ",")
        onEntered(code)
        if (setup) entered.clear()
    }
    fun add(v: String) {
        if (entered.size >= max) return
        entered.add(v)
        if (length != null && entered.size == length) submit()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.82f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = psStyle(44, FontWeight.Light, Color.White))
            Spacer(Modifier.height(10.u))
            Text(hint, style = psStyle(24, color = Color.White.copy(alpha = 0.7f)), textAlign = TextAlign.Center)
            Spacer(Modifier.height(30.u))
            // dots (or, while creating a combo, the buttons pressed so far)
            Row(
                Modifier.height(60.u).offset { IntOffset((kotlin.math.sin(shake.value * 30f) * shake.value * 40f).roundToInt(), 0) },
                horizontalArrangement = Arrangement.spacedBy(16.u),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val slots = length ?: maxOf(entered.size, min)
                repeat(slots) { i ->
                    val filled = i < entered.size
                    if (setup && type == "COMBO" && filled) {
                        Text(entered[i], style = psStyle(34, FontWeight.Bold, Color.White))
                    } else {
                        Box(
                            Modifier.size(26.u).clip(CircleShape)
                                .background(if (filled) Color.White else Color.Transparent)
                                .border(3.u, Color.White.copy(alpha = 0.8f), CircleShape)
                        )
                    }
                }
            }
            Spacer(Modifier.height(36.u))
            if (type == "PIN") {
                val first = remember { FocusRequester() }
                RequestInitialFocus(first)
                val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("⌫", "0", if (setup) "OK" else "Cancel"))
                Column(verticalArrangement = Arrangement.spacedBy(14.u)) {
                    rows.forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(14.u)) {
                            row.forEach { k ->
                                PsPillButton(
                                    k,
                                    {
                                        when (k) {
                                            "⌫" -> if (entered.isNotEmpty()) entered.removeAt(entered.lastIndex)
                                            "OK" -> submit()
                                            "Cancel" -> onCancel()
                                            else -> add(k)
                                        }
                                    },
                                    if (k == "1") Modifier.focusRequester(first) else Modifier,
                                    width = 170, height = 96, textSize = 40, strong = k == "OK",
                                )
                            }
                        }
                    }
                }
            } else {
                // a button combo: every press counts (Back cancels)
                val catcher = remember { FocusRequester() }
                RequestInitialFocus(catcher)
                Box(
                    Modifier
                        .focusRequester(catcher)
                        .onPreviewKeyEvent { e ->
                            val code = e.nativeKeyEvent.keyCode
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent code in ComboKeys || code == KeyEvent.KEYCODE_BUTTON_START
                            if (e.nativeKeyEvent.repeatCount > 0) return@onPreviewKeyEvent true
                            when {
                                setup && code == KeyEvent.KEYCODE_BUTTON_START -> { submit(); true }
                                code in ComboKeys -> { add(ComboKeys.getValue(code)); true }
                                else -> false
                            }
                        }
                        .focusable()
                ) {
                    Text(
                        if (setup) "Press your buttons, then Start (Options) to finish" else "Press your button combo",
                        style = psStyle(26, color = Color.White.copy(alpha = 0.85f)),
                    )
                }
                Spacer(Modifier.height(30.u))
                Row(horizontalArrangement = Arrangement.spacedBy(14.u)) {
                    if (setup) {
                        PsPillButton("Start Over", { entered.clear() }, width = 260, height = 80, textSize = 28)
                        PsPillButton("Done", { submit() }, width = 260, height = 80, textSize = 28, strong = true)
                    }
                    PsPillButton("Cancel", onCancel, width = 260, height = 80, textSize = 28)
                }
            }
        }
    }
}

/**
 * Creates, changes or removes the lock screen passcode. Asks for the current one first (if there is
 * one), then the new one twice. [newType] "NONE" removes it. Calls [onSave] with the new settings.
 */
@Composable
fun PasscodeSetup(
    current: com.hrslauncher.data.LockScreen,
    newType: String,
    onSave: (com.hrslauncher.data.LockScreen) -> Unit,
    onMessage: (String) -> Unit,
    onClose: () -> Unit,
) {
    var verified by remember { mutableStateOf(!current.hasPasscode) }
    var first by remember { mutableStateOf<String?>(null) }
    var wrong by remember { mutableStateOf(0) }
    var ownSong by remember { mutableStateOf(false) }
    when {
        !verified -> PasscodeEntry(
            type = current.passType,
            title = "Enter Your Current Passcode",
            hint = passHint(current.passType),
            length = current.passLength,
            wrong = wrong,
            onEntered = { code ->
                if (passcodeHash(current.passType, code) == current.passHash) {
                    verified = true
                    if (newType == "NONE") {
                        onSave(current.copy(passType = "NONE", passHash = null, passLength = 0))
                        onMessage("Passcode removed.")
                        onClose()
                    }
                } else wrong++
            },
            onCancel = onClose,
        )
        newType == "NONE" -> LaunchedEffect(Unit) { onClose() }
        newType == "OCARINA" && !ownSong -> SongBookScreen(
            afterSong = current.ocarinaSong,
            onPick = { notes ->
                onSave(current.copy(passType = "OCARINA", passHash = passcodeHash("OCARINA", com.hrslauncher.data.Ocarina.code(notes)), passLength = notes.size))
                onMessage("Passcode set. Play it on the lock screen to get in.")
                onClose()
            },
            onOwnSong = { ownSong = true },
            onAfterSong = { path ->
                if (current.ocarinaSong != path) com.hrslauncher.data.ImageStore.delete(current.ocarinaSong)
                onSave(current.copy(ocarinaSong = path))
                onMessage(if (path != null) "Music added." else "Music removed.")
            },
            onClose = onClose,
        )
        first == null -> PasscodeEntry(
            type = newType,
            title = when (newType) { "PIN" -> "Choose a Numpad Code"; "OCARINA" -> "Write Your Own Song"; else -> "Choose a Button Combo" },
            hint = when (newType) {
                "PIN" -> "$PIN_MIN to $PIN_MAX digits, then OK"
                "OCARINA" -> "${com.hrslauncher.data.Ocarina.MIN} to ${com.hrslauncher.data.Ocarina.MAX} notes with L, R, A, Y and X, then Start (or Done)"
                else -> "$COMBO_MIN to $COMBO_MAX presses of the D-pad, face buttons or shoulder buttons"
            },
            length = null,
            wrong = wrong,
            onEntered = { first = it },
            onCancel = { if (ownSong) ownSong = false else onClose() },
        )
        else -> PasscodeEntry(
            type = newType,
            title = "Enter It Again",
            hint = "To make sure you remember it",
            length = null,
            wrong = wrong,
            onEntered = { again ->
                if (again == first) {
                    val n = if (newType == "PIN") again.length else again.split(",").size
                    if (newType == "OCARINA") com.hrslauncher.data.Ocarina.playSong(parseOcarina(again), gapMs = 240)
                    onSave(current.copy(passType = newType, passHash = passcodeHash(newType, again), passLength = n))
                    onMessage("Passcode set. You'll need it when HRSLauncher starts.")
                    onClose()
                } else {
                    first = null
                    wrong++
                    onMessage("They didn't match. Try again.")
                }
            },
            onCancel = onClose,
        )
    }
}
