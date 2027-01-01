package com.tuvin.pixelautomations.model

import com.tuvin.pixelautomations.setup.t

/** What the texts of a step can hold: something about what started the run, or about the phone at that moment. */
enum class Detail(val label: String) {
    SENDER("Sender"), MESSAGE("Message"), SUBJECT("Subject"), NOTICE("Notification text"), TITLE("Title"), TEXT("Text"), APP("App"), PLACE("Place"), NETWORK("Network"),
    DEVICE("Device"), TAG("NFC tag"), WORKOUT("Workout type"), CALLER("Caller"),
    BEGINS("Start time"), ENDS("End time"),

    // Known in every run
    TIME("Time"), DATE("Date"), BATTERY("Battery Level"), NEXT_EVENT("Next Event"), REASON("What started it");

    val always: Boolean get() = this >= TIME

    /** How it stands in a stored text. Nobody types these brackets, so what was written before 0.4.0 means what it did. */
    val mark: String get() = "⟦${name.lowercase()}⟧"

    /** Its name, as people see it in a text. */
    val shown: String get() = "[${t(label)}]"

    companion object {
        val marks = Regex(entries.joinToString("|") { it.mark })
        fun of(mark: String): Detail = entries.first { it.mark == mark }
    }
}

/** The text with the names of its details in place of their marks. */
fun String.shown(): String = Detail.marks.replace(this) { Detail.of(it.value).shown }

/** What the steps can learn from this trigger, apart from what is known in every run. */
fun Trigger.tells(): List<Detail> = when (this) {
    is Trigger.Message -> listOf(Detail.SENDER, Detail.MESSAGE, Detail.APP)
    is Trigger.Email -> listOf(Detail.SENDER, Detail.SUBJECT, Detail.APP)
    is Trigger.Transaction, is Trigger.SoundRecognition -> listOf(Detail.NOTICE)
    is Trigger.Notification -> listOf(Detail.TITLE, Detail.TEXT, Detail.APP)
    is Trigger.Call -> if (event.named) listOf(Detail.CALLER, Detail.APP) else emptyList()
    is Trigger.App -> listOf(Detail.APP)
    is Trigger.Arrive, is Trigger.Leave, is Trigger.BeforeCommute -> listOf(Detail.PLACE)
    is Trigger.WiFi -> listOf(Detail.NETWORK)
    is Trigger.Bluetooth -> listOf(Detail.DEVICE)
    is Trigger.Nfc -> listOf(Detail.TAG)
    is Trigger.Workout -> listOf(Detail.WORKOUT)
    is Trigger.Calendar -> listOf(Detail.TITLE, Detail.PLACE, Detail.BEGINS, Detail.ENDS)
    else -> emptyList()
}

/** The details that stand in the trigger itself, whatever happens. */
fun Trigger.known(): Map<Detail, String> = when (this) {
    is Trigger.Arrive -> mapOf(Detail.PLACE to place.label)
    is Trigger.Leave -> mapOf(Detail.PLACE to place.label)
    is Trigger.BeforeCommute -> mapOf(Detail.PLACE to destination.label)
    is Trigger.Nfc -> mapOf(Detail.TAG to name.ifBlank { t("NFC tag") })
    else -> emptyMap()
}

/** What a text becomes part of. That decides how a detail has to be written in it. */
enum class Into { TEXT, ADDRESS, JSON, FORM }

/** The step with [how] done to every text of it that can hold details. A phone number can't: whoever writes may not decide who gets a text. */
fun Action.texts(how: (String, Into) -> String): Action = when (this) {
    is Action.ShowNotification -> copy(title = how(title, Into.TEXT), body = how(body, Into.TEXT))
    is Action.Speak -> copy(text = how(text, Into.TEXT))
    is Action.CopyToClipboard -> copy(text = how(text, Into.TEXT))
    is Action.Reply -> copy(text = how(text, Into.TEXT))
    is Action.Ring -> copy(text = how(text, Into.TEXT))
    is Action.SendSms -> copy(body = how(body, Into.TEXT))
    is Action.SendLocation -> copy(note = how(note, Into.TEXT))
    is Action.SetAlarm -> copy(label = how(label, Into.TEXT))
    is Action.StartTimer -> copy(label = how(label, Into.TEXT))
    is Action.OpenUrl -> copy(url = how(url, Into.ADDRESS))
    is Action.Webhook -> copy(url = how(url, Into.ADDRESS), body = how(body, holds()))
    is Action.HomeAssistant -> copy(extraJson = how(extraJson, Into.JSON))
    else -> this
}

private fun Action.Webhook.holds(): Into = when {
    headers.lines().any { it.trim().startsWith("content-type", ignoreCase = true) && it.contains("urlencoded", ignoreCase = true) } -> Into.FORM
    body.trimStart().firstOrNull() in listOf('{', '[', '"') -> Into.JSON
    else -> Into.TEXT
}

/** The details in the texts of this step. */
fun Action.details(): Set<Detail> = buildSet {
    texts { text, _ -> text.also { Detail.marks.findAll(it).forEach { m -> add(Detail.of(m.value)) } } }
}

/** Whether a run means nothing without what started it. [all]: the saved automations, for those it runs. */
fun Automation.needsItsStart(all: List<Automation>): Boolean = everyStep(actions, all).any { step ->
    step is Action.Reply || step is Action.HideNotification || step.details().any { !it.always && it !in trigger.known() }
}

/** Where the part of a web address ends that says whose it is. No detail counts in there, or a message could choose the site. */
fun endOfHost(url: String): Int {
    val from = url.indexOf("://").let { if (it < 0) 0 else it + 3 }
    return url.indexOfAny(charArrayOf('/', '?', '#'), from).let { if (it < 0) url.length else it }
}
