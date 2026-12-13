package com.hrslauncher

import android.app.Application
import com.hrslauncher.data.Jingles
import com.hrslauncher.data.LauncherRepository
import com.hrslauncher.data.Updater
import com.hrslauncher.ui.components.UiSounds

class HrsApp : Application() {
    lateinit var repository: LauncherRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = LauncherRepository(this)
        UiSounds.init(this)
        Jingles.init(this)
        com.hrslauncher.data.OnlineAlerts.init(this)
        Updater.schedule(this)
    }
}
