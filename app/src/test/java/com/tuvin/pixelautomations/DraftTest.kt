package com.tuvin.pixelautomations

import com.tuvin.pixelautomations.editor.Draft
import com.tuvin.pixelautomations.editor.Editing
import com.tuvin.pixelautomations.editor.Gap
import com.tuvin.pixelautomations.editor.History
import com.tuvin.pixelautomations.editor.Kept
import com.tuvin.pixelautomations.editor.Kind
import com.tuvin.pixelautomations.editor.Line
import com.tuvin.pixelautomations.editor.Path
import com.tuvin.pixelautomations.editor.actionCatalog
import com.tuvin.pixelautomations.editor.branches
import com.tuvin.pixelautomations.editor.conditionCatalog
import com.tuvin.pixelautomations.editor.eachStep
import com.tuvin.pixelautomations.editor.fits
import com.tuvin.pixelautomations.editor.gaps
import com.tuvin.pixelautomations.editor.insert
import com.tuvin.pixelautomations.editor.isComplete
import com.tuvin.pixelautomations.editor.lines
import com.tuvin.pixelautomations.editor.make
import com.tuvin.pixelautomations.editor.move
import com.tuvin.pixelautomations.editor.step
import com.tuvin.pixelautomations.editor.withStep
import com.tuvin.pixelautomations.editor.without
import com.tuvin.pixelautomations.editor.missing
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Apps
import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.AutomationJson
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.MenuOption
import com.tuvin.pixelautomations.model.Place
import com.tuvin.pixelautomations.model.PutBack
import com.tuvin.pixelautomations.model.RunMode
import com.tuvin.pixelautomations.model.SendMode
import com.tuvin.pixelautomations.model.SendVia
import com.tuvin.pixelautomations.model.Slot
import com.tuvin.pixelautomations.model.SolarEvent
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.everyStep
import com.tuvin.pixelautomations.model.flatten
import com.tuvin.pixelautomations.model.sends
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** The editor without its page: the draft, what it still lacks, and its steps while they are moved around. */
class DraftTest {
    private fun say(text: String) = Action.ShowNotification(text)
    private val a = say("a")
    private val b = say("b")
    private val c = say("c")
    private val x = say("x")
    private fun menu(vararg options: List<Action>) = Action.ChooseFromMenu("?", options.mapIndexed { i, steps -> MenuOption("Button $i", steps) })

    // ---- What is kept ----

    private fun trip(d: Draft): Draft =
        AutomationJson.json.decodeFromString(Kept.serializer(), AutomationJson.json.encodeToString(Kept.serializer(), Kept(d))).draft

    @Test fun anyAppNeedsAWord() {
        val apps = listOf(AppRef("a.b", "Parcels"))
        assertEquals(listOf(Slot.APPS), Trigger.Notification().missing().map { it.first })
        assertEquals(listOf(Slot.WORDS), Trigger.Notification(apps, any = true).missing().map { it.first })
        assertEquals(emptyList(), Trigger.Notification(apps).missing())
        assertEquals(emptyList(), Trigger.Notification(any = true, contains = "delivered").missing())
    }

    @Test fun nothingIsLostBetweenListEditorAndFile() {
        val steps = actionCatalog().flatMap { g -> g.entries.map { it.make() } } +
            conditionCatalog().flatMap { g -> g.entries.map { Action.If(it.make(), listOf(a), listOf(b)) } }
        (Kind.entries.map { it.make(Apps.MESSAGES) } + Trigger.Manual).forEach { trigger ->
            val saved = Automation(7, "Name", false, trigger, steps, RunMode.IMMEDIATELY, true, "PINK", "heart", once = true, putBack = PutBack(90))
            assertEquals(saved, Draft.of(saved).build())
            assertEquals(saved, trip(Draft.of(saved)).build())
            assertEquals(saved, AutomationJson.decode(AutomationJson.encode(saved)))
        }
    }

