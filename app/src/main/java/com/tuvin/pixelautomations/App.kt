package com.tuvin.pixelautomations

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.room.Room
import com.tuvin.pixelautomations.actions.Ringing
import com.tuvin.pixelautomations.engine.Notifications
import com.tuvin.pixelautomations.outside.Outside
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

    /** The number of the shortcut that was tapped last outside the app, and when, as [SystemClock.uptimeMillis] counts. */
    @Volatile var tapped = 0L to -JUST_TAPPED

    /**
     * Whether Android lets the app open others: while it is on the screen, and for 10 seconds after a tap outside. Those may begin a second or two
     * before [tapped], if Android had to start the app first.
     */
    val mayOpen: Boolean get() = inFront || SystemClock.uptimeMillis() - tapped.second < JUST_TAPPED

    override fun onCreate() {
        super.onCreate()
        I18n.load(this)
        Clock.load(this)
        ThemeSettings.load(this)
        TabSwipes.load(this)
        Voice.load(this)
        Outside.load(this)
        Updates.clean(this)
        Ringing.quieter(this)
        Notifications.createChannels(this)
    }
}

private const val JUST_TAPPED = 8_000L

val Context.app: App get() = applicationContext as App
