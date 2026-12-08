package com.hrslauncher.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** The looks HRSLauncher can wear (Settings > UI Template). */
enum class UiTemplate(val title: String, val blurb: String) {
    PS5("PS5 UI", "The PlayStation 5 home screen, users and Game Library."),
    SWITCH_INSPIRED("Nintendo Switch Inspired UI", "Dark Switch-style home with a side menu and box-art cards."),
    SWITCH("Nintendo Switch UI", "Light Switch 2 home with square tiles, a rainbow cursor and the round icon dock."),
    VITA("PS Vita UI", "PS Vita home: glossy bubbles on the blue wallpaper, pages you scroll up and down. Tap a bubble and the game opens."),
    SHOWCASE("Showcase UI", "Each game's big title logo over your wallpaper, a row of box art, and an optional spinning 3D model."),
    ;

    companion object {
        fun of(name: String): UiTemplate = entries.firstOrNull { it.name == name } ?: PS5
    }
}

/** How a focused element is outlined. */
enum class RingStyle {
    /** White outline with a dark gap and soft glow. */
    PS5,

    /** A solid colored outline (Switch cyan). */
    SOLID,

    /** An animated rainbow gradient with a white gap, like the Switch 2 cursor. */
    RAINBOW,
}

/** Colors shared by every screen; each template supplies its own. */
@Immutable
data class HrsPalette(
    val isLight: Boolean,
    val background: Color,
    val backgroundAlt: Color,
    val panelTop: Color,
    val panelBottom: Color,
    val tile: Color,
    val text: Color,
    val textDim: Color,
    val accent: Color,
    val ring: RingStyle,
    val ringColor: Color,
    val ringGap: Color,
    val pillIdleBg: Color,
    val pillIdleFg: Color,
    val pillFocusBg: Color,
    val pillFocusFg: Color,
    val pillStrongBg: Color,
    val pillStrongFg: Color,
    val keyBg: Color,
    val keyFg: Color,
    val keyFocusBg: Color,
    val keyFocusFg: Color,
)

object Palettes {
    val PS5 = HrsPalette(
        isLight = false,
        background = Color(0xFF05070F),
        backgroundAlt = Color(0xFF0B1022),
        panelTop = Color(0xFF2B2E37),
        panelBottom = Color(0xFF15171D),
        tile = Color(0xFF1A1D27),
        text = Color.White,
        textDim = Color(0xFFA0A4AE),
        accent = Color(0xFF0070D1),
        ring = RingStyle.PS5,
        ringColor = Color.White,
        ringGap = Color.Black.copy(alpha = 0.55f),
        pillIdleBg = Color.White.copy(alpha = 0.2f),
        pillIdleFg = Color.White,
        pillFocusBg = Color.White,
        pillFocusFg = Color.Black,
        // Brighter than the other buttons, but not white: white means "the cursor is here".
        pillStrongBg = Color.White.copy(alpha = 0.36f),
        pillStrongFg = Color.White,
        keyBg = Color(0xFF2A2D35),
        keyFg = Color.White,
        keyFocusBg = Color.White,
        keyFocusFg = Color.Black,
    )

    /** "Nintendo Switch Inspired UI" Figma: dark, translucent panels, cyan selection. */
    val SWITCH_INSPIRED = HrsPalette(
        isLight = false,
        background = Color(0xFF1F2024),
        backgroundAlt = Color(0xFF2A2C31),
        panelTop = Color(0xFF393B41),
        panelBottom = Color(0xFF2A2B30),
        tile = Color(0xFF34363C),
        text = Color.White,
        textDim = Color(0xFFB8BBC3),
        accent = Color(0xFF28B6E8),
        ring = RingStyle.SOLID,
        ringColor = Color(0xFF28B6E8),
        ringGap = Color.Transparent,
        pillIdleBg = Color.White.copy(alpha = 0.12f),
        pillIdleFg = Color.White,
        pillFocusBg = Color.White.copy(alpha = 0.2f),
        pillFocusFg = Color.White,
        pillStrongBg = Color(0xFF28B6E8),
        pillStrongFg = Color.White,
        keyBg = Color(0xFF3A3C42),
        keyFg = Color.White,
        keyFocusBg = Color(0xFF4C4F57),
        keyFocusFg = Color.White,
    )