    /** Files and lists from before the redesign know nothing about colours. */
    @Test fun anOlderAutomationStillOpens() {
        val old = """{"id":3,"name":"Old","trigger":{"type":"charger","connected":true},"actions":[],"runMode":"IMMEDIATELY"}"""
        val read = AutomationJson.decode(old)
        assertEquals(Automation(3, "Old", trigger = Trigger.Charger(true), runMode = RunMode.IMMEDIATELY), read)
        assertTrue(read.notifyWhenRun, "it told about each run before, so it still does")
        assertFalse(Draft().build().notifyWhenRun, "a new one doesn't")
    }

    @Test fun onlyRealChangesAreWorthKeeping() {
        assertFalse(Kept(Draft()).changed)
        assertFalse(Kept(Draft(color = "PINK")).changed, "a new one gets its colour by turns")
        Kind.entries.forEach { assertFalse(Kept(Draft(trigger = it.make("any.sms.app"), color = "PINK")).changed, "$it: only chosen") }
        assertTrue(Kept(Draft(trigger = Trigger.TimeOfDay(9, 0))).changed)
        assertTrue(Kept(Draft(name = "x")).changed)
        assertTrue(Kept(Draft(actions = listOf(a))).changed)
        assertTrue(Kept(Draft(symbol = "heart")).changed)
        val saved = Automation(3, "Old", trigger = Trigger.Charger(true), actions = listOf(a))
        assertFalse(Kept(Draft.of(saved), saved).changed)
        assertTrue(Kept(Draft.of(saved).copy(color = "PINK"), saved).changed)
    }

    // ---- What is missing ----

    @Test fun missingThingsAreNamedFromTopToBottom() {
        assertEquals(listOf<Path>(listOf(0)), Draft(trigger = Trigger.Charger()).gaps(emptyList()).map(Gap::at), "one step at least")
        assertEquals(emptyList(), Draft(actions = listOf(a)).gaps(emptyList()), "a shortcut needs no trigger")
        val steps = listOf(
            say(""),
            Action.If(Condition.AtPlace(), then = listOf(a, Action.Speak("")), otherwise = listOf(Action.If(Condition.WifiIs(), listOf(say(" "))))),
            menu(listOf(b), listOf(Action.RunAutomation(0, ""), Action.RunAutomation(8, "Gone"), Action.RunAutomation(9, "There"))),
        )
        val gaps = Draft(trigger = Trigger.BeforeCommute(Place.NONE, Place.NONE, 8, 0), actions = steps)
            .gaps(listOf(Automation(9, trigger = Trigger.Manual)))
        assertEquals(
            listOf<Pair<Path, Slot?>>(
                emptyList<Int>() to Slot.PLACE, emptyList<Int>() to Slot.DESTINATION,
                listOf(0) to Slot.TEXT, listOf(1) to Slot.PLACE, listOf(1, 0, 1) to Slot.TEXT, listOf(1, 1, 0) to Slot.NETWORK,
                listOf(1, 1, 0, 0, 0) to Slot.TEXT, listOf(2, 1, 0) to Slot.AUTOMATION, listOf(2, 1, 1) to Slot.AUTOMATION,
            ),
            gaps.map { it.at to it.slot },
        )
        assertTrue(gaps.all { it.text.isNotBlank() })
        assertFalse(steps[1].isComplete())
    }

    /** A menu waits for a tap, which only works in the shortcut that was started itself. */
    @Test fun oneWithAMenuCannotBeRunByAnother() {
        val others = listOf(Automation(1, trigger = Trigger.Manual, actions = listOf(menu(listOf(a)))), Automation(2, trigger = Trigger.Manual, actions = listOf(a)))
        val gaps = Draft(actions = listOf(Action.RunAutomation(1, "Menu"), Action.RunAutomation(2, "Fine"))).gaps(others)
        assertEquals(listOf<Path>(listOf(0)), gaps.map(Gap::at))
        assertTrue("Choose from Menu" in gaps.single().text)
    }

