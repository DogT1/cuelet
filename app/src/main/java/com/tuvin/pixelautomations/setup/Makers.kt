package com.tuvin.pixelautomations.setup

import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * Brands whose phones stop apps in the background unless a setting of their own allows it, on top of Android's. [names]: the way they write
 * themselves. [pages]: where that setting is, the best page first. Only Samsung documents its own. The others were found out by developers,
 * and a phone may lack one or keep it closed, so they are simply tried. [todo]: what to do there, in the maker's words.
 */
class Maker(vararg val names: String, val pages: List<Intent>, val todo: () -> String)

object Makers {
    private const val PREFS = "settings"
    private const val DONE_ON = "maker_done_on"

    private fun page(app: String, name: String) = Intent().setClassName(app, name)

    private val huawei = listOf(
        page("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
        page("com.huawei.systemmanager", "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity"),
        page("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
    )

    /**
     * Another maker needs an entry here and nothing else. Google, Nokia and Sony have none: the way their phones come, only Android's own
     * battery setting counts.
     */
    private val all = listOf(
        Maker(
            "Samsung",
            pages = listOf(
                Intent("com.samsung.android.sm.ACTION_OPEN_CHECKABLE_LISTACTIVITY").setPackage("com.samsung.android.lool")
                    .putExtra("activity_type", 2), // the list of those that never sleep
                page("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
            ),
        ) { t("In Settings › Battery › Background usage limits, add Cuelet to “Never sleeping apps” or “Never auto sleeping apps”. Otherwise it may be put to sleep when you haven't opened it for some days.") },
        Maker("Xiaomi", "Redmi", "POCO", pages = listOf(page("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"))) {
            t("Turn on “Autostart” or “Background autostart” for Cuelet. In its App info, also set “Battery saver” to “No restrictions”.")
        },
        Maker(
            "OPPO", "realme", "OnePlus",
            pages = listOf(
                page("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                page("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
                page("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
                page("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"),
            ),
        ) { t("In Cuelet's App info, open “Battery usage” and turn on “Allow background activity” and “Allow auto launch”.") },
        Maker(
            "vivo", "iQOO",
            pages = listOf(
                page("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
                page("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
                page("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
            ),
        ) { t("Turn on “Autostart” for Cuelet. Then open Settings › Battery › “Background power consumption management” and choose “Don't restrict background power usage” for it.") },
        Maker("Huawei", pages = huawei) { appLaunch() },
        Maker(
            "Honor",
            pages = listOf(
                page("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                page("com.hihonor.systemmanager", "com.hihonor.systemmanager.appcontrol.activity.StartupAppControlActivity"),
            ) + huawei,
        ) { appLaunch() },
        Maker("TECNO", "Infinix", "itel", pages = listOf(page("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"))) {
            t("Turn on “Auto-start” for Cuelet, in the app Phone Master or in the settings under “Auto-start management”.")
        },
        Maker(
            "ASUS",
            pages = listOf(
                page("com.asus.mobilemanager", "com.asus.mobilemanager.autostart.AutoStartActivity"),
                page("com.asus.mobilemanager", "com.asus.mobilemanager.powersaver.PowerSaverSettings"),
                page("com.asus.mobilemanager", "com.asus.mobilemanager.MainActivity"),
            ),
        ) { t("In Settings › Battery › “Auto-start Manager”, allow Cuelet.") },
        Maker("Lenovo", pages = listOf(page("com.lenovo.security", "com.lenovo.security.purebackground.PureBackgroundActivity"))) {
            t("If there is an app called “Security” on this phone, turn on “Autostart” for Cuelet in it.")
        },
        Maker("Motorola", pages = listOf(Intent(Intent.ACTION_POWER_USAGE_SUMMARY))) {
            t("If there is “Background app use” or “Manage background apps” in Settings › Battery, choose “Always allow” for Cuelet there.")
        },
    )

    private fun appLaunch() =
        t("Find “App launch” in the phone's settings. Set Cuelet to “Manage manually” there and turn on all its switches, such as “Auto-launch” and “Run in background”.")

    /**
     * What the maker of this phone wants, with the name it goes by, or null if nothing is known. The brand counts first: Honor's older
     * phones say that Huawei made them.
     */
    fun find(brand: String = Build.BRAND, manufacturer: String = Build.MANUFACTURER): Pair<String, Maker>? {
        val known = all.flatMap { maker -> maker.names.map { it to maker } }
        return listOf(brand, manufacturer).firstNotNullOfOrNull { said -> known.find { (name, _) -> name.equals(said, ignoreCase = true) } }
    }

    /**
     * Whether someone ticked off what [Maker.todo] says, on this phone: some hand Cuelet's settings on to the next one, where nothing is done yet.
     * No app can ask the phone for that.
     */
    fun isDone(ctx: Context): Boolean = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(DONE_ON, null) == Build.MODEL

    fun done(ctx: Context, done: Boolean) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(DONE_ON, if (done) Build.MODEL else null).apply()
}
