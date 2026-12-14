package com.hrslauncher.ui.settings

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.VerticalSplit
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import com.hrslauncher.data.ApkInstaller
import com.hrslauncher.data.ApkMeta
import com.hrslauncher.data.LauncherData
import com.hrslauncher.ui.LauncherViewModel
import com.hrslauncher.ui.components.BeamBackground
import com.hrslauncher.ui.components.RequestInitialFocus
import com.hrslauncher.ui.components.findActivity
import com.hrslauncher.ui.components.psStyle
import com.hrslauncher.ui.theme.Ps
import com.hrslauncher.ui.theme.u
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val GLOW = "com.stickglow.app"
private const val GLOW_MIN_VERSION = 2
private const val GLOW_LATEST = 3

private data class GlowState(val running: Boolean = false, val status: String = "", val split: Boolean = false, val vivid: Boolean = true, val brightness: Int = 24)

/**
 * Joystick Lights: Stick Glow built into HRSLauncher. The lights follow the colours on screen.
 * Android only lets apps made for an older Android change the Retroid's light settings, so a small
 * helper (Stick Glow) does the actual light changes; this page installs it if needed and runs it.
 */
@Composable
fun LightsScreen(vm: LauncherViewModel, data: LauncherData) {
    val ctx = LocalContext.current
    val activity = ctx.findActivity()
    val scope = rememberCoroutineScope()
    BackHandler { vm.back() }
    fun helperVersion(): Long = try {
        val pi = ctx.packageManager.getPackageInfo(GLOW, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
    } catch (e: Exception) { -1L }
    var version by remember { mutableStateOf(helperVersion()) }
    var glow by remember { mutableStateOf<GlowState?>(null) }

    // hear back from the helper, and ask it how the lights are every couple of seconds
    DisposableEffect(Unit) {
        val rx = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                glow = GlowState(
                    i.getBooleanExtra("running", false), i.getStringExtra("status") ?: "",
                    i.getBooleanExtra("split", false), i.getBooleanExtra("vivid", true), i.getIntExtra("brightness", 24),
                )
            }
        }
        val filter = IntentFilter("com.stickglow.app.STATUS")
        if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(rx, filter, Context.RECEIVER_EXPORTED) else ctx.registerReceiver(rx, filter)
        onDispose { runCatching { ctx.unregisterReceiver(rx) } }
    }
    LaunchedEffect(Unit) {
        while (true) {
            version = helperVersion()
            if (version >= GLOW_MIN_VERSION) ctx.sendBroadcast(Intent("com.stickglow.app.PING").setClassName(GLOW, "$GLOW.Remote\$Ping"))
            delay(1500)
        }
    }

    fun command(vararg extras: Pair<String, Any>) {
        // Start needs Android's screen-capture OK, so it opens the helper's (invisible) screen;
        // everything else is a quiet message that doesn't open anything.
        val start = extras.any { it.first == "cmd" && it.second == "start" }
        val i = if (start) Intent().setClassName(GLOW, "$GLOW.Remote\$Command").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        else Intent("com.stickglow.app.PING").setClassName(GLOW, "$GLOW.Remote\$Ping")
        extras.forEach { (k, v) ->
            when (v) {
                is Boolean -> i.putExtra(k, v)
                is Int -> i.putExtra(k, v)
                else -> i.putExtra(k, v.toString())
            }
        }
        try { if (start) activity.startActivity(i) else ctx.sendBroadcast(i) } catch (e: Exception) { vm.showToast("Couldn't reach the light helper.") }
    }

    fun installHelper() {
        vm.refreshSystemState()
        if (!vm.canInstallPackages) {
            vm.showToast("Allow HRSLauncher to install apps, then press Install again.")
            vm.openUnknownSourcesSettings(activity)
            return
        }
        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    File(ctx.cacheDir, "stickglow.apk").also { f -> ctx.assets.open("stickglow.apk").use { a -> f.outputStream().use { a.copyTo(it) } } }
                }
                withContext(Dispatchers.IO) { ApkInstaller.install(ctx, ApkMeta(GLOW, "Stick Glow", "1.2", file)) }
                vm.showToast("Installing the light helper…")
            } catch (e: Exception) {
                vm.showToast("Couldn't install it: ${e.message}")
            }
        }
    }

    val first = remember { FocusRequester() }
    RequestInitialFocus(first)
    Box(Modifier.fillMaxSize()) {
        BeamBackground(particles = false)
        Text("Joystick Lights", style = psStyle(40, FontWeight.Light), modifier = Modifier.padding(start = 86.u, top = 78.u))
        Column(
            Modifier.align(Alignment.TopCenter).padding(top = 180.u, bottom = 120.u).widthIn(max = 1334.u).fillMaxWidth().verticalScroll(rememberScrollState())
        ) {
            Text(
                "The joystick lights change colour to match what's on the screen, with your own colours for certain apps. Made for the Retroid Pocket.",
                style = psStyle(24, color = Ps.TextDim),
                modifier = Modifier.padding(bottom = 20.u),
            )
            if (version < GLOW_MIN_VERSION) {
                SectionTitle("Set Up")
                Text(
                    "Android only lets apps made for older Android versions change the Retroid's light settings, so HRSLauncher uses a small helper app for that. " +
                        "It's built in: press Install once and HRSLauncher runs it for you from now on.",
                    style = psStyle(24, color = Ps.TextDim),
                    modifier = Modifier.padding(bottom = 16.u),
                )
                SettingsRow(Icons.Filled.Download, if (version < 0) "Install Light Helper" else "Update Light Helper", null, modifier = Modifier.focusRequester(first)) { installHelper() }
            } else {
                val g = glow
                SectionTitle("Lights")
                if (version < GLOW_LATEST) {
                    SettingsRow(Icons.Filled.Download, "Update Light Helper", null, subtitle = "Adds a light colour for each game (set it in Customize)") { installHelper() }
                }
                SettingsRow(
                    Icons.Filled.FlashOn,
                    "Follow the Screen",
                    when { g == null -> "…"; g.running -> "On"; else -> "Off" },
                    subtitle = if (g?.running == true) "Keeps working while you play" else "Android will ask to allow screen capture the first time",
                    modifier = Modifier.focusRequester(first),
                ) { command("cmd" to if (g?.running == true) "stop" else "start") }
                SettingsRow(Icons.Filled.VerticalSplit, "Two Colours", if (g?.split == true) "On" else "Off", subtitle = "Left stick follows the left half of the screen, right stick the right half") {
                    command("cmd" to "set", "split" to !(g?.split ?: false))
                }
                SettingsRow(Icons.Filled.Palette, "Vivid Colours", if (g?.vivid != false) "On" else "Off", subtitle = "Stronger, more saturated colours") {
                    command("cmd" to "set", "vivid" to !(g?.vivid ?: true))
                }
                val b = g?.brightness ?: 24
                SettingsRow(Icons.Filled.Add, "Brighter", "Brightness $b%") { command("cmd" to "set", "brightness" to (b + 10).coerceAtMost(100)) }
                SettingsRow(Icons.Filled.Remove, "Dimmer", "Brightness $b%") { command("cmd" to "set", "brightness" to (b - 10).coerceAtLeast(2)) }
                SectionTitle("More")
                SettingsRow(Icons.Filled.Apps, "Colours for Certain Apps…", null, subtitle = "Opens the light helper, where you pick a fixed colour per app") {
                    ctx.packageManager.getLaunchIntentForPackage(GLOW)?.let { activity.startActivity(it) }
                }
                if (g?.status?.isNotBlank() == true && g.status != "Running" && g.status != "Stopped") {
                    Text(g.status, style = psStyle(22, color = Ps.TextDim), modifier = Modifier.padding(top = 16.u))
                }
            }
        }
    }
}