    /** What a new step says is missing must be a value in its card, or the red mark would point nowhere. */
    @Test fun aNewStepAsksOnlyForWhatItNeeds() {
        val asks = actionCatalog().flatMap { g -> g.entries.map { it.name to it.make() } }.filter { (_, step) -> !step.isComplete() }.map { it.first }
        assertEquals(
            listOf(
                "Show Notification", "Speak Text", "Send SMS", "Reply", "Open App", "Open URL", "Copy to Clipboard", "Force-stop App", "Send Location",
                "Run Shortcut", "Home Assistant", "Get Contents of URL",
            ),
            asks,
        )
        assertTrue(Action.SendLocation(SendVia.TELEGRAM).isComplete(), "Telegram asks for the chat itself")
        assertTrue(Action.Webhook("HTTPS://EXAMPLE.COM/HOOK").isComplete(), "as many QR codes have it")
        assertTrue(Action.SendSms("555", "", includeLocation = true).isComplete(), "the location is text enough")
        assertFalse(Action.SendSms("555", " ", includeLocation = false).isComplete())
        assertFalse(Action.ChooseFromMenu("?", listOf(MenuOption("Yes"), MenuOption(" "))).isComplete())
        assertFalse(menu(listOf(a), listOf(a), listOf(a), listOf(a)).isComplete(), "Android shows three buttons at most")
    }

    // ---- Where steps stand ----

    private val tree = listOf(a, Action.If(then = listOf(b), otherwise = emptyList()), menu(listOf(c), emptyList()))

    @Test fun stepsAreReachedByTheirPath() {
        assertEquals(b, tree.step(listOf(1, 0, 0)))
        assertEquals(null, tree.step(listOf(1, 1, 0)))
        assertEquals(null, tree.step(listOf(7, 1, 0)))
        assertEquals(x, tree.insert(listOf(1, 1, 0), x).step(listOf(1, 1, 0)))
        assertEquals(x, tree.withStep(listOf(2, 0, 0), x).step(listOf(2, 0, 0)))
        assertEquals(tree, tree.insert(listOf(1, 0, 1), x).without(listOf(1, 0, 1)))
        assertEquals(listOf("A", "IF", "B", "MENU", "C"), names(tree))
        assertEquals("aa", (tree.eachStep { if (it == c) say("aa") else it }.step(listOf(2, 0, 0)) as Action.ShowNotification).title)
    }

    private fun names(steps: List<Action>) = flatten(steps).map {
        when (it) {
            is Action.If -> "IF"
            is Action.ChooseFromMenu -> "MENU"
            is Action.ShowNotification -> it.title.uppercase()
            else -> "$it"
        }
    }

    /** All places [step] comes to when it is moved on and on by [by]. */
    private fun road(from: List<Action>, at: Path, by: Int): Pair<List<Path>, List<Action>> {
        var steps = from
        val road = mutableListOf(at)
        while (true) {
            val (next, to) = steps.move(road.last(), by) ?: return road to steps
            steps = next
            road += to
        }
    }

    @Test fun movingWalksThroughEveryBranchAndBack() {
        val start = listOf(x) + tree.drop(1) + a
        val (down, end) = road(start, listOf(0), 1)
        assertEquals(
            listOf<Path>(
                listOf(0), listOf(0, 0, 0), listOf(0, 0, 1), listOf(0, 1, 0), listOf(1), listOf(1, 0, 0), listOf(1, 0, 1), listOf(1, 1, 0),
                listOf(2), listOf(3),
            ),
            down,
        )
        val (up, back) = road(end, listOf(3), -1)
        assertEquals(down.reversed(), up)
        assertEquals(start, back)
    }

    /** A menu waits for a tap, and nothing can wait inside an If or another menu. */
    @Test fun aMenuStaysOutsideOfBranches() {
        val menu = menu(listOf(c))
        assertEquals(listOf<Path>(listOf(0), listOf(1), listOf(2)), road(listOf(menu, Action.If(then = listOf(b)), a), listOf(0), 1).first)
        assertTrue(menu.fits(listOf(3)))
        assertFalse(menu.fits(listOf(0, 0, 0)))
        assertFalse(Action.If(then = listOf(a)).copy(then = listOf(menu)).fits(listOf(0, 1, 0)), "nor one that brings a menu along")
        assertTrue(Action.If().fits(listOf(0, 1, 0)))
    }

    // ---- Automations that run others ----

