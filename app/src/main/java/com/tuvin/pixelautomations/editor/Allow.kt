package com.tuvin.pixelautomations.editor

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.tuvin.pixelautomations.actions.ShizukuShell
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.ActionRow
import com.tuvin.pixelautomations.ui.Group
import com.tuvin.pixelautomations.ui.NoteRow

/** The page of Android's settings where [permission] can be given or taken away. */
fun openSettings(ctx: Context, permission: String) {
    // Fall back to the main Settings screen rather than crash if a page is refused.
    runCatching { ctx.startActivity(Permissions.settingsIntent(ctx, permission)) }
        .onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_SETTINGS)) } }
}

/**
 * Asks for the missing permissions it is given: Android's pop-ups first. If they bring nothing new, on to the Settings
 * page for what can still be allowed. [onAnswer] is called after the pop-ups.
 */
@Composable
fun rememberAllow(onAnswer: () -> Unit): (List<String>) -> Unit {
    val ctx = LocalContext.current
    val activity = LocalActivity.current
    val answered by rememberUpdatedState(onAnswer)
    var afterPopUps by remember { mutableStateOf<(Map<String, Boolean>) -> Unit>({}) }
    val popUp = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        answered()
        afterPopUps(answers)
    }
    return { missing ->
        val special = missing.firstOrNull(Permissions::isSpecial)
        val popUps = Permissions.nextPopUps(missing)
        if (popUps.isEmpty()) {
            special?.let { openSettings(ctx, it) }
        } else {
            // False once refused for good, but also before the first pop-up: hence a look before and after.
            fun canAsk() = popUps.any { activity?.shouldShowRequestPermissionRationale(it) == true }
            val couldAsk = canAsk()
            val before = popUps.filter { Permissions.granted(ctx, it) }.toSet()
            afterPopUps = { answers ->
                Permissions.settingsAfter(answers, before, special, stillAsks = couldAsk || canAsk())?.let { openSettings(ctx, it) }
            }
            popUp.launch(popUps.toTypedArray())
        }
    }
}

/** Where to find the switch, for the permissions that Android hides well. */
fun helpFor(permission: String): String? = when {
    permission == Permissions.ACCESSIBILITY ->
        t("In Accessibility, open “Cuelet: App trigger” (under Downloaded apps) and turn it on. If it's greyed out: App info › ⋮ › Allow restricted settings, then try again.")
    permission == Permissions.NOTIFICATION_ACCESS ->
        t("On the page that opens, turn on notification access for Cuelet. If the switch is greyed out: App info › ⋮ › Allow restricted settings, then try again.")
    // Since Android 15 this also holds for texts, if the app was installed from a downloaded file.
    permission == Permissions.SEND_SMS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM ->
        t("If Android says the app was denied access to SMS: App info › ⋮ › Allow restricted settings, then try again.")
    permission == Permissions.CALENDAR -> t("Android gives it for all calendars on the phone at once. Cuelet only reads them.")
    permission == Permissions.SHIZUKU && !ShizukuShell.available() ->
        t("Open the Shizuku app and start it first (needed again after each reboot), then tap Allow.")
    else -> null
}

/** What an automation still needs from the phone, one row for each: a tap asks for it. */
@Composable
fun SetupCard(missing: List<String>, lost: List<String>, onConnections: () -> Unit, onAnswer: () -> Unit) {
    val allow = rememberAllow(onAnswer)
    // An address or a token is typed in the app itself: there is nothing to allow.
    val here = missing.all(Permissions::isInApp)
    Group(
        title = t("Needs setup"),
        note = if (missing.isEmpty()) null else if (here) t("Tap to set it up. Until then it can't do its job.") else t("Tap to allow. Until then it can't do its job."),
    ) {
        missing.forEach { permission ->
            ActionRow(Permissions.describe(permission), Icons.Rounded.ErrorOutline, helpFor(permission)) {
                when {
                    Permissions.isInApp(permission) -> onConnections()
                    permission == Permissions.SHIZUKU -> ShizukuShell.requestPermission()
                    // Android wants location while using the app before it offers “all the time”.
                    permission == Permissions.BACKGROUND_LOCATION -> allow(missing.filter { it == Permissions.FINE_LOCATION }.ifEmpty { listOf(permission) })
                    else -> allow(listOf(permission))
                }
            }
        }
        if (lost.isNotEmpty()) NoteRow(t("“%s” isn't on this phone.", lost.joinToString()), color = MaterialTheme.colorScheme.error)
    }
}