    /** "Nintendo Switch UI" (Switch 2) Figma: light grey, white dock, blue text, rainbow cursor. */
    val SWITCH = HrsPalette(
        isLight = true,
        background = Color(0xFFEBEBEB),
        backgroundAlt = Color(0xFFF4F4F4),
        panelTop = Color(0xFFFFFFFF),
        panelBottom = Color(0xFFF4F4F5),
        tile = Color(0xFFF9F9F9),
        text = Color(0xFF1C1C1E),
        textDim = Color(0xFF6E6E73),
        accent = Color(0xFF2E63E3),
        ring = RingStyle.RAINBOW,
        ringColor = Color(0xFF2E63E3),
        ringGap = Color.White,
        pillIdleBg = Color.White,
        pillIdleFg = Color(0xFF1C1C1E),
        pillFocusBg = Color.White,
        pillFocusFg = Color(0xFF1C1C1E),
        pillStrongBg = Color(0xFF2E63E3),
        pillStrongFg = Color.White,
        keyBg = Color.White,
        keyFg = Color(0xFF1C1C1E),
        keyFocusBg = Color.White,
        keyFocusFg = Color(0xFF1C1C1E),
    )

    /** PS Vita: deep blue panels, the Vita's bright blue accent, white focus glow. */
    val VITA = HrsPalette(
        isLight = false,
        background = Color(0xFF0A1F8F),
        backgroundAlt = Color(0xFF2E6BE6),
        panelTop = Color(0xFF243C86),
        panelBottom = Color(0xFF14245E),
        tile = Color(0xFF1B2D6B),
        text = Color.White,
        textDim = Color(0xFFC3D0F2),
        accent = Color(0xFF2F8BFF),
        ring = RingStyle.PS5,
        ringColor = Color.White,
        ringGap = Color(0xFF0A1F8F).copy(alpha = 0.6f),
        pillIdleBg = Color.White.copy(alpha = 0.2f),
        pillIdleFg = Color.White,
        pillFocusBg = Color.White,
        pillFocusFg = Color(0xFF0A1F8F),
        pillStrongBg = Color(0xFF2F8BFF),
        pillStrongFg = Color.White,
        keyBg = Color(0xFF243C86),
        keyFg = Color.White,
        keyFocusBg = Color.White,
        keyFocusFg = Color(0xFF0A1F8F),
    )

    /** Showcase: dark glass panels and a blue-violet cursor, like a custom handheld frontend. */
    val SHOWCASE = HrsPalette(
        isLight = false,
        background = Color(0xFF0B0A12),
        backgroundAlt = Color(0xFF221A2E),
        panelTop = Color(0xFF2A2533),
        panelBottom = Color(0xFF17141E),
        tile = Color(0xFF1E1A27),
        text = Color.White,
        textDim = Color(0xFFBDB6CC),
        accent = Color(0xFF8C7CFF),
        ring = RingStyle.SOLID,
        ringColor = Color(0xFF8C7CFF),
        ringGap = Color.Transparent,
        pillIdleBg = Color.Black.copy(alpha = 0.35f),
        pillIdleFg = Color.White,
        pillFocusBg = Color.White,
        pillFocusFg = Color.Black,
        pillStrongBg = Color(0xFF6D5CFF),
        pillStrongFg = Color.White,
        keyBg = Color(0xFF2A2533),
        keyFg = Color.White,
        keyFocusBg = Color.White,
        keyFocusFg = Color.Black,
    )

    fun of(template: UiTemplate) = when (template) {
        UiTemplate.PS5 -> PS5
        UiTemplate.SWITCH_INSPIRED -> SWITCH_INSPIRED
        UiTemplate.SWITCH -> SWITCH
        UiTemplate.VITA -> VITA
        UiTemplate.SHOWCASE -> SHOWCASE
    }

    /** Rainbow cursor colors (ARGB), looped so the sweep has no seam. */
    val RainbowArgb = intArrayOf(
        0xFF3DD5F3.toInt(), 0xFF5B7CFA.toInt(), 0xFFA45CF6.toInt(), 0xFFF06BB4.toInt(), 0xFF3DD5F3.toInt(),
    )
}

val LocalTemplate = staticCompositionLocalOf { UiTemplate.PS5 }
val LocalPalette = staticCompositionLocalOf { Palettes.PS5 }

/** Rotation (degrees) of the rainbow cursor; only ticks while the Switch template is active. */
val LocalRingPhase = staticCompositionLocalOf<State<Float>> { mutableFloatStateOf(0f) }