    @Test fun stepsOfOtherAutomationsCount() {
        val text = Automation(1, trigger = Trigger.Manual, actions = listOf(Action.If(otherwise = listOf(Action.SendSms("555", "hi", false)))))
        val runsIt = Automation(2, trigger = Trigger.Manual, actions = listOf(a, Action.RunAutomation(1, "Text"), Action.RunAutomation(2, "Itself")))
        val all = listOf(text, runsIt)
        assertEquals(flatten(listOf(a) + text.actions).toSet(), everyStep(runsIt.actions, all).toSet(), "and one that runs itself comes to an end")
        assertTrue(text.sends(all) && runsIt.sends(all))
        assertFalse(runsIt.sends(listOf(runsIt)), "the other one was deleted")
        fun location(via: SendVia, mode: SendMode) = Automation(3, trigger = Trigger.Manual, actions = listOf(Action.SendLocation(via, mode, "555"))).sends(all)
        assertTrue(location(SendVia.SMS, SendMode.PREFILLED), "a text needs no other tap")
        assertTrue(location(SendVia.WHATSAPP, SendMode.AUTO))
        assertFalse(location(SendVia.WHATSAPP, SendMode.PREFILLED))
    }

    // ---- Undo ----

    @Test fun typingIsUndoneAsAWhole() {
        var h = History(Draft())
        "Morning".indices.forEach { h = h.edit(Draft(name = "Morning".take(it + 1)), 100L * it) }
        h = h.edit(h.now.copy(actions = listOf(say(""))), 900)
        listOf("H", "He", "H", "Hi").forEachIndexed { i, s -> h = h.edit(h.now.copy(actions = listOf(say(s))), 1_000L + i) }
        h = h.edit(h.now.copy(actions = listOf(say("Hi there"))), 9_000) // after a pause
        val seen = generateSequence(h) { it.undo().takeIf { _ -> it.canUndo } }.map { it.now.name to it.now.actions.size }.toList()
        assertEquals(5, seen.size, "$seen") // Hi there, Hi, the empty step, the name, nothing
        assertEquals("Hi", (h.undo().now.actions[0] as Action.ShowNotification).title)
        assertEquals(h.now, h.undo().undo().redo().redo().now)
        assertFalse(h.undo().edit(Draft(name = "Other"), 20_000).canRedo)
        assertEquals(h, h.edit(h.now, 30_000), "nothing changed")
    }

    @Test fun aSliderIsUndoneAsAWhole() {
        var h = History(Draft(actions = listOf(Action.Brightness(50), Action.Brightness(50))))
        (51..70).forEach { h = h.edit(h.now.copy(actions = listOf(Action.Brightness(it), Action.Brightness(50))), it.toLong()) }
        h = h.edit(h.now.copy(actions = listOf(Action.Brightness(70), Action.Brightness(20))), 71)
        assertEquals(listOf<Action>(Action.Brightness(70), Action.Brightness(50)), h.undo().now.actions, "the other one is a change of its own")
        assertEquals(listOf<Action>(Action.Brightness(50), Action.Brightness(50)), h.undo().undo().now.actions)
    }

    // ---- The rows of the editor ----

    private fun Editing.steps() = lines.filterIsInstance<Line.Step>()
    private fun Editing.at(step: Action) = steps().first { it.action == step }

    @Test fun branchesHaveTheirRows() {
        val rows = Editing(null, Draft(actions = tree)).lines.map {
            when (it) {
                is Line.Step -> "  ".repeat(it.depth) + names(listOf(it.action))[0] + (it.inside?.let { name -> " in $name" }.orEmpty())
                is Line.Mark -> "  ".repeat(it.depth) + it.text + if (it.without != null) " x" else ""
                is Line.Add -> "  ".repeat(it.depth) + "+"
            }
        }
        assertEquals(
            listOf(
                "A", "IF", "  B in If", "  +", "Otherwise", "  +", "End If",
                "MENU", "Button 0 x", "  C in Button 0", "  +", "Button 1 x", "  +", "End Menu",
            ),
            rows,
        )
    }

