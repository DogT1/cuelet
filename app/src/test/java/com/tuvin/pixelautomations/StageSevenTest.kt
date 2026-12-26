package com.tuvin.pixelautomations

import com.tuvin.pixelautomations.actions.Conditions
import com.tuvin.pixelautomations.actions.PhoneState
import com.tuvin.pixelautomations.editor.ImportRemap
import com.tuvin.pixelautomations.editor.isComplete
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.AutomationJson
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.MenuOption
import com.tuvin.pixelautomations.model.TimeWindow
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.flatten
import com.tuvin.pixelautomations.model.label
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StageSevenTest {
    // Tuesday 23:30, 41 %, charging, on "kolbasa", DND off.
    private val s = PhoneState(batteryPercent = 41, charging = true, ssid = "kolbasa", minuteOfDay = 23 * 60 + 30, dayOfWeek = 2, dndOn = false)

    @Test fun conditions() {
        assertTrue(Conditions.holds(Condition.BatteryAbove(40), s))
        assertFalse(Conditions.holds(Condition.BatteryAbove(41), s))
        assertTrue(Conditions.holds(Condition.BatteryBelow(50), s))
        assertTrue(Conditions.holds(Condition.Charging(true), s))
        assertFalse(Conditions.holds(Condition.Charging(false), s))
        assertTrue(Conditions.holds(Condition.WifiIs("kolbasa"), s))
        assertFalse(Conditions.holds(Condition.WifiIs("Kolbasa"), s)) // network names are case-sensitive
        assertFalse(Conditions.holds(Condition.WifiIs("kolbasa"), s.copy(ssid = null)))
        assertTrue(Conditions.holds(Condition.TimeBetween(TimeWindow(22 * 60, 6 * 60)), s))
        assertFalse(Conditions.holds(Condition.TimeBetween(TimeWindow(8 * 60, 20 * 60)), s))
        assertTrue(Conditions.holds(Condition.DndOn(false), s))
        assertTrue(Conditions.holds(Condition.Weekday(setOf(7, 1, 2, 3, 4)), s)) // Israeli work week
        assertFalse(Conditions.holds(Condition.Weekday(setOf(5, 6)), s))
    }

    private val note = Action.ShowNotification("Hi")
    private val nested = listOf(
        Action.If(Condition.Charging(), then = listOf(note, Action.RunAutomation(3, "Other")), otherwise = listOf(Action.Wait(1))),
        Action.ChooseFromMenu("Heading out?", listOf(MenuOption("Yes", listOf(Action.SetDnd(true))), MenuOption("No"))),
    )

    @Test fun flattenReachesNestedActions() {
        val all = flatten(nested)
        assertEquals(6, all.size)
        assertTrue(all.any { it is Action.SetDnd })
        assertTrue(all.any { it is Action.RunAutomation })
    }

    @Test fun ifAndMenuRoundTrip() {
        val a = Automation(id = 9, trigger = Trigger.Charger(), actions = nested)
        assertEquals(a, AutomationJson.decode(AutomationJson.encode(a)))
        assertEquals("If phone is charging", nested[0].label())
        assertEquals("Choose: Yes / No", nested[1].label())
    }

    @Test fun completeness() {
        assertTrue(nested.all { it.isComplete() })
        assertFalse(Action.If(then = listOf(Action.ShowNotification(""))).isComplete())
        assertFalse(Action.If(Condition.WifiIs("")).isComplete())
        assertFalse(Action.ChooseFromMenu("x", emptyList()).isComplete())
        assertFalse(Action.ChooseFromMenu("x", List(4) { MenuOption("o$it") }).isComplete()) // Android shows max 3 buttons
        assertFalse(Action.ChooseFromMenu("x", listOf(MenuOption(""))).isComplete())
    }

    @Test fun importRemapsRunAutomationEverywhere() {
        val remapped = ImportRemap.remap(nested + Action.RunAutomation(3, "Other") + Action.RunAutomation(99, "Gone"), mapOf(3L to 103L))
        val runs = flatten(remapped).filterIsInstance<Action.RunAutomation>()
        assertEquals(listOf(103L, 103L, 0L), runs.map { it.automationId }) // number 99 may be any other here
    }

    /** What isn't in the file may still be on this phone, but only number and name together make it the same one. */
    @Test fun importFindsWhatIsHere() {
        val here = listOf(Automation(7, "Light", trigger = Trigger.Manual), Automation(8, "Music", trigger = Trigger.Manual))
        fun target(id: Long, name: String, ids: Map<Long, Long> = emptyMap()) =
            (ImportRemap.remap(listOf(Action.RunAutomation(id, name)), ids, here).single() as Action.RunAutomation).automationId
        assertEquals(7L, target(7, "Light"))
        assertEquals(0L, target(8, "Light"))
        assertEquals(107L, target(7, "Light", mapOf(7L to 107L)), "the one in the file comes first")
    }
}
