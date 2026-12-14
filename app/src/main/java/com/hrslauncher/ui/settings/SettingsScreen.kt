package com.hrslauncher.ui.settings

import kotlin.math.roundToInt
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Light
import androidx.compose.material.icons.filled.PhoneAndroid
import com.hrslauncher.data.ImageStore

import com.hrslauncher.ui.components.focusEdgeColor
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Update
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hrslauncher.BuildConfigCompat
import com.hrslauncher.data.AutoOpen
import com.hrslauncher.data.LauncherData
import com.hrslauncher.data.SessionWatcherService
import com.hrslauncher.data.UpdateState
import com.hrslauncher.data.Updater
import com.hrslauncher.input.PadButton
import com.hrslauncher.ui.LauncherViewModel
import com.hrslauncher.ui.Screen
import com.hrslauncher.ui.components.BeamBackground
import com.hrslauncher.ui.components.ControllerHints
import com.hrslauncher.ui.components.Hint
import com.hrslauncher.ui.components.PsDialog
import com.hrslauncher.ui.components.PsMenu
import com.hrslauncher.ui.components.PsMenuItem
import com.hrslauncher.ui.components.RequestInitialFocus
import com.hrslauncher.ui.components.UiSounds
import com.hrslauncher.ui.components.findActivity
import com.hrslauncher.ui.components.focusSound
import com.hrslauncher.ui.components.psStyle
import com.hrslauncher.ui.components.safeRequest
import com.hrslauncher.ui.theme.Ps
import com.hrslauncher.ui.theme.UiTemplate
import com.hrslauncher.ui.theme.u
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.CompositionLocalProvider
import com.hrslauncher.ui.components.LocalFocusMemory
import com.hrslauncher.ui.components.focusOnOpen
import com.hrslauncher.ui.components.rememberFocus
import com.hrslauncher.ui.components.rememberFocusMemory
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Restore
import com.hrslauncher.data.LibraryBackups
import com.hrslauncher.ui.components.rememberBackupAction
import com.hrslauncher.ui.components.rememberRestorePicker
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.FolderOpen
import com.hrslauncher.data.LibraryCopy

