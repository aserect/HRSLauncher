package com.hrslauncher.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/** Longest single play session we credit, in case the launcher never saw the game exit. */
const val MAX_SESSION_MS = 12L * 60 * 60 * 1000

@Serializable
enum class Category { GAME, MEDIA }

/** An app the user added to a profile's library, with their customizations. */
@Serializable
data class GameEntry(
    val id: String,
    val packageName: String,
    val name: String,
    val description: String = "",
    val iconPath: String? = null,
    val backgroundPath: String? = null,
    val category: Category = Category.GAME,
    val addedAt: Long = 0L,
    val lastPlayedAt: Long = 0L,
    val playTimeMs: Long = 0L,
    val launchCount: Int = 0,
    /** Title (logo) picture shown big on the Showcase home. PNG, keeps transparency. */
    val titlePath: String? = null,
    /** Art for one UI only: UiTemplate name -> its own icon, background, title and 3D model. Empty slots use the ones above. */
    val art: Map<String, ArtSet> = emptyMap(),
    /** Set for a game that runs in an emulator: which emulator, the game file, and how to start it. */
    val rom: RomInfo? = null,
    /** Hidden from friends on HRS Online (not in your games, activity or "now playing"). */
    val hiddenOnline: Boolean = false,
    /** Font file (.ttf/.otf) for the game's name when it's shown as text instead of a title picture. */
    val titleFont: String? = null,
    /** Music played while this game is selected on the home menu: an audio file or a video (its sound is used). */
    val jingle: String? = null,
    /** This game's jingle volume: 1 = normal, less is quieter, more is louder (up to 3). */
    val jingleVolume: Float = 1f,
    /** Trim: where the jingle starts in its file, and where it stops (0 = 8 seconds after the start). */
    val jingleStartMs: Long = 0L,
    /** Joystick light colour (ARGB) while this game is selected on the home menu; null = lights follow the screen. */
    val stickColor: Int? = null,
    /** Size, place and angle of the Showcase 3D model. */
    val modelPose: ModelPose = ModelPose(),
    val jingleEndMs: Long = 0L,
    /** Set when this copy has the current UI's art swapped in (see [resolvedFor]); never saved. */
    @Transient val resolvedFor: String? = null,
) {
    /** PS5 order: most recently played (or newly added) first. */
    val recency: Long get() = maxOf(lastPlayedAt, addedAt)

    /** This game as one UI shows it: that UI's own pictures where it has them, the shared ones otherwise. */
    fun resolvedFor(template: String): GameEntry {
        val a = art[template]
        return copy(
            iconPath = a?.icon ?: iconPath,
            backgroundPath = a?.background ?: backgroundPath,
            titlePath = a?.title ?: titlePath,
            resolvedFor = template,
        )
    }

    /** The 3D model for the Showcase UI, if one was imported. */
    val modelPath: String? get() = art["SHOWCASE"]?.model

    /** Every picture or model file this game owns, so they can be cleaned up when replaced. */
    val files: Set<String> get() = (listOfNotNull(iconPath, backgroundPath, titlePath, titleFont, jingle) +
        art.values.flatMap { listOfNotNull(it.icon, it.background, it.title, it.model) }).toSet()
}

/** How an emulator is told to start a game (from ES-DE's launch rules). */
@Serializable
data class EmuCommand(
    val action: String? = null,
    val data: String? = null,
    val category: String? = null,
    val mime: String? = null,
    /** [type, key, value]: type is "str", "bool" or "int". */
    val extras: List<List<String>> = emptyList(),
    val flags: List<String> = emptyList(),
)

/** A game file played in an emulator. [uri] is the picked file (content://), [path] its file path if known. */
@Serializable
data class RomInfo(
    val emulator: String,
    val emulatorLabel: String,
    val activity: String,
    val uri: String,
    val path: String? = null,
    val fileName: String = "",
    val command: EmuCommand = EmuCommand(),
)

/**
 * How a game's 3D model sits on the Showcase home screen. [x]/[y] move it (in screen points, 1920 wide),
 * [scale] 1 = normal size, [tilt] leans it toward you (degrees), [turn] is the angle it faces, and
 * [spin] is how fast it turns around (degrees per second, 0 = stays still at [turn]).
 */
@Serializable
data class ModelPose(
    val scale: Float = 1f,
    val x: Float = 0f,
    val y: Float = 0f,
    val tilt: Float = 8f,
    val turn: Float = 0f,
    val spin: Float = 24f,
)

/** One UI's own pictures for a game. */
@Serializable
data class ArtSet(
    val icon: String? = null,
    val background: String? = null,
    val title: String? = null,
    val model: String? = null,
) {
    val isEmpty: Boolean get() = icon == null && background == null && title == null && model == null
}

