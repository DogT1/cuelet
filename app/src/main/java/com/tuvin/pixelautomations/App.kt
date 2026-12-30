package com.tuvin.pixelautomations

import android.app.Application
import android.content.Context
import androidx.room.Room
import com.tuvin.pixelautomations.engine.Notifications
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.Updates
import com.tuvin.pixelautomations.ui.TabSwipes
import com.tuvin.pixelautomations.ui.ThemeSettings
import com.tuvin.pixelautomations.voice.Voice
import com.tuvin.pixelautomations.model.AppDb
import com.tuvin.pixelautomations.model.AutomationRepository

class App : Application() {
    val db: AppDb by lazy { Room.databaseBuilder(this, AppDb::class.java, "automations.db").build() }
    val repo: AutomationRepository by lazy { AutomationRepository(db) }

    /** Whether the app itself is on the screen. Then Android lets it open others, and it can tell about a failure right there. */
    @Volatile var inFront = false

    override fun onCreate() {
        super.onCreate()
        I18n.load(this)
        Clock.load(this)
        ThemeSettings.load(this)
        TabSwipes.load(this)
        Voice.load(this)
        Updates.clean(this)
        Notifications.createChannels(this)
    }
}

val Context.app: App get() = applicationContext as App
