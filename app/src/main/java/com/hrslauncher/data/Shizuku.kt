package com.hrslauncher.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Shizuku is a free helper app that gives other apps ADB-level abilities once it's started.
 * HRSLauncher uses it for one thing: "Close Game" force-stops the game, like Settings > Force stop.
 */
object Shizuku {
    enum class State { MISSING, NO_PERMISSION, READY }

    fun state(): State = try {
        when {
            !rikka.shizuku.Shizuku.pingBinder() -> State.MISSING
            rikka.shizuku.Shizuku.isPreV11() -> State.MISSING
            rikka.shizuku.Shizuku.checkSelfPermission() == android.content.pm.PackageManager.PERMISSION_GRANTED -> State.READY
            else -> State.NO_PERMISSION
        }
    } catch (e: Throwable) { State.MISSING }

    fun ask() { runCatching { rikka.shizuku.Shizuku.requestPermission(41) } }

    /** Runs "am force-stop <package>" through Shizuku. */
    suspend fun forceStop(pkg: String): Boolean = withContext(Dispatchers.IO) {
        try {
            // newProcess isn't public in API 13, but it's still there
            val m = rikka.shizuku.Shizuku::class.java.getDeclaredMethod("newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java)
            m.isAccessible = true
            val p = m.invoke(null, arrayOf("am", "force-stop", pkg), null, null) as Process
            p.waitFor() == 0
        } catch (e: Throwable) { false }
    }
}
