package com.tuvin.pixelautomations.actions

import com.tuvin.pixelautomations.setup.t

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import android.telephony.SmsManager
import com.tuvin.pixelautomations.setup.Permissions
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/** Sending for the Send SMS action. */
object Sms {
    /**
     * Sends [body] to [to], splitting it into parts if it's long, and waits for the phone to report each part as sent.
     * Throws with the reason if one wasn't. Needs the SEND_SMS permission.
     */
    suspend fun send(ctx: Context, to: String, body: String) {
        check(Permissions.granted(ctx, Permissions.SEND_SMS)) { t("%s permission is off", Permissions.describe(Permissions.SEND_SMS)) }
        val manager = ctx.getSystemService(SmsManager::class.java) ?: error(t("This phone can't send texts"))
        val parts = manager.divideMessage(body)
        val reports = Channel<Int>(Channel.UNLIMITED)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) { reports.trySend(resultCode) }
        }
        val action = "${ctx.packageName}.SMS_SENT.${UUID.randomUUID()}" // its own, so a late report can't be mistaken
        ctx.registerReceiver(receiver, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
        try {
            val sent = PendingIntent.getBroadcast(ctx, 0, Intent(action).setPackage(ctx.packageName), PendingIntent.FLAG_IMMUTABLE)
            if (parts.size <= 1) {
                manager.sendTextMessage(to, null, body, sent, null)
            } else {
                manager.sendMultipartTextMessage(to, null, parts, ArrayList(parts.map { sent }), null)
            }
            // The text is on its way now. A run that is stopped here still has to say what became of it.
            withContext(NonCancellable) {
                withTimeoutOrNull(30_000) {
                    repeat(maxOf(parts.size, 1)) {
                        val code = reports.receive()
                        check(code == Activity.RESULT_OK) { reason(ctx, code) }
                    }
                }
            } ?: error(t("Text not confirmed: the phone didn't say whether it was sent"))
        } finally {
            ctx.unregisterReceiver(receiver)
        }
    }

    private fun reason(ctx: Context, code: Int): String = when {
        Settings.Global.getInt(ctx.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1 -> t("Text not sent: airplane mode is on")
        code in NO_SIGNAL -> t("Text not sent: no mobile signal")
        code == SmsManager.RESULT_NO_DEFAULT_SMS_APP -> t("Text not sent: no SIM, or no SIM chosen for texts")
        else -> t("Text not sent (error %d)", code)
    }

    private val NO_SIGNAL = setOf(
        SmsManager.RESULT_ERROR_NO_SERVICE, SmsManager.RESULT_ERROR_RADIO_OFF, SmsManager.RESULT_RADIO_NOT_AVAILABLE,
    )
}
