package com.commandcentre.app

import android.app.Application
import com.commandcentre.app.data.Store
import com.commandcentre.app.system.FocusTimer
import com.commandcentre.app.system.Notifier

class CommandApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.createChannels(this)
        Store.init(this) // also initialises settings
        FocusTimer.init(this)
    }
}
