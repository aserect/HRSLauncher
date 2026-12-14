package com.hrslauncher.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hrslauncher.HrsApp
import com.hrslauncher.data.ApkInstaller
import com.hrslauncher.data.AutoOpen
import com.hrslauncher.data.AutoOpenService
import com.hrslauncher.data.ApkMeta
import com.hrslauncher.data.AppInfo
import com.hrslauncher.data.Category
import com.hrslauncher.data.GameEntry
import com.hrslauncher.data.Online
import com.hrslauncher.data.Shizuku
import com.hrslauncher.data.OnlineAccount
import com.hrslauncher.data.GameSession
import com.hrslauncher.data.InstallEvent
import com.hrslauncher.data.InstalledApps
import com.hrslauncher.data.LauncherData
import com.hrslauncher.data.LauncherSettings
import com.hrslauncher.data.Profile
import com.hrslauncher.data.SessionWatcherService
import com.hrslauncher.data.UpdateInfo
import com.hrslauncher.data.UpdateState
import com.hrslauncher.data.Updater
import com.hrslauncher.input.Gamepads
import com.hrslauncher.input.PadButton
import com.hrslauncher.input.PadFamily
import com.hrslauncher.ui.components.ArtCache
import com.hrslauncher.ui.components.ToastMessage
import com.hrslauncher.ui.components.OpenOverlays
import com.hrslauncher.ui.components.ScreenFocus
import com.hrslauncher.ui.components.UiSounds
import com.hrslauncher.ui.keyboard.KeyboardFlag
import com.hrslauncher.ui.theme.UiTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.hrslauncher.data.LibraryBackups
import com.hrslauncher.data.LibraryCopy
import com.hrslauncher.data.appCount

data class ReturnSetup(val game: GameEntry?)

sealed interface ApkState {
    data object Idle : ApkState
    data object Reading : ApkState
    data class Confirm(val meta: ApkMeta, val category: Category) : ApkState
    data class NeedsPermission(val meta: ApkMeta, val category: Category) : ApkState
    data class Installing(val meta: ApkMeta, val category: Category) : ApkState
    data class Failed(val message: String) : ApkState
}

/**
 * Who is signed in, kept for the life of the process, so a recreated activity (e.g. reopened by
 * the session watcher after a game) lands on that user's Home instead of the boot screen.
 */
private object SignedIn {
    var profileId: String? = null
}

class LauncherViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Context get() = getApplication()
    private val repo = (app as HrsApp).repository
    val data: StateFlow<LauncherData> = repo.data

    private var signedIn by mutableStateOf(SignedIn.profileId?.takeIf { id -> repo.data.value.profiles.any { it.id == id } })
    var activeProfileId: String?
        get() = signedIn
        private set(value) {
            signedIn = value
            SignedIn.profileId = value
        }

    // ---- Navigation ----
    val backStack = mutableStateListOf(if (signedIn != null) Screen.Home else Screen.Boot)
    val current: Screen get() = backStack.last()

    var homeTab by mutableStateOf(Category.GAME)

    /** Last focused row item per tab, so Home reopens where you left it. */
    val homeSelection = mutableMapOf<Category, String>()

    /** Last focused game in the Game / App Library, so returning there keeps your place. */
    val libraryFocus = mutableMapOf<Category, String>()

    /** Profile to focus when the profile screen opens next. */
    var profileFocusId: String? = null

    var controlCenterOpen by mutableStateOf(false)

    /** "Exit HRSLauncher?" confirmation (Settings and the Control Center). */
    var confirmExit by mutableStateOf(false)
    var canInstallPackages by mutableStateOf(false)
        private set
    var appsLoaded by mutableStateOf(false)
        private set
    private val _apps = MutableStateFlow<List<AppInfo>>(emptyList())
    val apps: StateFlow<List<AppInfo>> = _apps.asStateFlow()

    var apkState by mutableStateOf<ApkState>(ApkState.Idle)
        private set
    var toast by mutableStateOf<ToastMessage?>(null)
        private set

    // ---- Controllers ----

    /** Brand of the controller that sent the latest button press (null until one is used). */
    var detectedPad by mutableStateOf<PadFamily?>(null)
        private set
    var detectedPadName by mutableStateOf<String?>(null)
        private set

    /** While set, the next physical controller button is assigned to this logical button. */
    var remapTarget by mutableStateOf<Pair<PadFamily, PadButton>?>(null)
        private set

    /** Family whose icons and layout are in effect: the user's choice, else the detected controller. */
    fun padFamily(settings: LauncherSettings = data.value.settings): PadFamily =
        runCatching { PadFamily.valueOf(settings.controllerType) }.getOrNull() ?: detectedPad ?: PadFamily.PLAYSTATION

    fun padMapping(family: PadFamily = padFamily()): Map<PadButton, Int> = Gamepads.mapping(data.value.settings, family)

    /** Physical button -> logical button for a press from [device]. */
    fun resolvePad(device: InputDevice?, keyCode: Int): PadButton? {
        val forced = runCatching { PadFamily.valueOf(data.value.settings.controllerType) }.getOrNull()
        return Gamepads.resolve(padMapping(forced ?: Gamepads.detect(device)), keyCode)
    }

    fun onControllerInput(device: InputDevice?) {
        val family = Gamepads.detect(device)
        if (family != detectedPad) detectedPad = family
        val name = device?.name
        if (name != detectedPadName) detectedPadName = name
    }

    fun startRemap(family: PadFamily, button: PadButton) {
        remapTarget = family to button
    }

    fun cancelRemap() {
        remapTarget = null
    }

    fun completeRemap(keyCode: Int) {
        val (family, button) = remapTarget ?: return
        remapTarget = null
        if (keyCode == KeyEvent.KEYCODE_BUTTON_MODE) {
            showToast("That button is reserved for the Control Center.")
            return
        }
        val updated = Gamepads.assign(padMapping(family), button, keyCode)
        repo.updateSettings { s ->
            s.copy(buttonMaps = s.buttonMaps + (family.name to updated.mapKeys { it.key.name }))
        }
        showToast("${button.title} is now ${Gamepads.buttonName(family, keyCode)} on ${family.label} controllers.")
    }

    fun resetRemap(family: PadFamily) {
        repo.updateSettings { s -> s.copy(buttonMaps = s.buttonMaps - family.name) }
        showToast("${family.label} buttons reset to default.")
    }

    // ---- UI template ----

    fun template(settings: LauncherSettings = data.value.settings): UiTemplate = UiTemplate.of(settings.uiTemplate)

    fun setTemplate(template: UiTemplate) {
        repo.updateSettings { it.copy(uiTemplate = template.name) }
        homeSelection.clear()
        showToast("${template.title} applied.")
    }

    // ---- Return to HRSLauncher after playing ----

    var hasUsageAccess by mutableStateOf(false)
        private set
    var canReopen by mutableStateOf(false)
        private set

    /** Non-null while the "come back after playing" setup dialog is open (with the game waiting to start, if any). */
    var returnSetup by mutableStateOf<ReturnSetup?>(null)
        private set

    val returnReady: Boolean get() = hasUsageAccess && canReopen

    /**
     * Call before starting a game. Returns false when the one-time setup dialog was shown
     * instead; the dialog starts the game itself.
     */
    fun beginPlay(game: GameEntry): Boolean {
        refreshSystemState()
        val s = data.value.settings
        if (s.returnAfterPlaying && !returnReady && !s.returnPromptDone) {
            returnSetup = ReturnSetup(game)
            return false
        }
        return true
    }

    fun openReturnSetup() {
        refreshSystemState()
        returnSetup = ReturnSetup(null)
    }

    /** Closes the setup dialog; [playAfter] starts the game it was opened for. */
    fun closeReturnSetup(activity: Activity, playAfter: Boolean) {
        val pending = returnSetup?.game
        returnSetup = null
        repo.updateSettings { it.copy(returnPromptDone = true) }
        if (playAfter && pending != null) launch(activity, pending)
    }

    fun setReturnAfterPlaying(on: Boolean) = repo.updateSettings { it.copy(returnAfterPlaying = on) }

    // ---- Updates (GitHub releases) ----

    val updateState: StateFlow<UpdateState> = Updater.state

    /** "Update Available — Restart Now / Restart Later" for this downloaded version. */
    var updatePrompt by mutableStateOf<UpdateInfo?>(null)

    /** Versions already offered since HRSLauncher started: after Restart Later it isn't asked again until the next start. */
    private val offeredUpdates = mutableSetOf<Long>()

    /** "Restarting to update…" stays up until Android closes HRSLauncher, or the install stops. */
    var restartingForUpdate by mutableStateOf(false)
        private set

    init {
        viewModelScope.launch {
            var wasInstalling = false
            Updater.state.collect { s ->
                when (s) {
                    is UpdateState.Ready -> {
                        // Android wants a tap (its own "Update?" prompt is up) or the install was cancelled.
                        if (wasInstalling) restartingForUpdate = false
                        if (data.value.settings.autoUpdate) offerUpdate(s.info)
                    }
                    is UpdateState.Failed -> if (restartingForUpdate) {
                        restartingForUpdate = false
                        showToast(s.message)
                    }
                    else -> Unit
                }
                wasInstalling = s is UpdateState.Installing
            }
        }
    }

    private fun offerUpdate(info: UpdateInfo, again: Boolean = false) {
        if (!offeredUpdates.add(info.versionCode) && !again) return
        updatePrompt = info
    }

    fun checkForUpdates(manual: Boolean) {
        viewModelScope.launch {
            val info = Updater.checkAndDownload(ctx)
            if (!manual) return@launch
            when {
                info != null -> offerUpdate(info, again = true)
                Updater.state.value == UpdateState.UpToDate -> showToast("HRSLauncher is up to date.")
                else -> (Updater.state.value as? UpdateState.Failed)?.let { showToast(it.message) }
            }
        }
    }

    /** "Update available" notification tapped, or Software Update in Settings: ask now, even if it was put off. */
    fun showUpdatePrompt() {
        Updater.cancelNotification(ctx)
        when (val s = Updater.state.value) {
            is UpdateState.Ready -> offerUpdate(s.info, again = true)
            is UpdateState.Installing, is UpdateState.Downloading, UpdateState.Checking -> Unit
            // The process may have restarted since the download.
            else -> checkForUpdates(manual = true)
        }
    }

    /** Restart Now: install the downloaded update; HRSLauncher closes and opens again on the new version. */
    fun restartToUpdate() {
        updatePrompt = null
        Updater.cancelNotification(ctx)
        val s = Updater.state.value
        if (restartingForUpdate || s is UpdateState.Installing || s is UpdateState.Downloading || s == UpdateState.Checking) return
        restartingForUpdate = true
        viewModelScope.launch {
            // The process may have restarted since the download: use the verified copy, else fetch it.
            val info = (s as? UpdateState.Ready)?.info
                ?: withContext(Dispatchers.IO) { Updater.downloadedUpdate(ctx) }
                ?: Updater.checkAndDownload(ctx)
            val started = info != null && withContext(Dispatchers.IO) { Updater.install(ctx, info, reopen = true) }
            if (!started) {
                // A failure was shown by the state collector above.
                if (Updater.state.value == UpdateState.UpToDate) showToast("HRSLauncher is up to date.")
                restartingForUpdate = false
                return@launch
            }
            // Android normally closes HRSLauncher within seconds; don't leave the screen blocked if it doesn't.
            delay(30_000)
            restartingForUpdate = false
        }
    }

    /** Restart Later: it installs by itself the next time HRSLauncher isn't in use (with automatic updates on). */
    fun restartLater() {
        val info = updatePrompt ?: return
        updatePrompt = null
        Updater.defer(ctx, info)
        showToast(
            if (data.value.settings.autoUpdate) {
                "HRSLauncher ${info.versionName} will install the next time you're not using HRSLauncher."
            } else {
                "You can install HRSLauncher ${info.versionName} any time from Settings → Software Update."
            }
        )
    }

    fun setAutoUpdate(on: Boolean) = repo.updateSettings { it.copy(autoUpdate = on) }

    // ---- Library backups (see LibraryBackups) ----

    /** A saved copy with more in it than the current library: "Restore your library?" */
    var restoreOffer by mutableStateOf<LibraryCopy?>(null)
        private set

    /** A backup file the player picked, waiting for "Restore this backup?". */
    var pendingRestore by mutableStateOf<LauncherData?>(null)
        private set

    init {
        viewModelScope.launch {
            repo.recoveredFrom?.let {
                showToast("Your library couldn't be read, so it was brought back from the copy saved ${formatDay(it.savedAt)}.")
                return@launch
            }
            restoreOffer = withContext(Dispatchers.IO) { LibraryBackups.recoveryOffer(ctx, data.value) }
        }
    }

    private fun formatDay(ms: Long): String =
        java.text.SimpleDateFormat("MMM d 'at' h:mm a", java.util.Locale.getDefault()).format(java.util.Date(ms))

    fun restoreOfferText(copy: LibraryCopy): String =
        "HRSLauncher has a copy of your library saved ${formatDay(copy.savedAt)} with ${plural(copy.users, "user")} and " +
            "${plural(copy.apps, "app")}. Right now there ${if (data.value.appCount == 1) "is" else "are"} ${plural(data.value.appCount, "app")}."

    private fun plural(n: Int, word: String) = if (n == 1) "1 $word" else "$n ${word}s"

    fun acceptRestoreOffer() {
        val copy = restoreOffer ?: return
        restoreOffer = null
        applyRestore(LibraryBackups.relinkImages(ctx, copy.data))
    }

    fun declineRestoreOffer() {
        val copy = restoreOffer ?: return
        restoreOffer = null
        LibraryBackups.dismissOffer(ctx, copy)
    }

    /** Back Up Library: the backup file in Downloads (Android 10+). */
    fun backUpNow() {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { LibraryBackups.export(ctx, data.value) }
            showToast(if (ok) "Library saved to ${LibraryBackups.EXPORT_FOLDER}/${LibraryBackups.EXPORT_NAME}." else "Couldn't save the backup.")
        }
    }

    /** Back Up Library to a file the player picked (Android 8–9, which have no shared Downloads access). */
    fun backUpTo(uri: Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { LibraryBackups.exportTo(ctx, uri, data.value) }
            showToast(if (ok) "Library backed up." else "Couldn't save the backup.")
        }
    }

    /** Restore Backup: reads the file the player picked and asks before replacing anything. */
    fun onBackupPicked(uri: Uri) {
        viewModelScope.launch {
            val backup = withContext(Dispatchers.IO) { LibraryBackups.readBackup(ctx, uri) }
            when {
                backup == null -> showToast("That file isn't an HRSLauncher backup.")
                backup.profiles.isEmpty() -> showToast("That backup has no users in it.")
                else -> pendingRestore = backup
            }
        }
    }

    /** Restore Library in Settings: the copies kept on this device (newest first, duplicates left out). */
    suspend fun savedCopies(): List<LibraryCopy> = withContext(Dispatchers.IO) {
        LibraryBackups.copies(ctx).filter { it.apps > 0 }.distinctBy { it.data }.take(8)
    }

    fun copyLabel(copy: LibraryCopy): String = "${formatDay(copy.savedAt)}  ·  ${plural(copy.users, "user")}, ${plural(copy.apps, "app")}"

    fun chooseCopy(copy: LibraryCopy) {
        pendingRestore = LibraryBackups.relinkImages(ctx, copy.data)
    }

    fun pendingRestoreText(backup: LauncherData): String =
        "It has ${plural(backup.profiles.size, "user")} and ${plural(backup.appCount, "app")}." +
            if (data.value.profiles.isNotEmpty()) " It replaces the library on this device (a copy of that is kept)." else ""

    fun confirmPendingRestore() {
        val backup = pendingRestore ?: return
        pendingRestore = null
        applyRestore(backup)
    }

    fun cancelPendingRestore() {
        pendingRestore = null
    }

    private fun applyRestore(backup: LauncherData) {
        // stay signed in to HRS Online across a restore
        val account = data.value.settings.account
        repo.replaceAll(backup.copy(settings = backup.settings.copy(account = backup.settings.account ?: account)))
        activeProfileId = null
        switchedFrom = null
        homeSelection.clear()
        libraryFocus.clear()
        profileFocusId = backup.lastProfileId?.takeIf { id -> backup.profiles.any { it.id == id } } ?: backup.profiles.firstOrNull()?.id
        resetTo(Screen.Profiles)
        showToast("Library restored: ${plural(backup.profiles.size, "user")} and ${plural(backup.appCount, "app")}.")
    }

    /**
     * HRSLauncher left the screen. An update the player put off with Restart Later is installed a
     * few minutes later if it's still not in use then; leaving for a moment (Android settings, the
     * camera, App info, the screen turning off) must not close it out from under the user.
     */
    fun onBackground(changingConfigurations: Boolean) {
        if (changingConfigurations) return
        heartbeat?.cancel()
        callWatch?.cancel()
        val library = data.value
        viewModelScope.launch(Dispatchers.IO) { LibraryBackups.exportIfChanged(ctx, library) }
        val ready = (Updater.state.value as? UpdateState.Ready)?.info ?: return
        if (data.value.settings.autoUpdate && Updater.isDeferred(ctx, ready)) Updater.scheduleQuietInstall(ctx)
    }

    // ---- Open automatically ----

    fun autoOpen(settings: LauncherSettings = data.value.settings): AutoOpen = AutoOpen.of(settings.autoOpen)

    /** Shows the "allow Display over other apps" explanation for auto-open. */
    var autoOpenSetup by mutableStateOf(false)

    fun setAutoOpen(mode: AutoOpen) {
        repo.updateSettings { it.copy(autoOpen = mode.name) }
        refreshSystemState()
        if (mode != AutoOpen.OFF && !canReopen) autoOpenSetup = true
        syncAutoOpen()
    }

    /** Unlock mode needs its service running; the other modes only use it briefly at start-up. */
    private fun syncAutoOpen() {
        if (autoOpen().onUnlock && canReopen) {
            AutoOpenService.start(ctx, openNow = false)
        } else if (!autoOpen().onUnlock) {
            AutoOpenService.stop(ctx)
        }
    }

    /** The signed-in user, with each game showing the current UI's own art. */
    fun activeProfile(d: LauncherData = data.value): Profile? = rawProfile(d)?.let { p ->
        val t = d.settings.uiTemplate
        p.copy(games = p.games.map { it.resolvedFor(t) })
    }

    /** The signed-in user exactly as saved (Customize edits this). */
    fun rawProfile(d: LauncherData = data.value): Profile? = d.profiles.find { it.id == activeProfileId }

    /** Where the cursor was on each screen of the back stack, so Back returns to the element you left from. */
    private val screenFocus = mutableMapOf<Screen, Any>()

    fun focusMemoryFor(screen: Screen) = ScreenFocus(
        load = { screenFocus[screen] },
        // A screen animating out after Back is no longer in the stack: it mustn't leave a stale entry.
        save = { key -> if (key == null) screenFocus.remove(screen) else if (screen in backStack) screenFocus[screen] = key },
    )

    private fun forgetClosedScreens() {
        screenFocus.keys.retainAll(backStack.toSet())
    }

    fun navigate(screen: Screen) {
        controlCenterOpen = false
        // A double tap (or a tap on the screen that's animating out) mustn't stack the same screen twice.
        if (backStack.last() == screen) return
        backStack.add(screen)
    }

    fun back(): Boolean {
        if (backStack.size <= 1) return false
        backStack.removeAt(backStack.lastIndex)
        forgetClosedScreens()
        UiSounds.back()
        return true
    }

    fun replaceTop(screen: Screen) {
        backStack[backStack.lastIndex] = screen
        forgetClosedScreens()
    }

    fun resetTo(vararg screens: Screen) {
        controlCenterOpen = false
        backStack.clear()
        backStack.addAll(screens)
        // A fresh start: every screen opens on its first element again.
        screenFocus.clear()
    }

    /** Home button pressed while HRSLauncher is the device's home app: go back to the Home screen. */
    fun onHomeButton() {
        // like the PS button: the quick menu opens over wherever you are
        if (activeProfileId != null && current != Screen.Boot && current != Screen.Profiles && !OpenOverlays.any && !KeyboardFlag.open) controlCenterOpen = true
    }

    /** The game now selected on a home or library screen (null = something else is), for its jingle. */
    fun hoverGame(game: GameEntry?) {
        com.hrslauncher.data.Jingles.want(game?.jingle, game?.jingleVolume ?: 1f, game?.jingleStartMs ?: 0, game?.jingleEndMs ?: 0)
        com.hrslauncher.data.StickLight.hover(ctx, game?.stickColor)
    }

    // ---------- secret: Up Up Down Down Left Right Left Right B A in Settings unlocks the Ocarina passcode ----------
    private val secret = mutableListOf<String>()
    private val konami = listOf("U", "U", "D", "D", "L", "R", "L", "R", "*", "*")   // * = B or A, any layout

    /** Every first press (U/D/L/R for the D-pad, B, A, or "?" for anything else). True = swallow it. */
    fun secretInput(token: String): Boolean {
        if (current != Screen.Settings || OpenOverlays.any) { secret.clear(); return false }
        val t = if (token == "A" || token == "B") "*" else token
        secret.add(t)
        // keep only the longest tail that is still the start of the code
        val k = (secret.size downTo 1).firstOrNull { len -> secret.takeLast(len) == konami.take(len) } ?: 0
        while (secret.size > k) secret.removeAt(0)
        if (k == konami.size) {
            secret.clear()
            if (data.value.settings.ocarinaUnlocked) showToast("The Ocarina is already in Passcode.")
            else {
                updateSettings { it.copy(ocarinaUnlocked = true) }
                showToast("Secret found! Passcode now has an Ocarina option.")
            }
            com.hrslauncher.data.Ocarina.playSong(com.hrslauncher.data.Ocarina.SONGS[0].notes, gapMs = 220)
            return true
        }
        // the B that continues the code must not leave Settings
        return k >= konami.size - 2 && t == "*" && secret.size >= konami.size - 1
    }

    /** True when HRSLauncher is the device's home screen. */
    fun isHomeApp(): Boolean {
        val i = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME)
        return ctx.packageManager.resolveActivity(i, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == ctx.packageName
    }

    fun finishBoot() {
        UiSounds.start()
        // Unlocked after the screen turned off: straight back to the same user's Home.
        val back = relockProfile?.takeIf { id -> data.value.profiles.any { it.id == id } }
        relockProfile = null
        relocked = false
        if (back != null) {
            activeProfileId = back
            resetTo(Screen.Home)
            return
        }
        // With no users yet the welcome screen comes first: Add User, or Restore Backup after a reinstall.
        resetTo(Screen.Profiles)
    }

    /** Who was signed in when the screen turned off; unlocking takes them back to their Home. */
    private var relockProfile: String? = null

    /** True while the lock screen is showing because the screen turned off (skips the boot video). */
    var relocked by mutableStateOf(false)
        private set

    /**
     * The device's screen turned off: with a lock screen set up, HRSLauncher locks itself, so the
     * passcode is needed again (like a console waking from sleep).
     */
    fun lockNow() {
        if (!data.value.settings.lockScreen.active || current == Screen.Boot) return
        relockProfile = activeProfileId ?: relockProfile
        activeProfileId = null
        relocked = true
        confirmExit = false
        resetTo(Screen.Boot)
    }

    fun selectProfile(id: String) {
        UiSounds.start()
        switchedFrom = null
        activeProfileId = id
        repo.setLastProfile(id)
        homeTab = Category.GAME
        homeSelection.clear()
        resetTo(Screen.Home)
    }

    /** Who chose Switch User: Back on the user screen takes them back to their Home. */
    var switchedFrom by mutableStateOf<String?>(null)
        private set

    fun switchUser() {
        switchedFrom = activeProfileId
        profileFocusId = activeProfileId
        activeProfileId = null
        resetTo(Screen.Profiles)
    }

    /** Back on the user screen after Switch User (e.g. pressed by mistake): return to the user who was signed in. */
    fun cancelSwitchUser(): Boolean {
        val id = switchedFrom?.takeIf { id -> data.value.profiles.any { it.id == id } } ?: return false
        switchedFrom = null
        activeProfileId = id
        UiSounds.back()
        resetTo(Screen.Home)
        return true
    }

    fun logOut() {
        switchedFrom = null
        profileFocusId = activeProfileId
        activeProfileId = null
        resetTo(Screen.Boot)
    }

    /** "Exit HRSLauncher": sign out so the next launch starts at the user screen, then close. */
    fun exit(activity: Activity) {
        activeProfileId = null
        activity.finishAffinity()
    }

    fun goHome() {
        if (activeProfileId != null) resetTo(Screen.Home) else resetTo(Screen.Profiles)
    }

    /** Touch (the handle at the top, or pulling down from the top): opens the quick menu, never closes it. */
    fun openQuickMenuByTouch() {
        if (activeProfileId == null || current == Screen.Boot || current == Screen.Profiles ||
            controlCenterOpen || OpenOverlays.any || KeyboardFlag.open
        ) return
        UiSounds.select()
        controlCenterOpen = true
    }

    fun toggleControlCenter() {
        when {
            // "Press any button to start" includes the Home / Select button.
            current == Screen.Boot -> finishBoot()
            controlCenterOpen -> controlCenterOpen = false
            // Not over a menu, dialog or the keyboard: it would open underneath them.
            activeProfileId == null || OpenOverlays.any || KeyboardFlag.open -> Unit
            else -> controlCenterOpen = true
        }
    }

    fun onForeground() {
        // Back in HRSLauncher: the game session (if any) is over.
        SessionWatcherService.stop(ctx)
        repo.data.value.session?.let { session ->
            viewModelScope.launch {
                // How long the game was really on screen, from Android's usage history.
                val played = withContext(Dispatchers.IO) { GameSession.foregroundMs(ctx, session) }
                if (repo.data.value.session != session) return@launch
                val gameId = repo.finishSession(played) ?: return@launch
                val record = repo.data.value.activity.lastOrNull()?.takeIf { it.gameId == gameId && it.startedAt == session.startedAt }
                val game = repo.data.value.profiles.find { it.id == session.profileId }?.games?.find { it.id == gameId }
                onlineDo { acct ->
                    if (game != null) Online.recordPlay(acct, game, record?.ms ?: 0, session.startedAt)
                    Online.setPlaying(acct, null)
                }
                activeProfile()?.games?.find { it.id == gameId }?.let { homeSelection[it.category] = it.id }
            }
        }
        refreshSystemState()
        syncAutoOpen()
        startHeartbeat()
        Updater.consumeJustUpdated(ctx)?.let { showToast("HRSLauncher was updated to version $it.") }
        // An update downloaded before HRSLauncher was last closed is offered again right away;
        // and it looks for new ones now and then.
        if (data.value.settings.autoUpdate) {
            viewModelScope.launch {
                withContext(Dispatchers.IO) { Updater.restoreDownloaded(ctx) }
                if (!Updater.checkedRecently(ctx, 6 * 60 * 60 * 1000L)) checkForUpdates(manual = false)
            }
        }
        refreshApps()
        val s = apkState
        if (s is ApkState.NeedsPermission && canInstallPackages) confirmInstall()
    }

    fun refreshSystemState() {
        canInstallPackages = ctx.packageManager.canRequestPackageInstalls()
        hasUsageAccess = SessionWatcherService.hasUsageAccess(ctx)
        canReopen = SessionWatcherService.canReopen(ctx)
    }

    fun refreshApps() {
        viewModelScope.launch {
            _apps.value = withContext(Dispatchers.IO) { InstalledApps.query(ctx) }
            appsLoaded = true
        }
    }

    fun showToast(text: String) {
        toast = ToastMessage(text)
    }

    fun clearToast(id: Long) {
        if (toast?.id == id) toast = null
    }

    // ---- Settings ----

    fun updateSettings(transform: (LauncherSettings) -> LauncherSettings) = repo.updateSettings(transform)

    // ---- Profiles ----

    fun saveProfile(id: String?, name: String, avatarPath: String?, colorIndex: Int) {
        if (id == null) {
            profileFocusId = repo.createProfile(name, avatarPath, colorIndex)
        } else {
            repo.editProfile(id, name, avatarPath, colorIndex)
            profileFocusId = id
        }
        back()
    }

    fun deleteProfile(id: String) {
        repo.deleteProfile(id)
        if (activeProfileId == id) activeProfileId = null
    }

    // ---- Library ----

    fun addApps(apps: List<AppInfo>, category: Category): List<String> {
        val pid = activeProfileId ?: return emptyList()
        val ids = repo.addGames(pid, apps.map { it.packageName to it.label }, category)
        ids.firstOrNull()?.let { homeSelection[category] = it }
        return ids
    }

    /**
     * "Close Game". Android only lets the system really stop another app, so: with Shizuku (a free
     * helper app) running, HRSLauncher force-stops the game itself. Without it, the game's App Info
     * page opens so you can press Force stop.
     */
    fun closeGame(game: GameEntry, activity: Activity? = null) {
        // if HRSLauncher was timing it, that play session ends now
        if (data.value.session?.gameId == game.id) onForeground()
        val pkg = game.packageName
        when (Shizuku.state()) {
            Shizuku.State.READY -> {
                viewModelScope.launch {
                    val ok = Shizuku.forceStop(pkg)
                    showToast(if (ok) "Closed ${game.name}." else "Couldn't close ${game.name}.")
                }
                return
            }
            Shizuku.State.NO_PERMISSION -> {
                Shizuku.ask()
                showToast("Allow HRSLauncher in Shizuku, then press Close Game again.")
                return
            }
            Shizuku.State.MISSING -> Unit
        }
        runCatching { ctx.getSystemService(android.app.ActivityManager::class.java).killBackgroundProcesses(pkg) }
        val a = activity
        if (a != null) {
            runCatching { a.startActivity(InstalledApps.detailsIntent(pkg)) }
            showToast("Press Force stop to close ${game.name}. (Install Shizuku to close games in one press.)")
        } else showToast("Closed ${game.name} if it was asleep. Install Shizuku to close games in one press.")
    }

    /** The game the quick menu offers to resume: the one being played, else the last one played. */
    fun quickGame(d: LauncherData = data.value): GameEntry? {
        val p = activeProfile(d) ?: return null
        val playing = d.session?.gameId?.let { id -> p.games.find { it.id == id } }
        return playing ?: p.games.filter { it.lastPlayedAt > 0 }.maxByOrNull { it.lastPlayedAt }
    }

    /** Goes back into a game that's still open (its app is brought to the front, not restarted). */
    fun resumeGame(activity: Activity, game: GameEntry) {
        val intent = InstalledApps.launchIntent(ctx, game.packageName)
        if (intent == null) { launch(activity, game); return }
        val pid = activeProfileId ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        repo.startSession(pid, game.id)
        onlineDo { Online.setPlaying(it, game) }
        if (data.value.settings.returnAfterPlaying && returnReady) SessionWatcherService.start(ctx, game.packageName, game.name, System.currentTimeMillis())
        try { activity.startActivity(intent) } catch (e: Exception) { repo.clearSession(); showToast("Couldn't open ${game.name}.") }
    }

    private var callWatch: kotlinx.coroutines.Job? = null

    // ---- HRS Online ----

    private var heartbeat: kotlinx.coroutines.Job? = null

    /** Runs [block] with the linked account in the background; problems (like no internet) are ignored. */
    private fun onlineDo(block: suspend (OnlineAccount) -> Unit) {
        val acct = data.value.settings.account ?: return
        viewModelScope.launch { runCatching { block(acct) } }
    }

    /** While HRSLauncher is open, tells friends you're online every 2 minutes. */
    private fun startHeartbeat() {
        heartbeat?.cancel()
        callWatch?.cancel()
        val linked = data.value.settings.account ?: return
        // calls and messages pop up as notifications while you're in a game
        com.hrslauncher.data.OnlineAlerts.start(linked)
        // a friend calling you shows up within a few seconds while HRSLauncher is open
        callWatch = viewModelScope.launch {
            while (true) {
                data.value.settings.account?.let { runCatching { com.hrslauncher.data.VoiceChat.checkIncoming(it) } }
                kotlinx.coroutines.delay(5_000)
            }
        }
        heartbeat = viewModelScope.launch {
            while (true) {
                data.value.settings.account?.let { acct -> runCatching { if (data.value.session == null) Online.setPlaying(acct, null) else Online.ping(acct) } }
                kotlinx.coroutines.delay(120_000)
            }
        }
    }

    /** Links this launcher to an HRS Online account, then uploads your games and hours. */
    fun linkAccount(acct: OnlineAccount) {
        updateSettings { it.copy(account = acct) }
        showToast("Linked to HRS Online as ${acct.username}.")
        syncOnline()
        startHeartbeat()
    }

    fun unlinkAccount() {
        data.value.settings.account?.let { acct -> viewModelScope.launch { runCatching { Online.setPlaying(acct, null) } } }
        heartbeat?.cancel()
        com.hrslauncher.data.OnlineAlerts.stop()
        Online.forget()
        updateSettings { it.copy(account = null) }
        showToast("HRS Online account unlinked.")
    }

    /** Uploads every user's games and hours, and takes back any "hidden" choices made on the website. */
    fun syncOnline() {
        val acct = data.value.settings.account ?: return
        val profile = rawProfile() ?: data.value.profiles.firstOrNull() ?: return
        viewModelScope.launch {
            runCatching {
                val hidden = Online.syncGames(acct, profile.games)
                profile.games.filter { (it.id in hidden) != it.hiddenOnline }.forEach { g ->
                    repo.updateGame(profile.id, g.copy(hiddenOnline = g.id in hidden))
                }
            }
            syncGameArt()
        }
    }

    /** Sends changed game icons and banners to HRS Online (the ones this UI shows), for friends' activity pages. */
    private fun syncGameArt() {
        val acct = data.value.settings.account ?: return
        val games = activeProfile(data.value)?.games ?: (rawProfile() ?: data.value.profiles.firstOrNull())?.games ?: return
        viewModelScope.launch { runCatching { com.hrslauncher.data.GameArtSync.sync(ctx, acct, games) } }
    }

    /** Sends a game's hidden/shown choice to HRS Online (after it was saved here). */
    fun pushHiddenOnline(game: GameEntry) = onlineDo { Online.setHidden(it, game, game.hiddenOnline) }

    /** Hides a game from friends (or shows it again). */
    fun setHiddenOnline(game: GameEntry, hidden: Boolean) {
        val pid = activeProfileId ?: return
        val raw = rawProfile()?.games?.find { it.id == game.id } ?: return
        repo.updateGame(pid, raw.copy(hiddenOnline = hidden))
        onlineDo { Online.setHidden(it, raw.copy(hiddenOnline = hidden), hidden) }
    }

    /** Emulators on this device that HRSLauncher can start games in. */
    fun installedEmulators(): List<com.hrslauncher.data.InstalledEmulator> = com.hrslauncher.data.Emulators.installed(ctx)

    /** Adds picked game files as games that open in [emu]. Returns the new ids. */
    fun addEmulatorGames(emu: com.hrslauncher.data.InstalledEmulator, uris: List<Uri>, category: Category): List<String> {
        val pid = activeProfileId ?: return emptyList()
        val now = System.currentTimeMillis()
        val entries = uris.mapIndexed { i, uri ->
            try {
                ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            } catch (e: Exception) {
                try { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e2: Exception) { }
            }
            val fileName = ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Game"
            GameEntry(
                id = java.util.UUID.randomUUID().toString(),
                packageName = emu.packageName,
                name = com.hrslauncher.data.Emulators.cleanName(fileName),
                category = category,
                addedAt = now - i,
                rom = com.hrslauncher.data.RomInfo(
                    emulator = emu.profile.id,
                    emulatorLabel = emu.profile.label,
                    activity = emu.activity,
                    uri = uri.toString(),
                    path = com.hrslauncher.data.Emulators.pathOf(uri),
                    fileName = fileName,
                    command = emu.profile.command,
                ),
            )
        }
        val ids = repo.addEntries(pid, entries)
        ids.firstOrNull()?.let { homeSelection[category] = it }
        return ids
    }

    fun updateGame(game: GameEntry) {
        val pid = activeProfileId ?: return
        // A copy with one UI's art swapped in must not overwrite the saved shared art.
        val toSave = if (game.resolvedFor != null) {
            val raw = rawProfile()?.games?.find { it.id == game.id } ?: return
            game.copy(iconPath = raw.iconPath, backgroundPath = raw.backgroundPath, titlePath = raw.titlePath, art = raw.art, resolvedFor = null)
        } else game
        repo.updateGame(pid, toSave)
        // new pictures in Customize: friends see them too
        if (data.value.settings.account != null) viewModelScope.launch { kotlinx.coroutines.delay(500); syncGameArt() }
    }

    fun removeGame(game: GameEntry) {
        val pid = activeProfileId ?: return
        repo.removeGame(pid, game.id)
        // gone from your HRS Online profile too
        onlineDo { Online.removeGame(it, game.id) }
        showToast("${game.name} was removed from your library.")
    }

    fun moveGame(game: GameEntry) {
        val to = if (game.category == Category.GAME) Category.MEDIA else Category.GAME
        updateGame(game.copy(category = to))
        showToast("${game.name} moved to ${if (to == Category.GAME) "Games" else "Media"}.")
    }

    /**
     * Starts the game in its own task. Back from it returns here; with "Return to HRSLauncher
     * after playing" set up, the session watcher also brings HRSLauncher back when the player
     * leaves the game any other way. [onForeground] records the play time.
     */
    fun launch(activity: Activity, game: GameEntry): Boolean {
        val pid = activeProfileId ?: return false
        val rom = game.rom
        val intent = if (rom != null) {
            try { ctx.packageManager.getPackageInfo(game.packageName, 0); com.hrslauncher.data.Emulators.intentFor(ctx, game.packageName, rom) } catch (e: Exception) { null }
        } else InstalledApps.launchIntent(ctx, game.packageName)
        if (intent == null) {
            showToast(if (rom != null) "${rom.emulatorLabel} isn't installed on this device." else "${game.name} isn't installed on this device.")
            return false
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val launchedAt = System.currentTimeMillis()
        repo.startSession(pid, game.id)
        onlineDo { Online.setPlaying(it, game) }
        refreshSystemState()
        if (data.value.settings.returnAfterPlaying && returnReady) {
            SessionWatcherService.start(ctx, game.packageName, game.name, launchedAt)
        }
        return try {
            activity.startActivity(intent)
            com.hrslauncher.data.Jingles.setForeground(false)   // quiet at once, don't wait for onStop
            true
        } catch (e: Exception) {
            repo.clearSession()
            SessionWatcherService.stop(ctx)
            showToast("Couldn't start ${game.name}.")
            false
        }
    }

    // ---- Browse APK ----

    fun onApkPicked(uri: Uri, category: Category) {
        // One APK at a time: a second pick would orphan the install that's running.
        if (apkState !is ApkState.Idle && apkState !is ApkState.Failed) return
        apkState = ApkState.Reading
        viewModelScope.launch {
            val meta = ApkInstaller.read(ctx, uri)
            apkState = when {
                meta == null -> ApkState.Failed("That file isn't a valid Android app (APK).")
                meta.packageName == ctx.packageName -> ApkState.Failed("That's the HRSLauncher APK itself.")
                InstalledApps.isInstalled(ctx, meta.packageName) -> {
                    addInstalled(meta.packageName, meta.label, category)
                    ApkState.Idle
                }
                else -> ApkState.Confirm(meta, category)
            }
        }
    }

    fun dismissApk() {
        apkState = ApkState.Idle
    }

    fun confirmInstall() {
        val (meta, category) = when (val s = apkState) {
            is ApkState.Confirm -> s.meta to s.category
            is ApkState.NeedsPermission -> s.meta to s.category
            else -> return
        }
        refreshSystemState()
        if (!canInstallPackages) {
            apkState = ApkState.NeedsPermission(meta, category)
            return
        }
        apkState = ApkState.Installing(meta, category)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { ApkInstaller.install(ctx, meta) }
            } catch (e: Exception) {
                apkState = ApkState.Failed("Install failed: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    fun openUnknownSourcesSettings(activity: Activity) {
        try {
            activity.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
            )
        } catch (e: Exception) {
            showToast("Couldn't open settings.")
        }
    }

    fun onInstallEvent(activity: Activity, event: InstallEvent) {
        val installing = apkState as? ApkState.Installing
        when (event) {
            is InstallEvent.NeedsUserAction -> try {
                activity.startActivity(event.intent)
            } catch (e: Exception) {
                apkState = ApkState.Failed("The system installer couldn't be opened.")
            }
            is InstallEvent.Success -> if (installing != null) {
                apkState = ApkState.Idle
                ArtCache.invalidate(installing.meta.packageName)
                refreshApps()
                addInstalled(installing.meta.packageName, installing.meta.label, installing.category)
            }
            InstallEvent.Canceled -> if (installing != null) {
                apkState = ApkState.Idle
                showToast("Install canceled.")
            }
            is InstallEvent.Failed -> if (installing != null) apkState = ApkState.Failed(event.message)
        }
    }

    /** Adds a freshly installed (or already installed) APK and opens its Customize page, like Steam's shortcut properties. */
    private fun addInstalled(packageName: String, label: String, category: Category) {
        val profile = rawProfile() ?: return
        if (profile.games.any { it.packageName == packageName && it.rom == null }) {
            showToast("$label is already in your library.")
            return
        }
        val id = repo.addGames(profile.id, listOf(packageName to label), category).firstOrNull() ?: return
        homeSelection[category] = id
        showToast("$label was added to your library.")
        if (current is Screen.AddGame) replaceTop(Screen.Customize(id)) else navigate(Screen.Customize(id))
    }
}
