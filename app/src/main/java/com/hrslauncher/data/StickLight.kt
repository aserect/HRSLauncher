package com.hrslauncher.data

import android.content.Context
import android.content.Intent

/**
 * Tells the light helper (Stick Glow) which colour the game you're on has, so the joystick lights
 * change as you move around the home screen, like the jingles. Needs helper version 3 (1.2) or newer;
 * older helpers just ignore it.
 */
object StickLight {
    private const val GLOW = "com.stickglow.app"
    private var sent: Int? = null
    private var sentOnce = false

    /** color = the game's colour (ARGB), or null to go back to following the screen. */
    fun hover(ctx: Context, color: Int?) {
        if (sentOnce && color == sent) return
        sent = color; sentOnce = true
        val i = Intent("com.stickglow.app.PING").setClassName(GLOW, "$GLOW.Remote\$Ping").putExtra("quiet", true)
        if (color != null) i.putExtra("hover", color) else i.putExtra("hoverClear", true)
        runCatching { ctx.sendBroadcast(i) }
    }
}
