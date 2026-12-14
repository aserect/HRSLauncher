@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.hrslauncher.ui.customize

import com.hrslauncher.ui.theme.LocalPalette
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MusicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.Title
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.foundation.horizontalScroll
import com.hrslauncher.data.ArtSet
import com.hrslauncher.ui.theme.UiTemplate
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.hrslauncher.data.Category
import com.hrslauncher.data.ImageStore
import com.hrslauncher.data.WebArt
import com.hrslauncher.data.InstalledApps
import com.hrslauncher.data.LauncherData
import com.hrslauncher.ui.LauncherViewModel
import com.hrslauncher.ui.Screen
import com.hrslauncher.ui.components.ArtImage
import com.hrslauncher.ui.components.GameBackdrop
import com.hrslauncher.ui.components.PsDialog
import com.hrslauncher.ui.components.PsPillButton
import com.hrslauncher.ui.components.PsSegment
import com.hrslauncher.ui.components.PsTextField
import com.hrslauncher.ui.components.RequestInitialFocus
import com.hrslauncher.ui.components.focusRing
import com.hrslauncher.ui.components.psStyle
import com.hrslauncher.ui.theme.Ps
import com.hrslauncher.ui.theme.u
import kotlinx.coroutines.launch
import androidx.compose.ui.focus.focusProperties

/**
 * Steam-style shortcut properties: rename, describe, Games/Media, and pictures. Pictures can be set
 * for every UI at once, or separately for one UI (a green icon on the Switch UI, a blue one on PS5).
 */
