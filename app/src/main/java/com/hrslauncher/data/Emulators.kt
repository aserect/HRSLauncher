package com.hrslauncher.data

import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** An emulator HRSLauncher knows how to start games in (launch rules from ES-DE, MIT licence). */
@Serializable
data class EmulatorProfile(
    val id: String,
    val label: String,
    val components: List<String>,
    val systems: List<String> = emptyList(),
    val exts: List<String> = emptyList(),
    val command: EmuCommand = EmuCommand(),
)

/** A known emulator that's installed here: [packageName] and the [activity] that starts games. */
data class InstalledEmulator(val profile: EmulatorProfile, val packageName: String, val activity: String)

object Emulators {
    private var cache: List<EmulatorProfile>? = null

    fun all(context: Context): List<EmulatorProfile> = cache ?: try {
        val text = context.assets.open("emulators.json").bufferedReader().use { it.readText() }
        Json { ignoreUnknownKeys = true }.decodeFromString<List<EmulatorProfile>>(text)
    } catch (e: Exception) {
        emptyList()
    }.also { cache = it }

    /** The known emulators installed on this device. */
    fun installed(context: Context): List<InstalledEmulator> {
        val pm = context.packageManager
        return all(context).mapNotNull { p ->
            p.components.firstNotNullOfOrNull { c ->
                val pkg = c.substringBefore('/')
                val act = c.substringAfter('/', "")
                val ok = try { pm.getPackageInfo(pkg, 0); true } catch (e: Exception) { false }
                if (ok) InstalledEmulator(p, pkg, if (act.startsWith(".")) pkg + act else act) else null
            }
        }.distinctBy { it.packageName to it.profile.label }
    }

    /** A game name from a file name: no extension, no [tags] or (tags). */
    fun cleanName(fileName: String): String {
        val base = fileName.substringBeforeLast('.')
        val cleaned = base.replace(Regex("""\[[^]]*]|\([^)]*\)"""), " ").replace('_', ' ').replace(Regex("""\s+"""), " ").trim()
        return cleaned.ifBlank { base }
    }

    /** A file path for a picked file, when it's on the device's storage or an SD card. */
    fun pathOf(uri: Uri): String? = try {
        if (uri.authority != "com.android.externalstorage.documents") null else {
            val id = DocumentsContract.getDocumentId(uri)
            val vol = id.substringBefore(':')
            val rel = id.substringAfter(':', "")
            (if (vol == "primary") "/storage/emulated/0/" else "/storage/$vol/") + rel
        }
    } catch (e: Exception) { null }

    /** The intent that starts [rom] in its emulator. */
    fun intentFor(context: Context, packageName: String, rom: RomInfo): Intent {
        val uri = Uri.parse(rom.uri)
        val base = rom.fileName.substringBeforeLast('.')
        fun fill(v: String) = v
            .replace("%ROMSAF%", rom.uri).replace("%ROMPROVIDER%", rom.uri)
            .replace("%ROMRAW%", rom.path ?: rom.uri).replace("%ROM%", rom.path ?: rom.uri)
            .replace("%BASENAME%", base)
        val c = rom.command
        val i = Intent()
        i.component = ComponentName(packageName, rom.activity)
        c.action?.let { i.action = it }
        c.category?.let { i.addCategory(it) }
        val data = c.data?.let { Uri.parse(fill(it)) }
        when {
            data != null && c.mime != null -> i.setDataAndType(data, c.mime)
            data != null -> i.data = data
            c.mime != null -> i.type = c.mime
        }
        c.extras.forEach { e ->
            if (e.size < 3) return@forEach
            val (type, key, value) = e
            when (type) {
                "bool" -> i.putExtra(key, value.equals("true", ignoreCase = true))
                "int" -> value.toIntOrNull()?.let { i.putExtra(key, it) }
                else -> i.putExtra(key, fill(value))
            }
        }
        c.flags.forEach { f ->
            when (f) {
                "ACTIVITY_CLEAR_TASK" -> i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
                "ACTIVITY_CLEAR_TOP" -> i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                "ACTIVITY_NO_HISTORY" -> i.addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY)
            }
        }
        // let the emulator read the game file, even when it's passed in an extra
        if (uri.scheme == "content") {
            i.clipData = ClipData.newRawUri(rom.fileName, uri)
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            try {
                context.grantUriPermission(packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            } catch (e: Exception) {
                try { context.grantUriPermission(packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e2: Exception) { }
            }
        }
        return i
    }
}