    @Test fun aBranchCanBeTakenAway() {
        fun without(step: Action, text: String) = lines(listOf(step), List(9) { it }).filterIsInstance<Line.Mark>().first { it.text == text }.without
        assertEquals(menu(listOf(a)).options, (without(menu(listOf(a), listOf(b)), "Button 1") as Action.ChooseFromMenu).options)
        assertEquals(null, without(menu(listOf(a)), "Button 0"), "a menu keeps one button")
        assertEquals(Action.If(then = listOf(a)), without(Action.If(then = listOf(a), otherwise = listOf(b)), "Otherwise"))
        assertEquals(null, without(Action.If(then = listOf(a)), "Otherwise"))
        assertEquals(null, without(Action.If(then = listOf(a)), "End If"))
    }

    @Test fun aNewStepUnfoldsWhenItNeedsSomething() {
        val e = Editing(null, Draft())
        val first = e.add(listOf(0), say(""))
        assertEquals(first, e.open)
        assertTrue(e.ready.let { it != null && it.at(Slot.TEXT) != null && it.at(Slot.APPS) == null }, "with the keyboard on its text")
        e.add(listOf(1), Action.Vibrate())
        assertEquals(null, e.open)
        val inside = e.add(listOf(2), Action.If())
        assertEquals(inside, e.open)
        assertEquals(listOf(0, 1, 2), e.steps().map { it.id })
    }

    /** The page may still show the draft from before the last change. */
    @Test fun aChangeKeepsTheOnesBefore() {
        val e = Editing(null, Draft())
        e.leaving = true
        e.edit { copy(name = "Name") }
        assertFalse(e.leaving, "someone is still at it, so the page stays")
        e.edit { copy(symbol = "heart") }
        assertEquals(Draft(name = "Name", symbol = "heart"), e.draft)
    }

    @Test fun theKeyboardComesOnceForEveryTap() {
        val e = Editing(null, Draft(actions = listOf(say(""))))
        e.unfold(0, Slot.TEXT)
        e.ready!!.at(Slot.TEXT)!!.granted = true
        assertEquals(null, e.ready!!.at(Slot.TEXT), "not once more when the card comes back into sight")
        e.unfold(0, Slot.TEXT)
        assertTrue(e.ready!!.at(Slot.TEXT) != null)
    }

    @Test fun draggingCarriesTheBranchesAlong() {
        val e = Editing(null, Draft(actions = listOf(Action.If(then = listOf(a, b)), c)))
        val moved = e.steps()[0].id
        e.unfold(moved)
        e.lift(moved)
        assertEquals(null, e.open)
        assertEquals(2, e.lines.size, "its branches are folded while it is dragged")
        e.drag(1)
        assertEquals(listOf("IF", "A", "B", "C"), names(e.draft.actions), "nothing is changed before it is dropped")
        e.drop()
        assertEquals(listOf("C", "IF", "A", "B"), names(e.draft.actions))
        assertEquals(moved, e.at(Action.If(then = listOf(a, b))).id)
        e.undo()
        assertEquals(listOf("IF", "A", "B", "C"), names(e.draft.actions), "one drag is one change")
        assertFalse(e.canUndo)
        e.lift(moved)
        e.drag(1); e.drag(-1)
        e.drop()
        assertFalse(e.canUndo, "back where it was")
    }

    /** A card can be tapped once more before it leaves the screen. */
    @Test fun aStepThatIsGoneChangesNothing() {
        val e = Editing(null, Draft(actions = listOf(a, Action.If(then = listOf(b)), c)))
        val branch = e.at(b).at
        val gone = e.steps()[1].id
        e.remove(gone)
        e.remove(gone)
        e.duplicate(gone)
        e.change(gone, x)
        assertFalse(e.move(gone, 1))
        assertEquals(listOf(a, c), e.draft.actions)
        e.add(branch, x)
        assertEquals(listOf(a, c, x), e.draft.actions, "its branch is gone too, so a new step comes at the end")
    }

    @Test fun aChangeEndsTheDrag() {
        val e = Editing(null, Draft(actions = listOf(a, b, c)))
        e.lift(e.at(a).id)
        e.drag(1)
        e.remove(e.at(c).id)
        assertEquals(null, e.dragged)
        assertEquals(listOf(b, a), e.draft.actions)
        e.undo()
        assertEquals(listOf(b, a, c), e.draft.actions)
        e.undo()
        assertEquals(listOf(a, b, c), e.draft.actions)
    }

