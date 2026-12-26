package com.tuvin.pixelautomations.editor

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.Slot
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.flatten
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.Wish
import kotlin.reflect.KClass

/** One row below the trigger. [depth]: in how many branches it stands. */
sealed interface Line {
    val key: String
    val depth: Int

    /**
     * A step. Its [id] stays the same while it is changed or moved, so that it keeps its card on the screen. [inside]: the
     * name of the branch it stands in.
     */
    data class Step(val id: Int, val at: Path, val action: Action, override val depth: Int, val inside: String? = null) : Line {
        override val key get() = keyOf(id)
    }

    /** Where another branch of the step [of] begins, which has the number [id], or where the last one ends. [without]: the step with that branch taken away. */
    data class Mark(override val key: String, val text: String, val of: Action, override val depth: Int, val id: Int, val without: Action? = null) : Line

    /** The button at the end of a branch, which adds a step there. */
    data class Add(override val key: String, val at: Path, override val depth: Int) : Line

    companion object {
        fun keyOf(id: Int) = "step $id"
    }
}

/**
 * The steps as rows, from top to bottom. [ids] has a number for each of them, in the order of [flatten]. The branches of the
 * step [folded] are left out, because they travel with it while it is dragged.
 */
fun lines(actions: List<Action>, ids: List<Int>, folded: Int? = null): List<Line> = buildList {
    var next = 0
    fun walk(steps: List<Action>, branch: Path, hidden: Boolean, name: String? = null) {
        val depth = branch.size / 2
        steps.forEachIndexed { i, a ->
            val id = ids[next++]
            if (!hidden) add(Line.Step(id, branch + i, a, depth, name))
            val inside = hidden || id == folded
            a.branches.forEachIndexed { b, inner ->
                val title = if (a is Action.ChooseFromMenu) a.options[b].label else t("Otherwise").takeIf { b == 1 }
                if (!inside && title != null) add(Line.Mark("branch $id.$b", title, a, depth, id, a.without(b)))
                walk(inner, branch + i + b, inside, title ?: t("If"))
                if (!inside) add(Line.Add("add $id.$b", branch + i + b + inner.size, depth + 1))
            }
            if (!inside && a.branches.isNotEmpty()) add(Line.Mark("end $id", if (a is Action.If) t("End If") else t("End Menu"), a, depth, id))
        }
    }
    walk(actions, emptyList(), false)
}

/** The step after its branch [index] was taken away: a menu loses that button with its steps, and an If the steps after “Otherwise”. */
private fun Action.without(index: Int): Action? = when {
    this is Action.If && index == 1 && otherwise.isNotEmpty() -> copy(otherwise = emptyList())
    this is Action.ChooseFromMenu && options.size > 1 -> copy(options = options.filterIndexed { i, _ -> i != index })
    else -> null
}

/** A step without what stands in its branches. */
private fun Action.alone(): Action = when (this) {
    is Action.If -> copy(then = emptyList(), otherwise = emptyList())
    is Action.ChooseFromMenu -> copy(options = options.map { it.copy(actions = emptyList()) })
    else -> this
}

/**
 * The numbers of the steps [after] a change: a step that was there [before] keeps its number, also when it moved or was
 * changed, and a new one gets the next.
 */
fun follow(before: List<Action>, ids: List<Int>, after: List<Action>, next: () -> Int): List<Int> {
    val old = flatten(before).map { it.alone() }
    val new = flatten(after).map { it.alone() }
    val found = arrayOfNulls<Int>(new.size)
    val head = old.zip(new).takeWhile { (a, b) -> a == b }.size
    val tail = old.drop(head).asReversed().zip(new.drop(head).asReversed()).takeWhile { (a, b) -> a == b }.size
    repeat(head) { found[it] = ids[it] }
    repeat(tail) { found[new.size - 1 - it] = ids[old.size - 1 - it] }
    // In between: first those that only stand elsewhere now, then those that were changed where they stood.
    val left = (head until old.size - tail).toMutableList()
    fun match(same: (Action, Action) -> Boolean) {
        for (n in head until new.size - tail) {
            if (found[n] == null) left.firstOrNull { same(old[it], new[n]) }?.let { found[n] = ids[it]; left -= it }
        }
    }
    match { a, b -> a == b }
    match { a, b -> a::class == b::class }
    return found.map { it ?: next() }
}

