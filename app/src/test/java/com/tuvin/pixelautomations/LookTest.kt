package com.tuvin.pixelautomations

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.tuvin.pixelautomations.editor.Draft
import com.tuvin.pixelautomations.editor.Kind
import com.tuvin.pixelautomations.editor.icon
import com.tuvin.pixelautomations.editor.look
import com.tuvin.pixelautomations.editor.make
import com.tuvin.pixelautomations.model.Apps
import com.tuvin.pixelautomations.ui.Brand
import com.tuvin.pixelautomations.ui.Hue
import com.tuvin.pixelautomations.ui.Signals
import com.tuvin.pixelautomations.ui.Symbols
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Colours: what has to be read can be read in every theme, and cards next to each other look different. */
class LookTest {
    private fun contrast(a: Color, b: Color): Double {
        val (dark, light) = listOf(a.compositeOver(b).luminance(), b.luminance()).sorted()
        return (light + 0.05) / (dark + 0.05)
    }

    private val tooWeak = mutableListOf<String>()

    private fun look(what: String, text: Color, on: Color, least: Double = 4.5) {
        val found = contrast(text, on)
        if (found < least) tooWeak += "$what: %.2f instead of %.1f".format(found, least)
    }

    private fun assertAllReadable() = assertTrue(tooWeak.isEmpty(), tooWeak.joinToString("\n"))

    private val pages = mapOf(
        "light" to (Brand.Light to Signals.Light), "dark" to (Brand.Dark to Signals.Dark), "AMOLED" to (Brand.Amoled to Signals.Amoled),
    )

    private fun checkTexts(name: String, c: ColorScheme) {
        val grounds = mapOf("page" to c.background, "card" to c.surfaceContainer, "menu" to c.surfaceContainerHigh)
        grounds.forEach { (where, on) ->
            look("$name: text on the $where", c.onSurface, on, 7.0)
            look("$name: quiet text on the $where", c.onSurfaceVariant, on)
            look("$name: blue on the $where", c.primary, on)
            look("$name: red on the $where", c.error, on)
        }
        look("$name: quiet text in a field", c.onSurfaceVariant, c.surfaceVariant)
        look("$name: orange on a card", c.tertiary, c.surfaceContainer)
        look("$name: a filled button", c.onPrimary, c.primary)
        look("$name: a value in a sentence", c.onPrimaryContainer, c.primaryContainer)
        look("$name: a missing value", c.onErrorContainer, c.errorContainer)
        look("$name: a warning", c.onTertiaryContainer, c.tertiaryContainer)
        look("$name: a message at the bottom", c.inverseOnSurface, c.inverseSurface)
        look("$name: Undo in it", c.inversePrimary, c.inverseSurface)
    }

    @Test fun textsCanBeReadInEveryTheme() {
        pages.forEach { (name, colours) -> check(name, colours.first, colours.second) }
        assertAllReadable()
    }

    private fun check(name: String, scheme: ColorScheme, signals: Signals) {
        checkTexts(name, scheme)
        checkTexts("$name, in a sheet", Brand.raised(scheme))
        look("$name: text behind the cards", scheme.onSurface, signals.paper, 7.0)
        look("$name: the search field", scheme.onSurfaceVariant, signals.field)
        look("$name: the search field in the editor", scheme.onSurfaceVariant, signals.panelField)
        look("$name: a link in the bar", scheme.primary, signals.bar)
        // Symbols need less than letters.
        look("$name: a symbol in the bar", signals.fill, signals.bar, 3.0)
        look("$name: a tab that isn't chosen", signals.faint, signals.bar, 3.0)
        look("$name: the tick after a run", signals.good, scheme.surfaceContainer, 3.0)
        look("$name: the small x", signals.cross, signals.knob, 3.0)
    }

    @Test fun theNameOnACardCanBeRead() {
        Hue.entries.forEach(::check)
        assertAllReadable()
    }

    private fun check(hue: Hue) {
        look("$hue", Color.White, hue.usual.bottom, 3.0)
        // With more contrast in the phone's settings, small letters too, at the top as well.
        look("$hue, strong", Color.White, hue.strong.bottom)
        look("$hue, strong, at the top", Color.White, hue.strong.top)
        look("$hue behind a white symbol", Color.White, hue.solid, 3.0)
    }

    /** Two cards stand next to each other, three on a wide screen, and the ones below them count too. */
    @Test fun neighboursNeverHaveTheSameColour() {
        (1L..60L).forEach { id -> (1..4).forEach { assertNotEquals(Hue.byTurns(id), Hue.byTurns(id + it), "$id and ${id + it}") } }
        var last: Hue? = null
        val made = List(30) { Hue.after(last).also { last = it } }
        made.windowed(5).forEach { assertEquals(5, it.toSet().size, "$it") }
        // One that was picked by hand and isn't in the turns doesn't get in the way.
        assertNotEquals(Hue.GREY, Hue.after(Hue.GREY))
    }

    @Test fun namesAreKeptAsTheyAreSaved() {
        Hue.entries.forEach { assertEquals(it, Hue.named(it.name)) }
        assertEquals(null, Hue.named("CHARTREUSE"), "from a newer version, or typed into a file")
        assertEquals(Symbols.all.size, Symbols.all.map { it.name }.toSet().size)
        assertEquals(Symbols.all.size, Symbols.all.map { it.label }.toSet().size)
        assertEquals(null, Symbols.named("nothing"))
        assertEquals(Symbols.all.first { it.name == "heart" }.icon, Symbols.named("heart"))
    }

    @Test fun aCardWithoutItsOwnSymbolShowsTheTriggers() = Kind.entries.forEach { kind ->
        val trigger = kind.make(Apps.MESSAGES)
        assertEquals(trigger.icon, Draft(trigger = trigger, symbol = "gone").look.icon)
        assertEquals(Symbols.named("star"), Draft(trigger = trigger, symbol = "star").look.icon)
        assertEquals(Hue.PINK, Draft(trigger = trigger, color = "PINK").look.hue)
    }
}