/** Figma settings page (141:6722): title top-left, centered list of icon rows. */
@Composable
fun SettingsScreen(vm: LauncherViewModel, data: LauncherData) {
    val activity = LocalContext.current.findActivity()
    val settings = data.settings
    val profile = vm.activeProfile(data)
    val backUp = rememberBackupAction(vm)
    val restore = rememberRestorePicker(vm)
    var restoreChoices by remember { mutableStateOf<List<LibraryCopy>?>(null) }
    var passMenu by remember { mutableStateOf(false) }
    var passSetup by remember { mutableStateOf<String?>(null) }
    val first = remember { FocusRequester() }
    // Back from Controller or Edit My Profile, and closing a menu, dialog or the Control Center,
    // hand focus back to the row that had it.
    val memory = rememberFocusMemory()
    memory.focusOnOpen(first)
    val template = vm.template(settings)
    val autoOpenFocus = remember { FocusRequester() }
    var autoOpenMenu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun backToAutoOpenRow() {
        scope.launch {
            delay(40)
            autoOpenFocus.safeRequest()
        }
    }

    // a custom picture or video background for the UI that's in use
    val bgPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val ext = ImageStore.extensionOf(activity, uri)
            val path = if (ImageStore.isVideo("x.$ext")) ImageStore.importFile(activity, uri, "uibg", ext) else ImageStore.importCover(activity, uri, "uibg")
            if (path == null) {
                vm.showToast("Couldn't use that file.")
            } else {
                ImageStore.delete(settings.backgrounds[template.name])
                vm.updateSettings { it.copy(backgrounds = it.backgrounds + (template.name to path)) }
                vm.showToast("Background set for the ${template.title}.")
            }
        }
    }

    val bootPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val ext = ImageStore.extensionOf(activity, uri)
            val path = if (ImageStore.isVideo("x.$ext")) ImageStore.importFile(activity, uri, "boot", ext) else null
            if (path == null) {
                vm.showToast("Pick a video for the boot animation.")
            } else {
                ImageStore.delete(settings.bootVideo)
                vm.updateSettings { it.copy(bootVideo = path) }
                vm.showToast("Boot animation set. It plays the next time HRSLauncher starts.")
            }
        }
    }

    fun open(intent: Intent) {
        try {
            activity.startActivity(intent)
        } catch (e: Exception) {
            vm.showToast("That setting isn't available on this device.")
        }
    }

    CompositionLocalProvider(LocalFocusMemory provides memory) { Box(Modifier.fillMaxSize()) {
        BeamBackground(particles = false)
        Text(
            "Settings",
            style = psStyle(40, FontWeight.Light),
            modifier = Modifier.padding(start = 86.u, top = 78.u),
        )
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 180.u, bottom = 120.u)
                .widthIn(max = 1334.u)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            SectionTitle("UI Template")
            UiTemplate.entries.forEachIndexed { i, t ->
                SettingsRow(
                    icon = null,
                    label = t.title,
                    value = null,
                    modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                    subtitle = t.blurb,
                    trailing = {
                        Icon(
                            if (t == template) Icons.Filled.RadioButtonChecked else Icons.Filled.RadioButtonUnchecked,
                            contentDescription = if (t == template) "Selected" else null,
                            tint = if (t == template) Ps.Accent else Ps.TextDim,
                            modifier = Modifier.size(40.u),
                        )
                    },
                ) {
                    if (t != template) vm.setTemplate(t)
                }
            }
            val customBg = settings.backgrounds[template.name]
            SettingsRow(
                Icons.Filled.Wallpaper,
                "Background for ${template.title}",
                when { customBg == null -> "Default"; ImageStore.isVideo(customBg) -> "Your video"; else -> "Your picture" },
                subtitle = "A picture, or a video that plays as a moving background. Each UI keeps its own",
            ) {
                bgPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            }
            if (customBg != null) {
                SettingsRow(Icons.Filled.Restore, "Use the Default Background", null) {
                    ImageStore.delete(customBg)
                    vm.updateSettings { it.copy(backgrounds = it.backgrounds - template.name) }
                }
            }
            SettingsRow(
                Icons.Filled.Movie,
                "Boot Animation",
                if (settings.bootVideo != null) "Your video" else "Default",
                subtitle = "Pick a video from your library to play when HRSLauncher starts. Any button skips it",
            ) {
                bootPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
            }
            if (settings.bootVideo != null) {
                SettingsRow(Icons.Filled.Restore, "Use the Default Boot Animation", null) {
                    ImageStore.delete(settings.bootVideo)
                    vm.updateSettings { it.copy(bootVideo = null) }
                }
            }
            SectionTitle("Lock Screen")
            SettingsRow(
                Icons.Filled.Lock,
                "Custom Lock Screen",
                if (settings.lockScreen.enabled) "On" else "Off",
                subtitle = "Shown when HRSLauncher opens: the time, plus widgets, pictures and text you place yourself",
            ) {
                vm.updateSettings { it.copy(lockScreen = it.lockScreen.copy(enabled = !it.lockScreen.enabled)) }
            }
            SettingsRow(
                Icons.Filled.Password,
                "Passcode",
                when (settings.lockScreen.passType) { "PIN" -> "Numpad code"; "COMBO" -> "Button combo"; "OCARINA" -> "Ocarina"; else -> "None" },
                subtitle = "Ask for a numpad code or a button combo when HRSLauncher starts",
            ) { passMenu = true }
            if (settings.ocarinaUnlocked) {
                SettingsRow(
                    Icons.Filled.MusicNote,
                    "Ocarina",
                    if (settings.lockScreen.passType == "OCARINA") "On" else "Off",
                    subtitle = "Open the Song Book: unlock HRSLauncher by playing a song",
                ) { passSetup = "OCARINA" }
            }
            SettingsRow(Icons.Filled.Edit, "Edit Lock Screen", null, subtitle = "Add a clock, date, battery, text, pictures or your last game, and move them around") {
                vm.navigate(Screen.LockEditor)
            }
            SectionTitle("General")
            val isHome = remember(vm.current) { vm.isHomeApp() }
            SettingsRow(
                Icons.Filled.Home,
                "Use as Home Screen",
                if (isHome) "On" else "Off",
                subtitle = if (isHome) "HRSLauncher is your home screen. To change it back, pick another Home app here"
                else "Make HRSLauncher the screen you see when you press Home, instead of Android's",
            ) {
                val roles = if (android.os.Build.VERSION.SDK_INT >= 29) activity.getSystemService(android.app.role.RoleManager::class.java) else null
                if (roles != null && !isHome && roles.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME)) {
                    open(roles.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME))
                } else {
                    open(Intent(Settings.ACTION_HOME_SETTINGS))
                }
            }
            SettingsRow(
                Icons.Filled.Public,
                "HRS Online",
                settings.account?.username ?: "Not linked",
                subtitle = "Friends, what they're playing, messages, community chats and your Activity Log",
            ) { vm.navigate(Screen.Online) }
            SettingsRow(Icons.Filled.Light, "Joystick Lights", null, subtitle = "Stick Glow: the stick lights follow the colours on screen") {
                vm.navigate(Screen.Lights)
            }
            SettingsRow(Icons.Filled.PhoneAndroid, "Android Settings", null, subtitle = "Opens the device's own settings (Wi-Fi, display, sound and more)") {
                open(Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            SettingsRow(Icons.Filled.People, "Switch User", "${data.profiles.size} ${if (data.profiles.size == 1) "user" else "users"}") {
                vm.switchUser()
            }
            if (profile != null) {
                SettingsRow(Icons.Filled.Person, "Edit My Profile", profile.name) {
                    vm.navigate(Screen.EditProfile(profile.id))
                }
            }
            SettingsRow(Icons.AutoMirrored.Filled.VolumeUp, "Navigation Sounds", if (settings.sounds) "On" else "Off") {
                vm.updateSettings { it.copy(sounds = !it.sounds) }
                UiSounds.enabled = !settings.sounds
            }
            SettingsRow(Icons.Filled.MusicNote, "Game Jingles", if (settings.jingles) "On" else "Off",
                subtitle = "A short sound when you land on a game, like the 3DS. Add one in a game's Customize") {
                vm.updateSettings { it.copy(jingles = !it.jingles) }
            }
            if (settings.jingles) {
                SettingsRow(Icons.Filled.MusicNote, "Jingle Volume", "${(settings.jingleVolume * 100).roundToInt()}%") {
                    // 25 → 50 → 75 → 100 → 150 → 200 → back to 25
                    val steps = listOf(0.25f, 0.5f, 0.75f, 1f, 1.5f, 2f)
                    vm.updateSettings { s -> s.copy(jingleVolume = steps.firstOrNull { it > s.jingleVolume + 0.01f } ?: steps.first()) }
                }
            }
            SettingsRow(Icons.Filled.Schedule, "24-Hour Clock", if (settings.use24h) "On" else "Off") {
                vm.updateSettings { it.copy(use24h = !it.use24h) }
            }
            SettingsRow(Icons.Filled.SportsEsports, "Controller", "${vm.padFamily(settings).label} · Button Assignments") {
                vm.navigate(Screen.Controller)
            }
            SettingsRow(
                Icons.Filled.Replay,
                "Return to HRSLauncher After Playing",
                when {
                    !settings.returnAfterPlaying -> "Off"
                    vm.returnReady -> "On"
                    else -> "On · needs permissions"
                },
                subtitle = "Closing a game you started here brings you back, like a PC game launcher",
            ) {
                when {
                    !settings.returnAfterPlaying -> {
                        vm.setReturnAfterPlaying(true)
                        if (!vm.returnReady) vm.openReturnSetup()
                    }
                    !vm.returnReady -> vm.openReturnSetup()
                    else -> vm.setReturnAfterPlaying(false)
                }
            }
            val autoOpen = vm.autoOpen(settings)
            SettingsRow(
                Icons.Filled.Bolt,
                "Open HRSLauncher Automatically",
                if (autoOpen != AutoOpen.OFF && !vm.canReopen) "${autoOpen.title} · needs permission" else autoOpen.title,
                subtitle = autoOpen.detail,
                modifier = Modifier.focusRequester(autoOpenFocus),
            ) {
                autoOpenMenu = true
            }
            val update by vm.updateState.collectAsStateWithLifecycle()
            val version = remember { Updater.installedVersionName(activity) }
            SettingsRow(
                Icons.Filled.SystemUpdate,
                "Software Update",
                when (val u = update) {
                    UpdateState.Checking -> "Checking…"
                    is UpdateState.Downloading -> "Downloading ${u.info.versionName}… ${(u.progress * 100).toInt()}%"
                    is UpdateState.Ready -> "Version ${u.info.versionName} ready · Restart to update"
                    is UpdateState.Installing -> "Installing ${u.info.versionName}…"
                    UpdateState.UpToDate -> "Version $version · Up to date"
                    is UpdateState.Failed -> "Version $version · Couldn't check"
                    UpdateState.Idle -> "Version $version · Check now"
                },
                subtitle = "Updates come from github.com/${Updater.REPO}",
            ) {
                when (val u = update) {
                    is UpdateState.Ready -> vm.showUpdatePrompt()
                    UpdateState.Checking, is UpdateState.Downloading, is UpdateState.Installing -> Unit
                    else -> vm.checkForUpdates(manual = true)
                }
            }
            SettingsRow(
                Icons.Filled.Update,
                "Automatic Updates",
                if (settings.autoUpdate) "On" else "Off",
                subtitle = "Downloads new versions and asks you to restart when one is ready",
            ) {
                vm.setAutoUpdate(!settings.autoUpdate)
            }
            SettingsRow(
                Icons.Filled.Backup,
                "Back Up Library",
                null,
                subtitle = "Users, apps and pictures, to ${LibraryBackups.EXPORT_FOLDER}. Also done before every update",
            ) {
                backUp()
            }
            SettingsRow(Icons.Filled.Restore, "Restore Library", null, subtitle = "From a copy kept on this device, or a backup file") {
                scope.launch { restoreChoices = vm.savedCopies() }
            }
            SettingsRow(
                Icons.Filled.Security,
                "Install Apps from APK Files",
                if (vm.canInstallPackages) "Allowed" else "Not allowed",
            ) {
                open(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}")))
            }
            SettingsRow(Icons.Filled.Settings, "Android Settings", null) {
                open(Intent(Settings.ACTION_SETTINGS))
            }
            SettingsRow(Icons.Filled.Info, "About HRSLauncher", "Version ${BuildConfigCompat.versionName(activity)}") {
                vm.showToast("HRSLauncher — a console-style game launcher for Android.")
            }
            SettingsRow(Icons.Filled.PowerSettingsNew, "Exit HRSLauncher", null, divider = false) {
                vm.confirmExit = true
            }
        }
        ControllerHints(
            listOf(Hint(PadButton.CONFIRM, "Select"), Hint(PadButton.BACK, "Back") { vm.back() }),
            Modifier.align(Alignment.BottomEnd).padding(end = 69.u, bottom = 40.u),
        )

        if (passMenu) {
            PsMenu(
                title = "Passcode",
                items = buildList {
                    add(PsMenuItem("Numpad Code", Icons.Filled.Dialpad) { passMenu = false; passSetup = "PIN" })
                    add(PsMenuItem("Button Combo", Icons.Filled.SportsEsports) { passMenu = false; passSetup = "COMBO" })
                    if (settings.ocarinaUnlocked) add(PsMenuItem("Ocarina", Icons.Filled.MusicNote) { passMenu = false; passSetup = "OCARINA" })
                    if (settings.lockScreen.hasPasscode) add(PsMenuItem("No Passcode", Icons.Filled.LockOpen) { passMenu = false; passSetup = "NONE" })
                },
                onDismiss = { passMenu = false },
                alignment = Alignment.Center,
                width = 640,
            )
        }
        passSetup?.let { type ->
            com.hrslauncher.ui.lock.PasscodeSetup(
                current = settings.lockScreen,
                newType = type,
                onSave = { lock -> vm.updateSettings { it.copy(lockScreen = lock) } },
                onMessage = { vm.showToast(it) },
                onClose = { passSetup = null },
            )
        }
        restoreChoices?.let { copies ->
            PsMenu(
                title = if (copies.isEmpty()) "No copies on this device yet" else "Restore Library",
                items = copies.map { copy ->
                    PsMenuItem(vm.copyLabel(copy), Icons.Filled.History) {
                        restoreChoices = null
                        vm.chooseCopy(copy)
                    }
                } + PsMenuItem("From a Backup File…", Icons.Filled.FolderOpen) {
                    restoreChoices = null
                    restore()
                },
                onDismiss = { restoreChoices = null },
                alignment = Alignment.Center,
                width = 760,
            )
        }

        if (autoOpenMenu) {
            val current = vm.autoOpen(settings)
            PsMenu(
                title = "Open HRSLauncher Automatically",
                items = AutoOpen.entries.map { mode ->
                    PsMenuItem(
                        mode.title,
                        if (mode == current) Icons.Filled.RadioButtonChecked else Icons.Filled.RadioButtonUnchecked,
                    ) {
                        autoOpenMenu = false
                        vm.setAutoOpen(mode)
                        if (!vm.autoOpenSetup) backToAutoOpenRow()
                    }
                },
                onDismiss = {
                    autoOpenMenu = false
                    backToAutoOpenRow()
                },
                alignment = Alignment.Center,
                width = 560,
                initialIndex = current.ordinal,
            )
        }

        if (vm.autoOpenSetup) {
            // Closes by itself once the permission is on (statuses refresh when returning from Android Settings).
            LaunchedEffect(vm.canReopen) {
                if (vm.canReopen) {
                    vm.autoOpenSetup = false
                    vm.showToast("HRSLauncher will open by itself.")
                    backToAutoOpenRow()
                }
            }
            PsDialog(
                title = "Let HRSLauncher open by itself",
                message = "Android only lets an app open on its own when it may display over other apps. " +
                    "Turn on HRSLauncher on the next page, then come back.",
                confirmLabel = "Open Settings",
                onConfirm = {
                    try {
                        activity.startActivity(SessionWatcherService.overlayIntent(activity))
                    } catch (e: Exception) {
                        open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
                    }
                },
                onDismiss = {
                    vm.autoOpenSetup = false
                    backToAutoOpenRow()
                },
                dismissLabel = "Not Now",
            )
        }
    } }
}