/** How many steps come before the one at [at], counted with those in branches. */
private fun List<Action>.before(at: Path): Int {
    val above = flatten(take(at[0])).size
    if (at.size == 1) return above
    val branches = this[at[0]].branches
    return above + 1 + flatten(branches.take(at[1]).flatten()).size + branches[at[1]].before(at.drop(2))
}

/** The value that was just tapped: its field opens the keyboard. Every tap makes a new one. */
class Ready(private val slot: Slot) : Wish() {
    fun at(slot: Slot): Ready? = takeIf { it.slot == slot && !granted }
}

fun Ready?.at(slot: Slot): Ready? = this?.at(slot)

/** The card with this number is to come into sight, once. */
class Goal(val id: Int) : Wish()

/** The search for the place that sunrise and sunset need. It goes on while the trigger's card is folded or out of sight. */
@Stable
class SunSearch {
    var going by mutableStateOf(false)
    var failed by mutableStateOf(false)
}

/**
 * An automation in the editor: the draft with its undo steps, which card is unfolded, and what is being dragged. [base] is
 * the saved automation it started from, if any. [numbers]: those its steps had before Android ended the app. [onChange] is
 * called after every change of the draft.
 */
@Stable
class Editing(val base: Automation?, draft: Draft, numbers: List<Int> = emptyList(), private val onChange: () -> Unit = {}) {
    private var history by mutableStateOf(History(draft))
    private var ids by mutableStateOf(flatten(draft.actions).indices.toList().let { fresh -> numbers.takeIf { it.distinct().size == fresh.size } ?: fresh })
    private var count = (ids.maxOrNull() ?: -1) + 1

    val draft: Draft get() = history.now
    /** While a step hangs on the finger, its number is already where it would go, but the draft isn't changed yet. */
    val kept: Kept get() = Kept(draft, base, if (carried == null) ids else emptyList())
    /** The triggers it has had, the saved one first and that of now last. */
    val triggers: List<Trigger> get() = (listOf(base?.trigger) + history.past.map { it.trigger } + draft.trigger).filterNotNull()
    /** The conditions that an If has had, by the number of its step. */
    val conditions = mutableMapOf<Int, MutableMap<KClass<out Condition>, Condition>>()
    val canUndo: Boolean get() = history.canUndo
    val canRedo: Boolean get() = history.canRedo

    /** The card that shows its settings: a step's number, [TRIGGER], or null. */
    var open by mutableStateOf<Int?>(null)
        private set
    var ready by mutableStateOf<Ready?>(null)
        private set

    /** The card that was added or lacks something just now. */
    var goal by mutableStateOf<Goal?>(null)
        private set

    /** From the moment Done or Run found something missing, all that is missing is marked in red. */
    var strict by mutableStateOf(false)

    val sun = SunSearch()

    /** “Allow” was the answer to the question at the end: the page closes once nothing new is missing, unless something is changed again. */
    var leaving by mutableStateOf(false)

    var dragged by mutableStateOf<Int?>(null)
        private set
    private var carried by mutableStateOf<List<Action>?>(null)

    /** The steps as the page shows them: while one is dragged, with that one where it would land. */
    val lines: List<Line> get() = lines(carried ?: draft.actions, ids, dragged)

    fun unfold(id: Int?, at: Slot? = null) {
        open = id
        ready = at?.let(::Ready)
    }

    /** Marks all that is missing, and opens the card with [gap]. */
    fun show(gap: Gap) {
        strict = true
        val id = (if (gap.at.isEmpty()) TRIGGER else idOf(gap.at)) ?: return
        unfold(id, gap.slot)
        goal = Goal(id)
    }

    /** Changes the draft as it is now: the page may still show an older one, and a search may end much later. */
    fun edit(how: Draft.() -> Draft) = go { edit(now.how(), now()) }
    fun undo() = go { undo() }
    fun redo() = go { redo() }

    /**
     * The phone found out where it is, for sunrise or sunset. In place of another location it can be undone like any change.
     * One that was missing is only filled in: that is no change for Undo, and a step on the finger stays there.
     */
    fun located(lat: Double, lng: Double) {
        fun Draft.sun() = (trigger as? Trigger.TimeOfDay)?.takeIf { it.solar != null }
        fun Draft.here() = sun()?.let { copy(trigger = it.copy(lat = lat, lng = lng)) } ?: this
        if (draft.sun()?.lat != null) return edit { here() }
        history = history.everywhere { if (sun()?.lat == null) here() else this }
        onChange()
    }

    private fun go(how: History.() -> History) {
        drop() // another finger may be moving a step
        val to = history.how()
        ids = follow(draft.actions, ids, to.now.actions) { count++ }
        history = to
        leaving = false
        onChange()
    }

