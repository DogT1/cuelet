package com.tuvin.pixelautomations.editor

import com.tuvin.pixelautomations.actions.Afterwards
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.AutomationJson
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.Detail
import com.tuvin.pixelautomations.model.PutBack
import com.tuvin.pixelautomations.model.RunMode
import com.tuvin.pixelautomations.model.SendVia
import com.tuvin.pixelautomations.model.Slot
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.end
import com.tuvin.pixelautomations.model.endOfHost
import com.tuvin.pixelautomations.model.everyStep
import com.tuvin.pixelautomations.model.flatten
import com.tuvin.pixelautomations.model.label
import com.tuvin.pixelautomations.model.tells
import com.tuvin.pixelautomations.model.titleFor
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.bare
import com.tuvin.pixelautomations.setup.t
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** An automation while it is being made or changed. Unlike an [Automation] it may still lack something: see [gaps]. */
@Serializable
data class Draft(
    val id: Long = 0,
    val name: String = "",
    val enabled: Boolean = true,
    val trigger: Trigger? = null,
    val actions: List<Action> = emptyList(),
    val runMode: RunMode = RunMode.AFTER_CONFIRMATION,
    val notifyWhenRun: Boolean = false,
    val color: String? = null,
    val symbol: String? = null,
    val once: Boolean = false,
    val putBack: PutBack? = null,
) {
    val title: String get() = name.ifBlank { titleFor(trigger, actions, once) }

    fun build() = Automation(id, name.trim(), enabled, trigger ?: Trigger.Manual, actions, runMode, notifyWhenRun, color, symbol, once, putBack)

    companion object {
        fun of(a: Automation) =
            Draft(a.id, a.name, a.enabled, a.trigger.takeIf { it != Trigger.Manual }, a.actions, a.runMode, a.notifyWhenRun, a.color, a.symbol, a.once, a.putBack)
    }
}

/**
 * What stands below “Put It Back Afterwards”: when, and what of it. Null where that isn't offered, because nothing ends the trigger or no step
 * changes anything that can go back. Once it is on, it also names what only goes back while Shizuku is running. [others]: the saved automations,
 * which the steps may run.
 */
fun Draft.backNote(others: List<Automation>): String? {
    val end = trigger?.end((putBack ?: PutBack()).minute) ?: return null
    val (goes, stays) = Afterwards.of(trigger, everyStep(actions, others)).partition { it.can() }
    val what = goes.joinToString { it.name() }
    val back = when {
        goes.isEmpty() -> null
        end is Trigger.TimeOfDay -> t("At %s, this goes back to how it was: %s. What you change yourself meanwhile stays.", Clock.text(end.hour, end.minute), what)
        else -> t("“%s”, this goes back to how it was: %s. What you change yourself meanwhile stays.", end.label(), what)
    }
    val not = if (putBack == null || stays.isEmpty()) null else t("This goes back only while Shizuku is running: %s", stays.joinToString { it.name() })
    return listOfNotNull(back, not).joinToString("\n").ifEmpty { null }
}

/** What stands below “Only Once”. [back]: the [backNote], if there is one. */
fun Draft.onceNote(back: String?): String =
    t(if (back != null && putBack != null) "It turns itself off once everything is back." else "After it has run, it turns itself off.")

/**
 * What stays on the phone while an automation is being edited. [base]: the saved one it started from, if any. [ids]: the
 * numbers of the steps, with those in branches. A contact that is being picked finds its step by that.
 */
@Serializable
data class Kept(val draft: Draft, val base: Automation? = null, val ids: List<Int> = emptyList()) {
    /** False while there is nothing to lose: a saved automation as it was, or a new one with only its trigger's kind and a colour. */
    val changed: Boolean
        get() = if (base != null) draft != Draft.of(base) else draft != Draft(trigger = draft.trigger, color = draft.color) || !draft.trigger.isFresh()

    private fun Trigger?.isFresh() = when (this) {
        null -> true
        is Trigger.Message -> this == Trigger.Message(apps = apps)
        else -> this == Kind.of(this)?.make("")
    }
}

// ---- Steps and the branches they stand in ----

/**
 * Where a step stands: [3] is the fourth step, [3, 0, 1] the second one in the first branch of the fourth. An If has the
 * branches Then and Otherwise, a menu one for each button. The path of a branch is one shorter; [] is the automation itself.
 */
typealias Path = List<Int>

val Action.branches: List<List<Action>>
    get() = when (this) {
        is Action.If -> listOf(then, otherwise)
        is Action.ChooseFromMenu -> options.map { it.actions }
        else -> emptyList()
    }