    /** Two fingers: the first step stays where it was when the second one is picked up. */
    @Test fun aSecondStepCanBePickedUp() {
        val e = Editing(null, Draft(actions = listOf(a, b, c)))
        val last = e.at(c).id
        e.unfold(e.at(b).id)
        e.lift(e.at(a).id)
        e.drag(1)
        e.lift(last)
        assertEquals(listOf(b, a, c), e.draft.actions)
        assertEquals(e.at(b).id, e.open)
        assertEquals(last, e.dragged)
    }

    /** The place for sunrise can come seconds later, when something else was changed already. */
    @Test fun whatThePhoneFindsOutIsNoChangeForUndo() {
        val e = Editing(null, Draft(actions = listOf(a, b)))
        fun lat() = (e.draft.trigger as? Trigger.TimeOfDay)?.lat
        fun found() = e.located(1.0, 2.0)
        e.edit { copy(trigger = Trigger.TimeOfDay(7, 0, solar = SolarEvent.SUNRISE)) }
        e.edit { copy(name = "Name") }
        e.undo()
        found()
        assertEquals(1.0, lat())
        e.redo()
        assertEquals("Name" to 1.0, e.draft.name to lat())
        e.undo()
        e.undo()
        assertEquals(null, e.draft.trigger)
        e.redo()
        assertEquals(1.0, lat())
    }

    @Test fun whatThePhoneFindsOutLeavesTheFingerAlone() {
        val e = Editing(null, Draft(trigger = Trigger.TimeOfDay(7, 0, solar = SolarEvent.SUNRISE), actions = listOf(a, b)))
        val id = e.at(a).id
        e.lift(id)
        e.drag(1)
        e.located(1.0, 2.0)
        assertEquals(1.0, (e.draft.trigger as Trigger.TimeOfDay).lat)
        assertEquals(id, e.dragged, "it stays on the finger")
        assertEquals(emptyList(), e.kept.ids, "and its number isn't kept with a draft that doesn't have it there yet")
        e.drop()
        assertEquals(listOf(b, a), e.draft.actions)
        assertEquals(listOf(1, 0), e.kept.ids)
    }

    @Test fun anotherLocationCanBeUndone() {
        val e = Editing(null, Draft(trigger = Trigger.TimeOfDay(7, 0, solar = SolarEvent.SUNSET, lat = 1.0, lng = 2.0)))
        fun place() = (e.draft.trigger as Trigger.TimeOfDay).run { lat to lng }
        e.located(3.0, 4.0)
        assertEquals(3.0 to 4.0, place())
        e.undo()
        assertEquals(1.0 to 2.0, place())
        val fixed = Draft(trigger = Trigger.TimeOfDay(7, 0))
        val other = Editing(null, fixed)
        other.located(3.0, 4.0)
        assertEquals(fixed, other.draft, "a fixed time needs none")
        assertFalse(other.canUndo)
    }

    /** From a file of an older version, or one that was damaged. */
    @Test fun wrongNumbersAreGivenAnew() {
        val draft = Draft(actions = listOf(a, b))
        listOf(emptyList(), listOf(5), listOf(5, 5), listOf(1, 2, 3)).forEach { assertEquals(listOf(0, 1), Editing(null, draft, it).steps().map { step -> step.id }) }
        assertEquals(listOf(7, 3), Editing(null, draft, listOf(7, 3)).steps().map { it.id })
    }

    /** Where a branch ends, a step passes its button together with the row below that. */
    @Test fun theRowsThatADraggedStepPasses() {
        val e = Editing(null, Draft(actions = listOf(a, Action.If())))
        val id = e.at(a).id
        e.lift(id)
        fun passed(by: Int) = e.passed(by).map { it.key.substringBefore(' ') }
        assertEquals(emptyList(), passed(-1))
        assertEquals(listOf("step"), passed(1)) // the If itself
        e.drag(1)
        assertEquals(listOf(0, 0, 0), e.at(a).at)
        assertEquals(listOf("step"), passed(-1))
        assertEquals(listOf("add", "branch"), passed(1)) // “Otherwise”
        e.drag(1)
        assertEquals(listOf("add", "branch"), passed(-1))
        assertEquals(listOf("add", "end"), passed(1))
        e.drag(1)
        assertEquals(emptyList(), passed(1))
        e.drop()
        assertEquals(listOf(Action.If(), a), e.draft.actions)
    }