@Composable
fun CustomizeScreen(vm: LauncherViewModel, data: LauncherData, gameId: String) {
    // the saved game (not the copy with one UI's art swapped in)
    val profile = vm.rawProfile(data)
    val game = profile?.games?.find { it.id == gameId }
    if (game == null) {
        // Only leave if we're still on top (not while animating out after Remove).
        LaunchedEffect(Unit) { if (vm.current == Screen.Customize(gameId)) vm.back() }
        return
    }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val defaultName = remember(game.packageName) { InstalledApps.label(ctx, game.packageName) ?: game.name }
    var name by rememberSaveable { mutableStateOf(game.name) }
    var description by rememberSaveable { mutableStateOf(game.description) }
    var category by rememberSaveable { mutableStateOf(game.category) }
    // "" = the shared pictures used by every UI; otherwise a UiTemplate name.
    var target by rememberSaveable { mutableStateOf(vm.template(data.settings).name) }
    // all pictures, shared ("" key) and per UI, edited together and saved at once
    var sets by remember {
        mutableStateOf(game.art + ("" to ArtSet(game.iconPath, game.backgroundPath, game.titlePath)))
    }
    val cur = sets[target] ?: ArtSet()
    fun edit(change: (ArtSet) -> ArtSet) { sets = sets + (target to change(sets[target] ?: ArtSet())) }
    val iconPath = cur.icon ?: sets[""]?.icon
    val bgPath = cur.background ?: sets[""]?.background
    val titlePath = cur.title ?: sets[""]?.title
    val imported = remember { mutableStateListOf<String>() }
    // font for the game's name when it shows as text (no title picture)
    var titleFont by remember { mutableStateOf(game.titleFont) }
    var hiddenOnline by remember { mutableStateOf(game.hiddenOnline) }
    // music played while the game is selected on the home menu
    var jingle by remember { mutableStateOf(game.jingle) }
    var jingleVol by remember { mutableStateOf(game.jingleVolume) }
    var stickColor by remember { mutableStateOf(game.stickColor) }
    // how the Showcase 3D model sits: size, place, angle, spin
    var pose by remember { mutableStateOf(game.modelPose) }
    // trim: the part of the file that plays (end 0 = 8 seconds after the start)
    var jStart by remember { mutableStateOf(game.jingleStartMs) }
    var jEnd by remember { mutableStateOf(game.jingleEndMs) }
    var jDur by remember { mutableStateOf(0L) }
    LaunchedEffect(jingle) {
        jDur = 0
        val path = jingle ?: return@LaunchedEffect
        jDur = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val r = android.media.MediaMetadataRetriever()
            try { r.setDataSource(path); r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L }
            catch (e: Exception) { 0L } finally { r.release() }
        }
    }
    val jEndShown = if (jEnd > jStart) jEnd.coerceAtMost(if (jDur > 0) jDur else jEnd) else (jStart + 8_000).let { if (jDur > 0) it.coerceAtMost(jDur) else it }
    fun playTrimmed() {
        val j = jingle ?: return
        com.hrslauncher.data.Jingles.preview(null)
        com.hrslauncher.data.Jingles.preview(j, jingleVol, jStart, jEndShown)
    }
    val volSteps = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 2.5f, 3f)
    fun changeVolume(up: Boolean) {
        jingleVol = if (up) volSteps.firstOrNull { it > jingleVol + 0.01f } ?: volSteps.last()
        else volSteps.lastOrNull { it < jingleVol - 0.01f } ?: volSteps.first()
        // play it again at the new volume, so you hear the difference
        val playing = com.hrslauncher.data.Jingles.previewing ?: jingle
        com.hrslauncher.data.Jingles.preview(null)
        if (playing != null && playing == jingle) com.hrslauncher.data.Jingles.preview(playing, jingleVol, jStart, jEndShown)
        else if (playing != null) com.hrslauncher.data.Jingles.preview(playing, jingleVol)
    }
    fun stopPreview() = com.hrslauncher.data.Jingles.preview(null)
    DisposableEffect(Unit) { onDispose { com.hrslauncher.data.Jingles.preview(null) } }
    var confirmRemove by remember { mutableStateOf(false) }

    fun pick(kind: String, uri: Uri) {
        scope.launch {
            val path = when (kind) {
                "icon" -> ImageStore.importSquare(ctx, uri, 512, "icon")
                "bg" -> ImageStore.importCover(ctx, uri, "bg")
                "title" -> ImageStore.importFit(ctx, uri, 1600, 640, "title")
                "font" -> ImageStore.importFont(ctx, uri) ?: run { vm.showToast("Pick a .ttf or .otf font file."); return@launch }
                "jingle" -> {
                    val hasSound = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.hrslauncher.data.Jingles.hasAudio(ctx, uri) }
                    if (!hasSound) { vm.showToast("That file has no sound. Pick a song, sound or video with audio."); return@launch }
                    val ext = ImageStore.extensionOf(ctx, uri).ifBlank { "audio" }
                    ImageStore.importFile(ctx, uri, "jingle", ext, maxBytes = 200L * 1024 * 1024)
                        ?: run { vm.showToast("Couldn't use that file (it may be over 200 MB)."); return@launch }
                }
                else -> {
                    val ext = ImageStore.extensionOf(ctx, uri)
                    if (ext != "glb" && ext != "gltf") { vm.showToast("Pick a .glb 3D model file."); return@launch }
                    ImageStore.importFile(ctx, uri, "model", ext, maxBytes = 80L * 1024 * 1024)
                }
            }
            if (path == null) {
                vm.showToast(if (kind == "model") "Couldn't use that model (it may be over 80 MB)." else "Couldn't use that picture.")
                return@launch
            }
            imported += path
            if (kind == "font") { titleFont = path; return@launch }
            if (kind == "jingle") {
                jingle = path
                jStart = 0; jEnd = 0   // a new file starts untrimmed
                com.hrslauncher.data.Jingles.preview(path, jingleVol)
                return@launch
            }
            edit {
                when (kind) {
                    "icon" -> it.copy(icon = path)
                    "bg" -> it.copy(background = path)
                    "title" -> it.copy(title = path)
                    else -> it.copy(model = path)
                }
            }
        }
    }

    // ---------- pictures from the web (SteamGridDB), found by the game's name ----------
    var searchName by remember { mutableStateOf(game.name.ifBlank { defaultName }) }
    var matches by remember { mutableStateOf<List<WebArt.Match>?>(null) }
    var matchIdx by remember { mutableStateOf(0) }
    var webArt by remember { mutableStateOf<Map<WebArt.Kind, List<WebArt.Art>>>(emptyMap()) }
    var downloading by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(searchName) {
        matches = null
        matchIdx = 0
        matches = WebArt.search(searchName)
    }
    val match = matches?.getOrNull(matchIdx)
    LaunchedEffect(match?.id) {
        webArt = emptyMap()
        val m = match ?: return@LaunchedEffect
        WebArt.Kind.entries.forEach { k -> launch { val list = WebArt.art(m.id, k); webArt = webArt + (k to list) } }
    }
    val webActive = match != null

    fun useWeb(kind: WebArt.Kind, art: WebArt.Art) {
        if (downloading != null) return
        downloading = art.full
        scope.launch {
            val file = WebArt.download(ctx, art.full)
            val path = file?.let { f ->
                val uri = Uri.fromFile(f)
                when (kind) {
                    WebArt.Kind.ICON -> ImageStore.importSquare(ctx, uri, 512, "icon")
                    WebArt.Kind.BACKGROUND -> ImageStore.importCover(ctx, uri, "bg")
                    WebArt.Kind.TITLE -> ImageStore.importFit(ctx, uri, 1600, 640, "title")
                }
            }
            file?.delete()
            downloading = null
            if (path == null) {
                vm.showToast("Couldn't get that picture. Check your internet connection.")
                return@launch
            }
            imported += path
            edit {
                when (kind) {
                    WebArt.Kind.ICON -> it.copy(icon = path)
                    WebArt.Kind.BACKGROUND -> it.copy(background = path)
                    WebArt.Kind.TITLE -> it.copy(title = path)
                }
            }
        }
    }

    // ---------- jingles from the web: song clips (iTunes Store previews), found by name ----------
    var songQuery by remember { mutableStateOf(game.name.ifBlank { defaultName } + " soundtrack") }
    var songs by remember { mutableStateOf<List<WebArt.Song>?>(null) }
    var heard by remember { mutableStateOf<WebArt.Song?>(null) }
    var songDownloading by remember { mutableStateOf(false) }
    LaunchedEffect(songQuery) {
        songs = null
        kotlinx.coroutines.delay(700)   // wait until typing stops
        songs = WebArt.songs(songQuery)
    }

    fun hear(song: WebArt.Song) {
        heard = song
        com.hrslauncher.data.Jingles.preview(null)
        com.hrslauncher.data.Jingles.preview(song.preview, jingleVol)
    }

    fun useSong(song: WebArt.Song) {
        if (songDownloading) return
        songDownloading = true
        scope.launch {
            val file = WebArt.download(ctx, song.preview)
            val path = file?.let { ImageStore.importFile(ctx, Uri.fromFile(it), "jingle", "m4a", maxBytes = 20L * 1024 * 1024) }
            file?.delete()
            songDownloading = false
            if (path == null) {
                vm.showToast("Couldn't get that song. Check your internet connection.")
                return@launch
            }
            imported += path
            jingle = path
            jStart = 0; jEnd = 0
            vm.showToast("Jingle set: ${song.title}")
        }
    }

    // ---------- 3D models from the web (Sketchfab), for the Showcase UI ----------
    var modelQuery by remember { mutableStateOf(game.name.ifBlank { defaultName }) }
    var models by remember { mutableStateOf<List<WebArt.Model>?>(null) }
    var modelDownloading by remember { mutableStateOf<String?>(null) }
    val showModels = target == UiTemplate.SHOWCASE.name
    LaunchedEffect(modelQuery, showModels) {
        if (!showModels) return@LaunchedEffect
        models = null
        kotlinx.coroutines.delay(700)   // wait until typing stops
        models = WebArt.models(modelQuery)
    }

    fun useModel(m: WebArt.Model) {
        if (modelDownloading != null) return
        modelDownloading = m.uid
        scope.launch {
            val url = WebArt.modelFileUrl(m.uid)
            val file = url?.let { WebArt.download(ctx, it) }
            val path = file?.let { ImageStore.importFile(ctx, Uri.fromFile(it), "model", "glb", maxBytes = 80L * 1024 * 1024) }
            file?.delete()
            modelDownloading = null
            if (path == null) {
                vm.showToast("Couldn't get that model. Check your internet connection.")
                return@launch
            }
            imported += path
            edit { it.copy(model = path) }
            vm.showToast("3D model: ${m.name}, by ${m.author}" + if (m.license.isNotBlank()) " (${m.license})" else "")
        }
    }

    val iconPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) pick("icon", uri) }
    val bgPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) pick("bg", uri) }
    val titlePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) pick("title", uri) }
    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) pick("model", uri) }
    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) pick("font", uri) }
    val jinglePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) pick("jingle", uri) }
    val imagesOnly = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)

    fun cancel() {
        stopPreview()
        imported.forEach(ImageStore::delete)
        vm.back()
    }

    fun save() {
        stopPreview()
        val shared = sets[""] ?: ArtSet()
        val perUi = sets.filterKeys { it.isNotEmpty() }.filterValues { !it.isEmpty }
        val updated = game.copy(
            name = name.trim().ifBlank { defaultName },
            description = description.trim(),
            iconPath = shared.icon,
            backgroundPath = shared.background,
            titlePath = shared.title,
            art = perUi,
            titleFont = titleFont,
            jingle = jingle,
            jingleVolume = jingleVol,
            stickColor = stickColor,
            modelPose = pose,
            jingleStartMs = if (jingle != null) jStart else 0,
            jingleEndMs = if (jingle != null) jEnd else 0,
            hiddenOnline = hiddenOnline,
            category = category,
        )
        (imported.toSet() - updated.files).forEach(ImageStore::delete)
        vm.updateGame(updated)
        if (updated.hiddenOnline != game.hiddenOnline) vm.pushHiddenOnline(updated)
        vm.homeTab = category
        vm.homeSelection[category] = game.id
        vm.back()
    }

    BackHandler { cancel() }
    // Start on Save so the on-screen keyboard doesn't cover the page on arrival.
    val saveFocus = remember { FocusRequester() }
    RequestInitialFocus(saveFocus)
    val preview = game.copy(name = name.ifBlank { defaultName }, iconPath = iconPath, backgroundPath = bgPath, titlePath = titlePath)
    val forUi = target.isNotEmpty()
    val defaultLabel = if (forUi) "Use Shared" else "Use Default"

    Box(Modifier.fillMaxSize()) {
        // Live preview of the hero behind everything, dimmed.
        GameBackdrop(preview)
        Box(Modifier.fillMaxSize().background(LocalPalette.current.background.copy(alpha = 0.8f)))

        Column(Modifier.padding(start = 86.u, top = 60.u)) {
            Text("Customize", style = psStyle(44, FontWeight.Light))
            Text(game.packageName, style = psStyle(20, color = Ps.TextDim))
        }

        Row(
            Modifier
                .fillMaxSize()
                .padding(start = 183.u, top = 210.u, end = 120.u, bottom = 40.u)
        ) {
            // Previews: home tile (focused look) and hero.
            Column(Modifier.width(640.u)) {
                Text("Preview", style = psStyle(22, color = Ps.TextDim))
                Spacer(Modifier.height(16.u))
                val heroShape = RoundedCornerShape(14.u)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(360.u)
                        .clip(heroShape)
                ) {
                    GameBackdrop(preview)
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent))
                        )
                    )
                    // Showcase: the 3D model where it will sit on the home screen (this box is 1/3 of the screen)
                    val showcaseModel = sets[UiTemplate.SHOWCASE.name]?.model
                    if (target == UiTemplate.SHOWCASE.name && showcaseModel != null) {
                        ModelPreview(showcaseModel, pose, 1f / 3f) { pose = it }
                    }
                    Column(Modifier.align(Alignment.BottomStart).padding(26.u)) {
                        val tileShape = RoundedCornerShape(12.u)
                        ArtImage(
                            game.packageName,
                            iconPath,
                            Modifier.size(110.u).focusRing(1f, tileShape, 2.u, 6.u).clip(tileShape),
                        )
                        Spacer(Modifier.height(16.u))
                        if (titlePath != null) {
                            coil.compose.AsyncImage(
                                model = java.io.File(titlePath),
                                contentDescription = null,
                                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                                alignment = Alignment.CenterStart,
                                modifier = Modifier.height(70.u).fillMaxWidth(),
                            )
                        } else {
                            val fam = com.hrslauncher.ui.components.rememberCustomFont(titleFont)
                            Text(
                                preview.name,
                                style = psStyle(34, FontWeight.Light, Color.White).let { if (fam != null) it.copy(fontFamily = fam, fontSize = it.fontSize * 1.3f) else it },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (description.isNotBlank()) {
                            Text(description, style = psStyle(18, color = Color.White.copy(alpha = 0.8f)), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Spacer(Modifier.height(30.u))
                // Nothing above or below these in this column: up/down mustn't jump diagonally into
                // the fields (Right from Remove goes there).
                val buttonRow = Modifier.focusProperties {
                    up = FocusRequester.Cancel
                    down = FocusRequester.Cancel
                }
                Row {
                    PsPillButton(
                        "Save", ::save, buttonRow.focusProperties { left = FocusRequester.Cancel }.focusRequester(saveFocus),
                        strong = true, width = 200, height = 72, textSize = 26,
                    )
                    Spacer(Modifier.width(18.u))
                    PsPillButton("Cancel", ::cancel, buttonRow, width = 200, height = 72, textSize = 26)
                    Spacer(Modifier.width(18.u))
                    PsPillButton("Remove", { confirmRemove = true }, buttonRow, width = 200, height = 72, textSize = 26)
                }
            }
            Spacer(Modifier.width(80.u))
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
            ) {
                FieldLabel("Name")
                PsTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = defaultName,
                    title = "Name",
                    maxLength = 40,
                    modifier = Modifier.fillMaxWidth(),
                )
                FieldLabel("Description")
                PsTextField(
                    value = description,
                    onValueChange = { description = it },
                    placeholder = "Shown under the title on the home screen",
                    title = "Description",
                    maxLength = 160,
                    singleLine = false,
                    modifier = Modifier.fillMaxWidth(),
                )
                FieldLabel("Pictures For")
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    PsSegment("Every UI", target == "", { target = "" })
                    UiTemplate.entries.forEach { t ->
                        Spacer(Modifier.width(14.u))
                        PsSegment(t.title.removeSuffix(" UI"), target == t.name, { target = t.name })
                    }
                }
                Text(
                    if (forUi) "These pictures only show in the ${UiTemplate.of(target).title}. Empty ones use the Every UI pictures."
                    else "Used in every UI, unless a UI has its own.",
                    style = psStyle(20, color = Ps.TextDim),
                    modifier = Modifier.padding(top = 10.u),
                )
                FieldLabel("Pictures From the Web")
                val searched = searchName.trim()
                Text(
                    when {
                        matches == null -> "Searching for \"$searched\"…"
                        matches!!.isEmpty() -> "Nothing found for \"$searched\". Fix the Name above if it's spelled differently, then Search Again."
                        else -> "Pick a picture under Icon, Background Art or Title Image below. Wrong game? Choose the right one:"
                    },
                    style = psStyle(20, color = Ps.TextDim),
                )
                Spacer(Modifier.height(14.u))
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.u, horizontal = 4.u)) {
                    matches?.forEachIndexed { i, m ->
                        PsSegment(m.name, i == matchIdx, { matchIdx = i })
                        Spacer(Modifier.width(14.u))
                    }
                    PsSegment("Search Again", false, { searchName = name.ifBlank { defaultName } })
                }
                Text("Art from SteamGridDB.", style = psStyle(18, color = Ps.TextDim), modifier = Modifier.padding(top = 8.u))
                FieldLabel("Icon" + if (cur.icon != null || (!forUi && iconPath != null)) "  (custom)" else "")
                Row {
                    PsPillButton("Choose Image", { iconPicker.launch(imagesOnly) }, icon = Icons.Filled.Image, width = 300, height = 72, textSize = 26)
                    Spacer(Modifier.width(18.u))
                    PsPillButton(if (forUi) "Use Shared" else "Use App Icon", { edit { it.copy(icon = null) } }, icon = Icons.Filled.Restore, width = 300, height = 72, textSize = 26)
                }
                WebArtRow(WebArt.Kind.ICON, webArt[WebArt.Kind.ICON], webActive, downloading) { useWeb(WebArt.Kind.ICON, it) }
                FieldLabel("Background Art" + if (cur.background != null) "  (custom)" else "")
                Row {
                    PsPillButton("Choose Image", { bgPicker.launch(imagesOnly) }, icon = Icons.Filled.Wallpaper, width = 300, height = 72, textSize = 26)
                    Spacer(Modifier.width(18.u))
                    PsPillButton(defaultLabel, { edit { it.copy(background = null) } }, icon = Icons.Filled.Restore, width = 300, height = 72, textSize = 26)
                }
                WebArtRow(WebArt.Kind.BACKGROUND, webArt[WebArt.Kind.BACKGROUND], webActive, downloading) { useWeb(WebArt.Kind.BACKGROUND, it) }
                FieldLabel("Title Image (logo)" + if (cur.title != null) "  (custom)" else "")
                Row {
                    PsPillButton("Choose Image", { titlePicker.launch(imagesOnly) }, icon = Icons.Filled.Title, width = 300, height = 72, textSize = 26)
                    Spacer(Modifier.width(18.u))
                    PsPillButton(if (forUi) "Use Shared" else "No Title Image", { edit { it.copy(title = null) } }, icon = Icons.Filled.Restore, width = 300, height = 72, textSize = 26)
                }
                WebArtRow(WebArt.Kind.TITLE, webArt[WebArt.Kind.TITLE], webActive, downloading) { useWeb(WebArt.Kind.TITLE, it) }
                FieldLabel("Title Font (used when there's no title image)" + if (titleFont != null) "  (custom)" else "")
                Row {
                    PsPillButton("Choose Font", { fontPicker.launch(arrayOf("*/*")) }, icon = Icons.Filled.Title, width = 300, height = 72, textSize = 26)
                    Spacer(Modifier.width(18.u))
                    PsPillButton("Normal Font", { titleFont = null }, icon = Icons.Filled.Restore, width = 300, height = 72, textSize = 26)
                }
                FieldLabel("Jingle (plays once when you land on the game)" + if (jingle != null) "  (added)" else "")
                Row {
                    PsPillButton("Choose Audio or Video", { jinglePicker.launch(arrayOf("audio/*", "video/*", "application/ogg")) }, icon = Icons.Filled.MusicNote, width = 380, height = 72, textSize = 26)
                    Spacer(Modifier.width(18.u))
                    if (jingle != null) {
                        PsPillButton(
                            "Play",
                            {
                                // a jingle is short: Play always starts it again from the top
                                playTrimmed()
                            },
                            icon = Icons.Filled.PlayArrow, width = 200, height = 72, textSize = 26,
                        )
                        Spacer(Modifier.width(18.u))
                    }
                    PsPillButton("No Jingle", { stopPreview(); jingle = null }, icon = Icons.Filled.MusicOff, width = 260, height = 72, textSize = 26)
                }
                if (jingle != null) {
                    Spacer(Modifier.height(20.u))
                    Text("Trim", style = psStyle(22, color = Ps.Text))
                    Text(
                        "Drag the handles (or use the buttons) to keep just the part you want. Up to 30 seconds.",
                        style = psStyle(18, color = Ps.TextDim),
                        modifier = Modifier.padding(bottom = 10.u),
                    )
                    JingleTrimmer(
                        durationMs = jDur,
                        startMs = jStart,
                        endMs = jEndShown,
                        maxLengthMs = com.hrslauncher.data.Jingles.MAX_TRIM_MS,
                        onChange = { s, e -> jStart = s; jEnd = e },
                        onCommit = { playTrimmed() },
                    )
                }
                Spacer(Modifier.height(20.u))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Volume", style = psStyle(22, color = Ps.Text), modifier = Modifier.width(130.u))
                    PsPillButton("Quieter", { changeVolume(false) }, enabled = jingleVol > volSteps.first() + 0.01f, width = 200, height = 64, textSize = 24)
                    Text(
                        "${(jingleVol * 100).toInt()}%",
                        style = psStyle(26, FontWeight.SemiBold, Ps.Text),
                        modifier = Modifier.width(130.u),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    PsPillButton("Louder", { changeVolume(true) }, enabled = jingleVol < volSteps.last() - 0.01f, width = 200, height = 64, textSize = 24)
                }
                Text(
                    "Just for this game. 100% is normal; above 100% makes a quiet jingle louder. All jingles also follow Jingle Volume in Settings.",
                    style = psStyle(18, color = Ps.TextDim),
                    modifier = Modifier.padding(top = 8.u),
                )
                FieldLabel("Joystick Light Colour (while this game is selected)" + if (stickColor != null) "  (set)" else "")
                Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    STICK_COLORS.forEach { c ->
                        com.hrslauncher.ui.profiles.ColorSwatch(Color(c), stickColor == c, Modifier.padding(end = 16.u)) {
                            stickColor = c
                            com.hrslauncher.data.StickLight.hover(ctx, c)
                        }
                    }
                    PsPillButton("Follow the Screen", {
                        stickColor = null
                        com.hrslauncher.data.StickLight.hover(ctx, null)
                    }, icon = Icons.Filled.Restore, width = 340, height = 72, textSize = 24)
                }
                Text(
                    "The joystick lights turn this colour when you land on the game, like its jingle. Needs Joystick Lights on (Settings, Joystick Lights).",
                    style = psStyle(18, color = Ps.TextDim),
                    modifier = Modifier.padding(top = 8.u),
                )
                Spacer(Modifier.height(20.u))
                Text("Find a jingle online", style = psStyle(22, color = Ps.Text))
                Spacer(Modifier.height(10.u))
                PsTextField(
                    value = songQuery,
                    onValueChange = { songQuery = it },
                    placeholder = "Game name and \"soundtrack\" or \"theme\"",
                    title = "Search Songs",
                    maxLength = 60,
                    modifier = Modifier.fillMaxWidth(),
                )
                SongRow(songs, heard, songDownloading) { hear(it) }
                heard?.let { song ->
                    Spacer(Modifier.height(6.u))
                    PsPillButton(
                        "Use \"${song.title.take(28)}\"", { useSong(song) },
                        icon = Icons.Filled.MusicNote, strong = true, enabled = !songDownloading, width = 560, height = 72, textSize = 24,
                    )
                }
                Text(
                    "Select a song to hear it, then Use it. Songs are short clips from the iTunes Store.",
                    style = psStyle(20, color = Ps.TextDim),
                    modifier = Modifier.padding(top = 10.u),
                )
                Text(
                    "Like the 3DS: a short sound when the game is selected. Any audio or video works (mp3, ogg, m4a, wav, mp4...); only its sound plays. Without a trim it stops after 8 seconds.",
                    style = psStyle(20, color = Ps.TextDim),
                    modifier = Modifier.padding(top = 10.u),
                )
                if (target == UiTemplate.SHOWCASE.name) {
                    FieldLabel("3D Model (.glb), spins above the title" + if (cur.model != null) "  (added)" else "")
                    Row {
                        PsPillButton("Choose Model", { modelPicker.launch(arrayOf("*/*")) }, icon = Icons.Filled.ViewInAr, width = 300, height = 72, textSize = 26)
                        Spacer(Modifier.width(18.u))
                        PsPillButton("No Model", { edit { it.copy(model = null) } }, icon = Icons.Filled.Restore, width = 300, height = 72, textSize = 26)
                    }
                    if (cur.model != null) {
                        FieldLabel("Model Size, Place and Angle")
                        ModelPoseControls(pose) { pose = it }
                    }
                    Spacer(Modifier.height(20.u))
                    Text("Find a 3D model online", style = psStyle(22, color = Ps.Text))
                    Spacer(Modifier.height(10.u))
                    PsTextField(
                        value = modelQuery,
                        onValueChange = { modelQuery = it },
                        placeholder = "Game name, or a character from it",
                        title = "Search 3D Models",
                        maxLength = 60,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    ModelRow(models, modelDownloading) { useModel(it) }
                    Text(
                        "Free models from Sketchfab, made by the people named on each one. Only models under 30 MB are shown, so they run smoothly.",
                        style = psStyle(18, color = Ps.TextDim),
                        modifier = Modifier.padding(top = 8.u),
                    )
                }
                FieldLabel("On My HRS Online Profile")
                Row {
                    PsSegment("Show to Friends", !hiddenOnline, { hiddenOnline = false })
                    Spacer(Modifier.width(18.u))
                    PsSegment("Hide", hiddenOnline, { hiddenOnline = true })
                }
                FieldLabel("Show In")
                Row {
                    PsSegment("Games", category == Category.GAME, { category = Category.GAME })
                    Spacer(Modifier.width(18.u))
                    PsSegment("Media", category == Category.MEDIA, { category = Category.MEDIA })
                }
                Spacer(Modifier.height(40.u))
            }
        }

        if (confirmRemove) {
            PsDialog(
                title = "Remove ${game.name}?",
                message = "It will be removed from your library. The app stays installed on your device.",
                confirmLabel = "Remove",
                destructive = true,
                onConfirm = {
                    confirmRemove = false
                    imported.forEach(ImageStore::delete)
                    vm.removeGame(game)
                    vm.back()
                },
                onDismiss = { confirmRemove = false },
            )
        }
    }
}

/** Colours offered for a game's joystick lights. */
private val STICK_COLORS = listOf(
    0xFFFF2D2D, 0xFFFF8A00, 0xFFFFD500, 0xFF3DFF4A, 0xFF00E5C0, 0xFF00B7FF,
    0xFF2D5BFF, 0xFF8A3DFF, 0xFFFF3DD8, 0xFFFFFFFF,
).map { it.toInt() }

@Composable
private fun FieldLabel(text: String) {
    Spacer(Modifier.height(34.u))
    Text(text, style = psStyle(24, color = Ps.TextDim))
    Spacer(Modifier.height(14.u))
}