private fun Action.withBranch(index: Int, steps: List<Action>): Action = when (this) {
    is Action.If -> if (index == 0) copy(then = steps) else copy(otherwise = steps)
    is Action.ChooseFromMenu -> copy(options = options.mapIndexed { i, o -> if (i == index) o.copy(actions = steps) else o })
    else -> this
}

fun List<Action>.branch(at: Path): List<Action> =
    if (at.isEmpty()) this else getOrNull(at[0])?.branches?.getOrNull(at[1])?.branch(at.drop(2)).orEmpty()

private fun List<Action>.withBranch(at: Path, steps: List<Action>): List<Action> =
    if (at.isEmpty()) steps
    else mapIndexed { i, a -> if (i == at[0]) a.withBranch(at[1], a.branches[at[1]].withBranch(at.drop(2), steps)) else a }

private fun List<Action>.change(at: Path, how: MutableList<Action>.(Int) -> Unit): List<Action> {
    val branch = at.dropLast(1)
    return withBranch(branch, branch(branch).toMutableList().apply { how(at.last()) })
}

fun List<Action>.step(at: Path): Action? = branch(at.dropLast(1)).getOrNull(at.last())
fun List<Action>.withStep(at: Path, step: Action): List<Action> = change(at) { this[it] = step }
fun List<Action>.insert(at: Path, step: Action): List<Action> = change(at) { add(it, step) }
fun List<Action>.without(at: Path): List<Action> = change(at) { removeAt(it) }

/** All steps, those in branches too, changed by [how]. */
fun List<Action>.eachStep(how: (Action) -> Action): List<Action> = map { step ->
    val done = how(step)
    done.branches.foldIndexed(done) { i, a, steps -> a.withBranch(i, steps.eachStep(how)) }
}

/** What a step that runs one of these calls it now. [title]: what one is called. */
fun List<Automation>.currentNames(title: (Automation) -> String = { it.title }): Map<Long, String> {
    var names = associate { it.id to "…" }
    // One without a name is called by its first step, which may run another one without a name.
    repeat(2) { names = associate { it.id to title(it.withNames(names)).bare() } }
    return names
}

/** The same automations, with the name that one has now wherever another one runs it. */
fun List<Automation>.withCurrentNames(title: (Automation) -> String = { it.title }): List<Automation> =
    currentNames(title).let { names -> map { it.withNames(names) } }

private fun Automation.withNames(names: Map<Long, String>) =
    copy(actions = actions.eachStep { if (it is Action.RunAutomation) it.copy(name = names[it.automationId] ?: it.name) else it })

/** A menu waits for a tap, which only works outside of an If or another menu. */
fun Action.fits(at: Path): Boolean = at.size == 1 || flatten(listOf(this)).none { it is Action.ChooseFromMenu }

/** Every place where a step can stand, from top to bottom. */
fun List<Action>.places(branch: Path = emptyList()): List<Path> = buildList {
    add(branch + 0)
    this@places.forEachIndexed { i, a ->
        a.branches.forEachIndexed { b, steps -> addAll(steps.places(branch + i + b)) }
        add(branch + (i + 1))
    }
}

/**
 * Moves the step at [at] one place up (-1) or down (1), into and out of the branches it passes. Gives the new steps and
 * where the step stands now, or null at the end of the road.
 */
fun List<Action>.move(at: Path, by: Int): Pair<List<Action>, Path>? {
    val step = step(at) ?: return null
    val rest = without(at)
    val free = rest.places().filter(step::fits)
    val to = free.getOrNull(free.indexOf(at) + by) ?: return null
    return rest.insert(to, step) to to
}

// ---- Details for the steps' texts ----

/**
 * What the steps' texts can hold: what the trigger tells, and what is known in every run. One without a trigger may be run by
 * [others], and then it gets what theirs tell.
 */
fun Draft.details(others: List<Automation>): List<List<Detail>> {
    val from = if (trigger != null) listOf(trigger) else others.filter { other ->
        val runs = mutableSetOf<Long>()
        everyStep(other.actions, others, runs)
        id != 0L && id in runs
    }.map { it.trigger }
    return listOf(from.flatMap { it.tells() }.distinct(), Detail.entries.filter { it.always }).filter { it.isNotEmpty() }
}

// ---- What is still missing ----

/** Something an automation can't do without. [at]: the step, or the empty path for the trigger. [slot]: the value. */
data class Gap(val at: Path, val slot: Slot?, val text: String)