    /** Adds [step] at [at], or at the end if there is no such place any more, and unfolds it if something is to be filled in or chosen. Gives its number, which is the new [goal]. */
    fun add(at: Path, step: Action): Int {
        drop()
        val to = at.takeIf { it in draft.actions.places() } ?: listOf(draft.actions.size)
        edit { copy(actions = actions.insert(to, step)) }
        val id = ids[draft.actions.before(to)]
        val slot = step.missing().firstOrNull()?.first
        unfold(id.takeIf { slot != null || step.branches.isNotEmpty() }, slot)
        goal = Goal(id)
        return id
    }

    /** Puts the same step once more right behind the step [id]. */
    fun duplicate(id: Int) = at(id) { insert(it.dropLast(1) + (it.last() + 1), step(it)!!) }

    fun change(id: Int, step: Action) = at(id) { withStep(it, step) }
    fun remove(id: Int) = at(id) { without(it) }

    /** Changes the steps [how], given where the step [id] stands. If it is gone, nothing happens: a second tap can come before its card goes. */
    private fun at(id: Int, how: List<Action>.(Path) -> List<Action>) {
        drop()
        val at = place(draft.actions, id) ?: return
        edit { copy(actions = actions.how(at)) }
    }

    /** The number of the step at [at]. */
    fun idOf(at: Path): Int? = lines(draft.actions, ids).firstNotNullOfOrNull { line -> (line as? Line.Step)?.takeIf { it.at == at }?.id }

    private fun place(steps: List<Action>, id: Int): Path? = lines(steps, ids).firstNotNullOfOrNull { line -> (line as? Line.Step)?.takeIf { it.id == id }?.at }

    fun canMove(at: Path, by: Int): Boolean = draft.actions.move(at, by) != null

    /** Moves a step one place up (-1) or down (1). */
    fun move(id: Int, by: Int): Boolean {
        drop()
        val (steps, order) = moved(draft.actions, id, by) ?: return false
        ids = order
        settle(steps)
        return true
    }

    /** The same, but only among the steps beside it, not into or out of a branch. */
    fun shift(id: Int, by: Int) = at(id) { from ->
        val to = from.dropLast(1) + (from.last() + by)
        if (step(to) == null) this else without(from).insert(to, step(from)!!)
    }

    fun lift(id: Int) {
        drop() // another finger may be moving one already
        if (open == id) unfold(null)
        carried = draft.actions
        dragged = id
    }

    /** The dragged step goes one place up (-1) or down (1). */
    fun drag(by: Int) {
        val (steps, order) = moved(carried ?: return, dragged ?: return, by) ?: return
        ids = order
        carried = steps
    }

    /**
     * The rows that the dragged step would pass with [drag]; none at the end of the road. Those next to it that are on its
     * other side then: how many that are depends on where a branch begins or ends.
     */
    fun passed(by: Int): List<Line> {
        val (steps, order) = moved(carried ?: return emptyList(), dragged ?: return emptyList(), by) ?: return emptyList()
        val key = Line.keyOf(dragged!!)
        val now = lines
        val then = lines(steps, order, dragged).map { it.key }
        val from = now.indexOfFirst { it.key == key }
        val to = then.indexOf(key)
        return if (by < 0) then.drop(to + 1).toSet().let { below -> now.take(from).takeLastWhile { it.key in below } }
        else then.take(to).toSet().let { above -> now.drop(from + 1).takeWhile { it.key in above } }
    }

    fun drop() {
        val steps = carried
        dragged = null
        carried = null
        if (steps != null && steps != draft.actions) settle(steps)
    }

    /** [steps] with one of them moved, and their numbers: its own and those in its branches go with it. */
    private fun moved(steps: List<Action>, id: Int, by: Int): Pair<List<Action>, List<Int>>? {
        val at = place(steps, id) ?: return null
        val (after, to) = steps.move(at, by) ?: return null
        val from = steps.before(at)
        val with = ids.subList(from, from + flatten(listOfNotNull(steps.step(at))).size).toList()
        return after to (ids - with.toSet()).toMutableList().apply { addAll(after.before(to), with) }
    }

    private fun settle(steps: List<Action>) {
        history = history.edit(draft.copy(actions = steps), now())
        leaving = false
        onChange()
    }

    private fun now() = System.nanoTime() / 1_000_000

    companion object {
        /** Stands for the trigger's card where others have the number of their step. */
        const val TRIGGER = -1
    }
}
