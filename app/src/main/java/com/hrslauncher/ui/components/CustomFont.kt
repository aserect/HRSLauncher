package com.hrslauncher.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.Typeface
import com.hrslauncher.R
import java.io.File

/** Fonts the player imported (.ttf/.otf files), loaded once and kept. */
object CustomFonts {
    private val cache = HashMap<String, FontFamily?>()

    fun load(path: String?): FontFamily? {
        if (path == null) return null
        return synchronized(cache) {
            cache.getOrPut(path) {
                try {
                    if (!File(path).exists()) null else FontFamily(Typeface(android.graphics.Typeface.createFromFile(path)))
                } catch (e: Exception) {
                    null
                }
            }
        }
    }
}

/** The imported font at [path], or null to keep the normal one. */
@Composable
fun rememberCustomFont(path: String?): FontFamily? = remember(path) { CustomFonts.load(path) }

/** Built-in fonts: Anton for big game titles, Barlow for labels (both from Google Fonts, SIL OFL). */
val AntonFont = FontFamily(Font(R.font.anton_regular))
val BarlowFont = FontFamily(
    Font(R.font.barlow_medium, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_bold, FontWeight.Bold),
)