/** Everything that is still missing, from top to bottom. [others]: the saved automations, for the ones this one runs. */
fun Draft.gaps(others: List<Automation>): List<Gap> = buildList {
    trigger?.missing()?.forEach { (slot, text) -> add(Gap(emptyList(), slot, text)) }
    if (actions.isEmpty()) add(Gap(listOf(0), null, t("Add at least one action")))
    fun look(steps: List<Action>, branch: Path) {
        steps.forEachIndexed { i, a ->
            a.missing().forEach { (slot, text) -> add(Gap(branch + i, slot, text)) }
            if (a is Action.RunAutomation && a.automationId != 0L) {
                val other = others.firstOrNull { it.id == a.automationId }
                val text = when {
                    other == null -> t("That shortcut is gone. Choose another")
                    other.actions.any { it is Action.ChooseFromMenu } ->
                        t("Choose from Menu only works directly in the shortcut you start, not inside If or another shortcut")
                    else -> null
                }
                if (text != null) add(Gap(branch + i, Slot.AUTOMATION, text))
            }
            a.branches.forEachIndexed { b, inner -> look(inner, branch + i + b) }
        }
    }
    look(actions, emptyList())
}

/** What a saved automation still lacks. [all]: the saved ones, with itself or without. */
fun Automation.gaps(all: List<Automation>): List<Gap> = Draft.of(this).gaps(all.filter { it.id != id })

private fun MutableList<Pair<Slot, String>>.need(there: Boolean, slot: Slot, text: String) {
    if (!there) add(slot to text)
}

fun Trigger.missing(): List<Pair<Slot, String>> = buildList {
    when (val trigger = this@missing) {
        is Trigger.TimeOfDay -> need(trigger.solar == null || trigger.lat != null, Slot.PLACE, t("Set the location for sunrise and sunset"))
        is Trigger.Arrive -> need(trigger.place.isSet, Slot.PLACE, t("Choose a place"))
        is Trigger.Leave -> need(trigger.place.isSet, Slot.PLACE, t("Choose a place"))
        is Trigger.BeforeCommute -> {
            need(trigger.origin.isSet, Slot.PLACE, t("Choose where you leave from"))
            need(trigger.destination.isSet, Slot.DESTINATION, t("Choose where you go"))
        }
        is Trigger.Email -> need(trigger.apps.isNotEmpty(), Slot.APPS, t("Choose an app"))
        is Trigger.Message -> need(trigger.apps.isNotEmpty(), Slot.APPS, t("Choose an app"))
        is Trigger.App -> need(trigger.apps.isNotEmpty(), Slot.APPS, t("Choose an app"))
        is Trigger.Notification -> {
            need(trigger.any || trigger.apps.isNotEmpty(), Slot.APPS, t("Choose an app"))
            need(!trigger.any || trigger.contains.isNotBlank(), Slot.WORDS, t("Type a word, or every notification would start it"))
        }
        is Trigger.Nfc -> need(trigger.tagId.isNotBlank(), Slot.TAG, t("Scan a tag"))
        else -> {}
    }
}

private fun Condition.missing(): List<Pair<Slot, String>> = buildList {
    when (val c = this@missing) {
        is Condition.WifiIs -> need(c.ssid.isNotBlank(), Slot.NETWORK, t("Type the network's name"))
        is Condition.AtPlace -> need(c.place?.isSet == true, Slot.PLACE, t("Choose a place"))
        is Condition.AppInFront -> need(c.app.pkg.isNotBlank(), Slot.APPS, t("Choose an app"))
        is Condition.Weekday -> need(c.days.isNotEmpty(), Slot.DAYS, t("Choose a day"))
        else -> {}
    }
}

private fun ownHost(url: String) = Detail.marks !in url.take(endOfHost(url))

