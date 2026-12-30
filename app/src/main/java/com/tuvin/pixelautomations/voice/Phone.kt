package com.tuvin.pixelautomations.voice

import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass.Device
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.icu.util.Calendar
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import com.tuvin.pixelautomations.editor.currentSsid
import com.tuvin.pixelautomations.editor.textApp
import com.tuvin.pixelautomations.engine.AppWatchService
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.BtDevice
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.flatten
import com.tuvin.pixelautomations.setup.Connections
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.Permissions

/** What this phone has: from Android, as far as it is allowed, and from the [shortcuts] that are there already. It takes a moment. */
@SuppressLint("MissingPermission")
fun lookAround(ctx: Context, shortcuts: List<Automation>): Known {
    val apps = AppWatchService.launchablePackages(ctx).map { AppRef(it, AppWatchService.appName(ctx, it)) }
    val triggers = shortcuts.asReversed().map { it.trigger } // the newest first
    val conditions = shortcuts.asReversed().flatMap { flatten(it.actions) }.filterIsInstance<Action.If>().map { it.condition }
    val places = triggers.flatMap {
        when (it) {
            is Trigger.Arrive -> listOf(it.place)
            is Trigger.Leave -> listOf(it.place)
            is Trigger.BeforeCommute -> listOf(it.origin, it.destination)
            else -> emptyList()
        }
    } + conditions.mapNotNull { (it as? Condition.AtPlace)?.place }
    val networks = triggers.flatMap { (it as? Trigger.WiFi)?.networks.orEmpty() } + conditions.mapNotNull { (it as? Condition.WifiIs)?.ssid } + listOfNotNull(currentSsid(ctx))

    val paired = if (!Permissions.granted(ctx, Permissions.NEARBY)) emptyList() else runCatching {
        ctx.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty().toList()
    }.getOrDefault(emptyList())
    fun BluetoothDevice.ref() = BtDevice(address, name ?: address)
    fun ofKind(vararg kinds: Int?) = paired.filter { it.bluetoothClass?.deviceClass in kinds }.map { it.ref() }
    val devices = paired.map { it.ref() } + triggers.flatMap { (it as? Trigger.Bluetooth)?.devices.orEmpty() }

    return Known(
        apps, Role.entries.mapNotNull { role -> appFor(ctx, role)?.let { pkg -> apps.firstOrNull { it.pkg == pkg } }?.let { role to it } }.toMap(),
        places.filter { it.isSet && it.name.isNotBlank() }.distinctBy { it.name }, devices.distinctBy { it.address },
        headphones = ofKind(Device.AUDIO_VIDEO_WEARABLE_HEADSET, Device.AUDIO_VIDEO_HEADPHONES),
        cars = ofKind(Device.AUDIO_VIDEO_CAR_AUDIO, Device.AUDIO_VIDEO_HANDSFREE),
        networks.filter { it.isNotBlank() }.distinct(), shortcuts, workdays(), textApp(ctx), Connections(ctx).homeAssistantUrl.isNotBlank(),
    )
}

/** The app that does this on the phone: the one that was chosen in Android's settings, or else the first there is. */
private fun appFor(ctx: Context, role: Role): String? {
    val kind = when (role) {
        Role.MESSAGES -> return textApp(ctx)
        Role.CAMERA -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        Role.PHONE -> Intent(Intent.ACTION_DIAL)
        Role.CLOCK -> Intent(AlarmClock.ACTION_SHOW_ALARMS)
        Role.SETTINGS -> Intent(Settings.ACTION_SETTINGS)
        Role.CONTACTS -> main(Intent.CATEGORY_APP_CONTACTS)
        Role.MAIL -> main(Intent.CATEGORY_APP_EMAIL)
        Role.BROWSER -> main(Intent.CATEGORY_APP_BROWSER)
        Role.CALENDAR -> main(Intent.CATEGORY_APP_CALENDAR)
        Role.CALCULATOR -> main(Intent.CATEGORY_APP_CALCULATOR)
        Role.GALLERY -> main(Intent.CATEGORY_APP_GALLERY)
        Role.MAPS -> main(Intent.CATEGORY_APP_MAPS)
        Role.MUSIC -> main(Intent.CATEGORY_APP_MUSIC)
        Role.FILES -> main(Intent.CATEGORY_APP_FILES)
        Role.STORE -> main(Intent.CATEGORY_APP_MARKET)
        Role.WEATHER -> main(Intent.CATEGORY_APP_WEATHER)
    }
    val pm = ctx.packageManager
    val flags = PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
    // Where nothing was chosen, Android answers with its own window that asks.
    return pm.resolveActivity(kind, flags)?.activityInfo?.packageName?.takeIf { it != "android" }
        ?: pm.queryIntentActivities(kind, flags).firstOrNull()?.activityInfo?.packageName
}

private fun main(category: String) = Intent(Intent.ACTION_MAIN).addCategory(category)

/** The days without the weekend of the country that the phone is set to; in Hebrew always Sunday to Thursday. */
private fun workdays(): Set<Int> {
    if (I18n.hebrew) return setOf(7, 1, 2, 3, 4)
    val week = Calendar.getInstance().weekData // Sunday is 1 there
    val weekend = generateSequence(week.weekendOnset) { if (it == week.weekendCease) null else it % 7 + 1 }.map { (it + 5) % 7 + 1 }
    return (1..7).toSet() - weekend.toSet()
}
