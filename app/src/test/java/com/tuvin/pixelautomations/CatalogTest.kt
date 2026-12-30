package com.tuvin.pixelautomations

import com.tuvin.pixelautomations.editor.Draft
import com.tuvin.pixelautomations.editor.Entry
import com.tuvin.pixelautomations.editor.Kind
import com.tuvin.pixelautomations.editor.about
import com.tuvin.pixelautomations.editor.actionCatalog
import com.tuvin.pixelautomations.editor.conditionCatalog
import com.tuvin.pixelautomations.editor.gallery
import com.tuvin.pixelautomations.editor.gaps
import com.tuvin.pixelautomations.editor.make
import com.tuvin.pixelautomations.editor.of
import com.tuvin.pixelautomations.editor.search
import com.tuvin.pixelautomations.editor.suggestions
import com.tuvin.pixelautomations.editor.triggerCatalog
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Apps
import com.tuvin.pixelautomations.model.AutomationJson
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.Radio
import com.tuvin.pixelautomations.model.Slot
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.ui.Hue
import com.tuvin.pixelautomations.ui.Symbols
import kotlin.test.assertNotNull
import org.junit.After
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The lists to choose from: complete, without doubles, and found by what someone would type. */
class CatalogTest {
    @After fun english() = I18n.useForTest(false)

    private fun inBothLanguages(check: () -> Unit) = listOf(false, true).forEach { I18n.useForTest(it); check() }

    @Test fun everyTriggerIsInTheListOnce() = inBothLanguages {
        val kinds = triggerCatalog().flatMap { g -> g.entries.map { it.make() } }
        assertEquals(Kind.entries.toSet(), kinds.toSet())
        assertEquals(kinds.size, kinds.toSet().size)
        kinds.forEach { assertEquals(it, Kind.of(it.make(Apps.MESSAGES))) }
    }

    @Test fun everyActionIsInTheListOnce() = inBothLanguages {
        val all = actionCatalog()
        val entries = all.flatMap { it.entries }
        val offered = entries.map { it.make() }
        // One row for each class, but four for the switches.
        assertEquals(Action::class.java.permittedKinds(), offered.map { it::class.java.simpleName }.toSet())
        assertEquals(offered.size, offered.map { it::class to (it as? Action.SetRadio)?.radio }.toSet().size)
        assertEquals(Radio.entries.toSet(), offered.mapNotNull { (it as? Action.SetRadio)?.radio }.toSet())
        assertEquals(entries.size, entries.map { it.name }.toSet().size, "two rows with the same name")
        entries.forEach { assertEquals(it.name, all.of(it.make()).name) }
    }

    @Test fun everyConditionIsInTheListOnce() = inBothLanguages {
        val all = conditionCatalog()
        val offered = all.flatMap { g -> g.entries.map { it.make() } }
        assertEquals(Condition::class.java.permittedKinds(), offered.map { it::class.java.simpleName }.toSet())
        assertEquals(offered.size, offered.toSet().size)
        all.flatMap { it.entries }.forEach { assertEquals(it.name, all.of(it.make()).name) }
    }

    /** The classes that stand inside a sealed interface. */
    private fun Class<*>.permittedKinds() = declaredClasses.filter { isAssignableFrom(it) }.map { it.simpleName }.toSet()

    private fun found(query: String) = actionCatalog().search(query).flatMap { it.entries }.map(Entry<Action>::name)

    @Test fun searchLooksAtNamesAndExplanations() {
        assertEquals(actionCatalog().sumOf { it.entries.size }, found("  ").size)
        assertEquals(listOf("Flashlight"), found("flash"))
        assertTrue("Record Audio" in found("MICROPHONE "))
        assertEquals(emptyList(), actionCatalog().search("nothing like that"), "no empty groups")
        val triggers = triggerCatalog().search("sunset").flatMap { it.entries }.map { it.name }
        assertEquals(listOf("Time of Day"), triggers, "found by its explanation, although the row shows an example")
        I18n.useForTest(true)
        assertEquals(1, found("פנס").size)
    }

    /** What someone picks in the gallery is whole, apart from what only they can know. */
    @Test fun readyMadeOnesAreWhole() = inBothLanguages {
        val ideas = gallery(Apps.MESSAGES).flatMap { it.second }
        assertEquals(ideas.size, ideas.map { it.name }.toSet().size, "two with the same name")
        ideas.forEach { a ->
            assertNotNull(Symbols.named(a.symbol), a.name)
            assertNotNull(Hue.named(a.color), a.name)
            assertEquals(a, AutomationJson.decode(AutomationJson.encode(a)), a.name)
            assertTrue(a.about().isNotBlank(), a.name)
            val open = when (a.trigger) {
                is Trigger.Arrive -> listOf(Slot.PLACE)
                is Trigger.Leave -> listOf(Slot.PLACE, Slot.PHONE)
                is Trigger.Notification -> listOf(Slot.APPS)
                else -> if (a.actions.any { it is Action.SendLocation }) listOf(Slot.CONTACT) else emptyList()
            }
            assertEquals(open, Draft.of(a).gaps(emptyList()).map { it.slot }, a.name)
        }
    }

    /** A name that isn't in the list any more would silently leave a gap. */
    @Test fun thereAreAlwaysThreeSuggestions() = inBothLanguages {
        val all = actionCatalog()
        (Kind.entries.map { it.make(Apps.MESSAGES) } + Trigger.Manual + null).forEach { trigger ->
            val three = suggestions(Draft(trigger = trigger), all)
            assertEquals(3, three.map { it.name }.toSet().size, "$trigger")
            // One that is used already gives way to another.
            val next = suggestions(Draft(trigger = trigger, actions = listOf(three[0].make())), all)
            assertEquals(3, next.size, "$trigger")
            assertTrue(three[0].name !in next.map { it.name }, "$trigger")
        }
    }
}