@Composable
internal fun SettingsRow(
    icon: ImageVector?,
    label: String,
    value: String?,
    modifier: Modifier = Modifier,
    divider: Boolean = true,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val shape = RoundedCornerShape(6.u)
    val memory = LocalFocusMemory.current
    Column {
        Row(
            modifier
                .then(if (memory != null) Modifier.rememberFocus(memory, label) else Modifier)
                .fillMaxWidth()
                .heightIn(min = 96.u)
                .clip(shape)
                .background(if (focused) Ps.Text.copy(alpha = 0.08f) else Color.Transparent)
                .then(if (focused) Modifier.border(2.u, focusEdgeColor(), shape) else Modifier)
                .focusSound()
                .clickable(interactionSource = src, indication = null) {
                    UiSounds.select()
                    onClick()
                }
                .padding(horizontal = 26.u, vertical = 12.u),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = Ps.Text, modifier = Modifier.size(36.u))
                Spacer(Modifier.width(26.u))
            }
            Column(Modifier.weight(1f)) {
                Text(label, style = psStyle(26))
                if (subtitle != null) Text(subtitle, style = psStyle(19, color = Ps.TextDim))
            }
            if (value != null) Text(value, style = psStyle(24, color = Ps.TextDim))
            if (trailing != null) {
                Spacer(Modifier.width(18.u))
                trailing()
            }
        }
        if (divider) HorizontalDivider(color = Ps.Text.copy(alpha = 0.1f), thickness = 1.u)
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(
        text,
        style = psStyle(24, FontWeight.SemiBold, Ps.Accent),
        modifier = Modifier.padding(start = 26.u, top = 28.u, bottom = 8.u),
    )
}