/** What this step itself lacks; the steps in its branches are asked one by one. */
fun Action.missing(): List<Pair<Slot, String>> = buildList {
    when (val a = this@missing) {
        is Action.ShowNotification -> need(a.title.isNotBlank(), Slot.TEXT, t("Type a title"))
        is Action.OpenApp -> need(a.app.pkg.isNotBlank(), Slot.APPS, t("Choose an app"))
        is Action.ForceStop -> need(a.app.pkg.isNotBlank(), Slot.APPS, t("Choose an app"))
        is Action.OpenUrl -> {
            need(a.url.contains("://") && a.url.substringAfter("://").isNotBlank(), Slot.URL, t("Type a web address"))
            need(ownHost(a.url), Slot.URL, t("Details can only be in the part after the site's name"))
        }
        is Action.Webhook -> {
            need(a.url.startsWith("http", ignoreCase = true) && a.url.substringAfter("://", "").isNotBlank(), Slot.URL, t("Type a web address"))
            need(ownHost(a.url), Slot.URL, t("Details can only be in the part after the site's name"))
        }
        is Action.HomeAssistant -> need(a.service.contains('.'), Slot.SERVICE, t("Type a service, such as light.turn_on"))
        is Action.Speak -> need(a.text.isNotBlank(), Slot.TEXT, t("Type what to say"))
        is Action.Reply -> need(a.text.isNotBlank(), Slot.TEXT, t("Type a text"))
        is Action.CopyToClipboard -> need(a.text.isNotEmpty(), Slot.TEXT, t("Type a text"))
        is Action.RunAutomation -> need(a.automationId != 0L, Slot.AUTOMATION, t("Choose a shortcut"))
        is Action.If -> addAll(a.condition.missing())
        is Action.ChooseFromMenu -> need(a.options.size in 1..3 && a.options.all { it.label.isNotBlank() }, Slot.CHOICES, t("Name one to three buttons"))
        is Action.CapturePhoto -> need(a.front || a.back, Slot.CAMERA, t("Choose a camera"))
        is Action.SendSms -> {
            need(a.to.isNotBlank(), Slot.PHONE, t("Type a phone number"))
            need(a.body.isNotBlank() || a.includeLocation, Slot.TEXT, t("Type a text"))
        }
        // Telegram's own list asks which chat it goes to.
        is Action.SendLocation -> need(a.to.isNotBlank() || a.via == SendVia.TELEGRAM, Slot.CONTACT, t("Choose a contact"))
        else -> {}
    }
}

/** Whether a step has what it needs to run, with the steps in its branches. */
fun Action.isComplete(): Boolean = missing().isEmpty() && branches.flatten().all { it.isComplete() }

// ---- Undo and redo ----

/** The draft with what came before and after it. Typing a word or dragging a slider counts as one change. */
class History private constructor(
    val now: Draft, val past: List<Draft>, private val future: List<Draft>, private val typed: String?, private val at: Long,
) {
    constructor(draft: Draft) : this(draft, emptyList(), emptyList(), null, 0)

    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()

    /** [time] in milliseconds, from any clock that only goes forward. */
    fun edit(next: Draft, time: Long): History {
        if (next == now) return this
        val place = typedAt(now, next)
        val goesOn = place != null && place == typed && time - at < PAUSE
        return History(next, if (goesOn) past else (past + now).takeLast(MOST), emptyList(), place, time)
    }

    /** The same with [how] done to every one of the drafts: nothing that could be undone. */
    fun everywhere(how: Draft.() -> Draft) = History(now.how(), past.map(how), future.map(how), typed, at)

    fun undo(): History = if (past.isEmpty()) this else History(past.last(), past.dropLast(1), listOf(now) + future, null, 0)
    fun redo(): History = if (future.isEmpty()) this else History(future.first(), past + now, future.drop(1), null, 0)

    private companion object {
        const val PAUSE = 2_000L
        const val MOST = 100
    }
}

private class Change(val at: String, val old: JsonPrimitive, val new: JsonPrimitive)

/** The values in which two drafts differ. A null among them: something was added, removed or replaced as a whole. */
private fun changes(old: JsonElement, new: JsonElement, at: String = ""): List<Change?> = when {
    old == new -> emptyList()
    old is JsonObject && new is JsonObject && old.keys == new.keys -> old.keys.flatMap { changes(old.getValue(it), new.getValue(it), "$at/$it") }
    // A list of words, such as the senders, is typed in one field.
    old is JsonArray && new is JsonArray && (old + new).all { it is JsonPrimitive && it.isString } ->
        listOf(Change(at, JsonPrimitive(old.words()), JsonPrimitive(new.words())))
    old is JsonArray && new is JsonArray && old.size == new.size -> old.indices.flatMap { changes(old[it], new[it], "$at/$it") }
    old is JsonPrimitive && new is JsonPrimitive -> listOf(Change(at, old, new))
    else -> listOf(null)
}

private fun JsonArray.words() = joinToString(",") { (it as JsonPrimitive).content }

/** Where [new] differs from [old] if it is one number, or one text with letters added or taken away; else null. */
private fun typedAt(old: Draft, new: Draft): String? {
    fun json(d: Draft) = AutomationJson.json.encodeToJsonElement(Draft.serializer(), d)
    val change = changes(json(old), json(new)).singleOrNull() ?: return null
    if (!change.old.isString || !change.new.isString) return change.at.takeIf { change.new.content.toDoubleOrNull() != null }
    val (short, long) = listOf(change.old.content, change.new.content).sortedBy(String::length)
    val start = short.commonPrefixWith(long).length
    return change.at.takeIf { long.length > short.length && long.endsWith(short.substring(start)) }
}
