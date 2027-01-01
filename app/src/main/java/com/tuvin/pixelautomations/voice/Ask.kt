package com.tuvin.pixelautomations.voice

import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import com.tuvin.pixelautomations.setup.t

/*
 * For what the rules don't understand: an AI app of the person's choice puts it into words that they do. Cuelet itself asks no one. It
 * hands the wish on like any shared text, and the answer comes back through the clipboard.
 */

/** What an answer may begin with. The rules understand each of these as it stands here, and a test makes sure of it. */
internal val whens = listOf(
    "Every day at 7:30 am", "Every weekday at 7:30 am", "Every Monday and Thursday at 6:00 pm", "At sunrise", "30 minutes before sunset",
    "When I get home", "When I leave work", "When I arrive at “the gym” between 5:00 pm and 9:00 pm",
    "When I plug in the charger", "When I unplug the charger", "When the battery falls below 20 percent", "When the battery rises above 80 percent",
    "When battery saver turns on", "When airplane mode turns off", "When Bluetooth connects to “JBL Flip”", "When Bluetooth disconnects from “JBL Flip”",
    "When I connect my headphones", "When I connect to the Wi-Fi “Home-5G”", "When I disconnect from the Wi-Fi “Home-5G”", "When Android Auto connects",
    "When I get a message", "When I get a message from “Dana”", "When I get a WhatsApp message from “Dana”", "When I get a message with the word “urgent”",
    "When I get an email from “Dana”", "When I get an email with the subject “invoice”", "When I get a notification from Instagram",
    "When I get a notification with the word “delivery”", "When my alarm goes off", "When I stop my alarm", "When I go to bed", "When I wake up",
    "When do not disturb turns on", "When I open YouTube", "When I close YouTube", "When I pay with my phone", "When the doorbell rings",
    "When a smoke alarm goes off", "When I start a workout", "When I finish a run", "When I scan an NFC tag",
    "Every hour", "Every 30 minutes between 9:00 am and 5:00 pm", "When someone calls me", "When “Dana” calls me", "When I miss a call", "When I miss a call from “Dana”",
    "When a call begins", "When a call ends", "When a calendar event begins", "When a calendar event ends", "10 minutes before a calendar event",
    "When a calendar event with the word “dentist” begins", "Tomorrow at 7:30 am", "The next time I get home",
)

/** The same for what it can do. */
internal val steps = listOf(
    "turn on Wi-Fi", "turn off Bluetooth", "turn on mobile data", "turn on airplane mode", "turn on the flashlight", "turn on do not disturb",
    "set the phone to vibrate", "set the phone to silent", "turn the ringer on", "set the media volume to 40 percent", "set the ringtone volume to 80 percent",
    "set the brightness to 30 percent", "open Spotify", "force-stop Instagram", "open the website example.com", "navigate home",
    "navigate to “10 Main Street”", "search the web for “pizza nearby”", "play music", "pause the music", "skip to the next song", "say “good morning”",
    "read the message out loud", "tell me my next calendar event", "tell me the time", "tell me the date", "tell me the battery level", "show a notification “take your pills”",
    "reply “I'll call you back”", "send a text to “Dana” saying “I'm on my way”", "send my location to “Dana”", "send my location to “Dana” on WhatsApp",
    "set an alarm for 6:45 am", "set a timer for 10 minutes", "wait 30 seconds", "vibrate", "lock the phone", "take a screenshot",
    "take a photo with the front camera", "record audio for 20 seconds", "copy “some text”", "run the shortcut “Good Night”", "turn on Wi-Fi for 10 minutes",
    "turn on dark mode", "turn on battery saver", "lock the screen rotation", "turn on auto-rotate", "set the screen to landscape", "keep the screen on",
    "turn off the screen after 2 minutes", "ring until I stop it", "hide the notification", "hide the notification for 1 hour",
    "turn on Wi-Fi only if the battery is above 30 percent", "turn on Wi-Fi only if I am at home", "turn on Wi-Fi only if it is between 8:00 am and 10:00 pm",
    "turn on Wi-Fi only if it is a weekday", "turn on Wi-Fi only if I am charging", "turn on Wi-Fi only if headphones are connected",
    "turn on Wi-Fi only if music is playing", "turn on Wi-Fi only if the phone is locked", "turn on Wi-Fi only if there is a calendar event now",
    "turn on Wi-Fi only if there is a calendar event with the word “vacation” today",
)

/** How to say that what was there before comes back. */
internal const val BACK = "Every day at 10:00 pm, turn on do not disturb, then put it back at 7:00 am"
internal const val BACK_AFTER = "When I get home, set the phone to vibrate, then put it back afterwards"
internal const val SAMPLE = "Every weekday at 7:30 am, turn on Wi-Fi, then say “Good morning”"

internal fun requestFor(wish: String): String = buildString {
    append("I use Cuelet, an app that makes my Android phone do things by itself. It understands only certain sentences. ")
    append("Put my wish into one sentence that it understands.\n\nMy wish: ").append(wish.trim())
    append("\n\nAnswer with that sentence in English and nothing else. First comes when it starts, then a comma, then what to do. Put “, then ” between two steps. ")
    append("If I didn't say when, leave that part out, and it starts with a tap. Use only the phrases below, with my times, numbers, names, places, apps and texts ")
    append("in place of theirs. Put names and texts in quotation marks, as I wrote them. Leave out what can't be said with these phrases.\n\nWhen it starts:\n")
    whens.forEach { append("- ").append(it).append('\n') }
    append("\nWhat to do:\n")
    steps.forEach { append("- ").append(it).append('\n') }
    append("\nExamples:\n")
    listOf(SAMPLE, BACK, BACK_AFTER).forEach { append("- ").append(it).append('\n') }
}

/** Lets the person choose an app for the [wish]. */
fun askAi(ctx: Context, wish: String) = try {
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, requestFor(wish)), t("Ask an AI App")))
} catch (_: ActivityNotFoundException) {
}

/** Makes a shortcut of the answer that was copied there. */
fun pasteAnswer(ctx: Context, telling: Telling) {
    val copied = ctx.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text ?: return
    telling.type(unwrapped(copied.toString()))
    if (telling.text.isNotEmpty()) telling.make()
}

/** Without the marks that an AI may put around the whole sentence. One at its end alone belongs to a text in it. */
internal fun unwrapped(answer: String): String {
    val marks = "\"“”„*`'"
    val inner = answer.trim().trimStart { it in marks }
    return inner.dropLast(inner.takeLastWhile { it in marks }.length.coerceAtMost(answer.trim().length - inner.length)).trim()
}