/** Something placed on the lock screen. x/y are the centre, as fractions of the screen; scale 1 = normal size. */
@Serializable
data class LockItem(
    val id: String,
    /** CLOCK, DATE, BATTERY, TEXT, IMAGE or RECENT (the last game played). */
    val type: String,
    val x: Float,
    val y: Float,
    val scale: Float = 1f,
    val text: String = "",
    val path: String? = null,
    val color: Long = 0xFFFFFFFF,
    /** Imported font file (.ttf/.otf) for this item's text; null = the normal font. */
    val font: String? = null,
)

@Serializable
data class LockScreen(
    val enabled: Boolean = false,
    /** Picture or video behind the lock screen (null = the current UI's background). */
    val background: String? = null,
    val items: List<LockItem> = listOf(
        LockItem("clock", "CLOCK", 0.5f, 0.33f, 1f),
        LockItem("date", "DATE", 0.5f, 0.56f, 1f),
        LockItem("battery", "BATTERY", 0.92f, 0.07f, 0.8f),
    ),
    /** Music played after the Ocarina passcode is played right (null = none). */
    val ocarinaSong: String? = null,
    /** "NONE", "PIN" (numpad code), "COMBO" (button combo) or "OCARINA" (a song from the Song Book). */
    val passType: String = "NONE",
    /** SHA-256 of the code; the code itself is never saved. */
    val passHash: String? = null,
    /** How many digits or presses the code has. */
    val passLength: Int = 0,
) {
    /** Shown when HRSLauncher starts: turned on, or a passcode is set. */
    val active: Boolean get() = enabled || hasPasscode
    val hasPasscode: Boolean get() = passType != "NONE" && passHash != null
}

@Serializable
data class Profile(
    val id: String,
    val name: String,
    val avatarPath: String? = null,
    val colorIndex: Int = 0,
    val createdAt: Long = 0L,
    val games: List<GameEntry> = emptyList(),
) {
    fun gamesIn(category: Category): List<GameEntry> =
        games.filter { it.category == category }.sortedByDescending { it.recency }
}

/** A launch that hasn't been matched with a return to the launcher yet. */
@Serializable
data class ActiveSession(val profileId: String, val gameId: String, val startedAt: Long)

@Serializable
data class LauncherSettings(
    val sounds: Boolean = true,
    val use24h: Boolean = false,
    /** "AUTO" (detect from the controller in use) or a PadFamily name. Drives button icons and default layout. */
    val controllerType: String = "AUTO",
    /** Custom button assignments per controller family: family -> (PadButton name -> Android key code). */
    val buttonMaps: Map<String, Map<String, Int>> = emptyMap(),
    /** Look of the launcher: a UiTemplate name (PS5, SWITCH_INSPIRED, SWITCH, VITA, SHOWCASE). */
    val uiTemplate: String = "PS5",
    /** Reopen HRSLauncher when a game started from it is closed (like a PC game launcher). */
    val returnAfterPlaying: Boolean = true,
    /** The one-time "come back after playing" permission prompt was answered. */
    val returnPromptDone: Boolean = false,
    /** When HRSLauncher opens by itself: an AutoOpen name (OFF, STARTUP, UNLOCK). */
    val autoOpen: String = "STARTUP",
    /** Install updates from GitHub by themselves while HRSLauncher isn't in use. */
    val autoUpdate: Boolean = true,
    /** Custom background per UI: UiTemplate name -> picture or video file. */
    val backgrounds: Map<String, String> = emptyMap(),
    /** The customizable lock screen shown when HRSLauncher opens. */
    val lockScreen: LockScreen = LockScreen(),
    /** The HRS Online account this launcher is linked to (null = not linked, fully offline). */
    val account: OnlineAccount? = null,
    /** Your own boot animation: a video played when HRSLauncher starts. Null = the UI's own. */
    val bootVideo: String? = null,
    /** Play each game's jingle while it's selected on the home menu. */
    val jingles: Boolean = true,
    /** Jingle loudness, 0..1. */
    val jingleVolume: Float = 0.7f,
    /** The secret Ocarina passcode was found (Up Up Down Down Left Right Left Right B A in Settings). */
    val ocarinaUnlocked: Boolean = false,
)

@Serializable
data class LauncherData(
    val profiles: List<Profile> = emptyList(),
    val lastProfileId: String? = null,
    val session: ActiveSession? = null,
    val settings: LauncherSettings = LauncherSettings(),
    /** Play history for the Activity Log, newest last (kept to the last 500 sessions). */
    val activity: List<PlayRecord> = emptyList(),
)

/** One play session: which game, when it started and how long it lasted. */
@Serializable
data class PlayRecord(val profileId: String, val gameId: String, val name: String, val startedAt: Long, val ms: Long)