    // ---- Anything goes ----

    private fun Random.steps(depth: Int = 0): List<Action> = List(nextInt(if (depth == 0) 5 else 3)) {
        when (nextInt(if (depth == 0) 5 else 6)) {
            0 -> Action.If(Condition.BatteryAbove(nextInt(3)), steps(depth + 1), steps(depth + 1))
            1 -> if (depth == 0) menu(*Array(1 + nextInt(3)) { steps(1) }) else Action.If()
            else -> say("${nextInt(3)}") // often the same as another one
        }
    }

    /** Hundreds of odd automations, changed in every way at random: each step keeps its number, and with it its card. */
    @Test fun theRowsAlwaysFitTheSteps() = repeat(400) { seed ->
        val random = Random(seed)
        val e = Editing(null, Draft(actions = random.steps()))
        repeat(40) { turn ->
            val where = "seed $seed, turn $turn"
            val old = e.steps().associate { it.id to it.action.let(::alone) }
            val before = e.draft
            val step = e.steps().randomOrNull(random)
            val add = e.lines.filterIsInstance<Line.Add>().randomOrNull(random)
            var kept = true // whether every step that is there now was there before, with the same number
            when (random.nextInt(10)) {
                0 -> e.add(add?.at ?: step?.at ?: listOf(0), random.steps(1).firstOrNull() ?: x).also { kept = false }
                1 -> if (step != null) e.remove(step.id)
                2 -> if (step != null) { e.duplicate(step.id); kept = false }
                3 -> if (step != null) { e.change(step.id, e.lines.filterIsInstance<Line.Mark>().firstNotNullOfOrNull { m -> m.without?.takeIf { m.id == step.id } } ?: say("new")); kept = false }
                4 -> { e.undo(); kept = false }
                5 -> { e.redo(); kept = false }
                6 -> if (step != null) {
                    val by = if (random.nextBoolean()) 1 else -1
                    val can = e.canMove(step.at, by)
                    assertEquals(can, e.move(step.id, by), where)
                    if (can) { assertNotEquals(before.actions, e.draft.actions.takeIf { it != before.actions } ?: emptyList<Action>() + x, where) }
                }
                else -> if (step != null) {
                    e.lift(step.id)
                    val by = if (random.nextBoolean()) 1 else -1
                    repeat(1 + random.nextInt(6)) {
                        val passed = e.passed(by)
                        val from = e.lines.filterIsInstance<Line.Step>().first { it.id == step.id }.at
                        e.drag(by)
                        val to = e.lines.filterIsInstance<Line.Step>().first { it.id == step.id }.at
                        assertEquals(from != to, passed.isNotEmpty(), "$where: passes rows exactly when it moves")
                        assertTrue(passed.none { it.key == Line.keyOf(step.id) }, where)
                        assertEquals(e.lines.size, e.lines.map { it.key }.toSet().size, where)
                    }
                    when (random.nextInt(8)) { // another finger changes something meanwhile
                        0 -> { e.undo(); kept = false }
                        1 -> e.steps().random(random).let { e.remove(it.id) }
                        2 -> { e.add(listOf(0), x); kept = false }
                    }
                    e.drop()
                }
            }
            val rows = e.lines
            assertEquals(rows.size, rows.map { it.key }.toSet().size, "$where: two rows with the same key")
            val now = e.steps()
            assertEquals(flatten(e.draft.actions), now.map { it.action }, where)
            now.forEach { assertEquals(it.action, e.draft.actions.step(it.at), where) }
            if (kept) now.forEach { assertEquals(old[it.id], alone(it.action), "$where: step ${it.id}") }
            assertTrue(e.draft.actions.all { top -> top.branches.flatten().none { flatten(listOf(it)).any { s -> s is Action.ChooseFromMenu } } }, where)
        }
    }

    private fun alone(a: Action): Action = when (a) {
        is Action.If -> a.copy(then = emptyList(), otherwise = emptyList())
        is Action.ChooseFromMenu -> a.copy(options = a.options.map { it.copy(actions = emptyList()) })
        else -> a
    }
}
