package com.tuvin.pixelautomations

import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.view.KeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.test.platform.app.InstrumentationRegistry
import com.tuvin.pixelautomations.editor.Screen
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.setup.I18n
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.robolectric.shadows.ShadowCameraCharacteristics

/** The pages that explain the app, and the first shortcut that is made with their help. */
class TutorialTest : Touches() {
    @After fun english() = I18n.useForTest(false)

    private val lastHint = "There it is. Tap the card to run it, or hold it to see what else there is."
    private val titles = listOf("Welcome to Cuelet", "Put Steps Together", "Let It Run by Itself", "Allow What It Needs", "See What Happened", "Good to Know")

    private fun first(moving: Boolean = true) = open(moving) { find(titles[0]) != null }

    /** The page that is seen. */
    private fun page() = titles.filter { find(it) != null }.single()

    private fun tap(words: String) {
        touch(onScreen(words))
        pass(800)
    }

    @Test fun itComesOnceAndCanBeSkipped() {
        first()
        tap("Skip")
        assertNotNull(find("No Shortcuts"))
        activity.pause().stop().destroy()
        open { find("No Shortcuts") != null }
        assertEquals(emptyList(), model.screens)
    }

    @Test fun oneTapOnePage() {
        first()
        for (title in titles.dropLast(1)) {
            assertEquals(title, page())
            twice(onScreen("Continue"))
            pass(400)
        }
        assertEquals(titles.last(), page(), "and the second of the last two taps hit nothing")
        drag(Offset(900f, 700f), left = 500, steps = 40)
        pass(800)
        assertEquals(titles.last(), page(), "there is nothing beyond it")
        drag(Offset(200f, 700f), left = -700)
        pass(800)
        assertEquals(titles[4], page())
        repeat(4) { activity.get().onBackPressedDispatcher.onBackPressed(); pass(800) }
        assertEquals(titles[0], page())
        activity.get().onBackPressedDispatcher.onBackPressed()
        pass(800)
        assertNotNull(find("No Shortcuts"))
    }

    /** A keyboard can be quicker than the page, and there is nothing after the last one. */
    @Test fun quickKeysEndAtTheLastPage() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        first()
        val button = panes().last().root.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true)
            .first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Continue" } }
        button.config[SemanticsActions.RequestFocus].action!!()
        pass(100)
        repeat(4) { press(KeyEvent.KEYCODE_ENTER); pass(800) }
        assertEquals(titles[4], page())
        repeat(3) { press(KeyEvent.KEYCODE_ENTER) }
        pass(800)
        assertEquals(titles.last(), page())
    }

    /** Everything on its pages can be tried, and nothing of that really happens. */
    @Test fun whatIsTriedThereIsOnlyShown() {
        first()
        touch(onScreen("Movie Night"))
        until("every step is ticked off") { words().count { it.first == "Done" } == 3 }
        assertEquals(emptyList(), log())
        tap("Continue")
        tap("vibrate, Mode")
        tap("Silent")
        assertNotNull(find("Set ringer to silent"))
        tap("Continue")
        assertNotNull(find("Run “Good Morning”?"))
        tap("Run Immediately")
        assertNull(find("Run “Good Morning”?"), "it doesn't ask now")
        tap("Continue")
        assertNotNull(find("Selfie. Needs setup"))
        tap("Camera")
        assertNotNull(find("Selfie"))
        assertNull(shadowOf(activity.get()).nextStartedActivity, "Android isn't asked for anything")
        assertEquals(emptyList(), runBlocking { app.repo.all() })
    }

    @Test fun aFirstShortcutIsMadeWithAHintForEachStep() {
        first()
        repeat(5) { tap("Continue") }
        tap("Make My First Shortcut")
        assertEquals(listOf(Screen.TUTORIAL, Screen.EDITOR), model.screens)
        assertTrue(app.getSharedPreferences("settings", 0).getBoolean("greeted", false), "it doesn't come again, however this ends")
        assertNotNull(find("Blue words can be changed. Tap “1 s” and choose how long to wait."), "${words().map { it.first }}")
        model.editing!!.edit { copy(actions = actions.map { if (it is Action.Wait) Action.Wait(2) else it }) }
        pass(100)
        assertNotNull(find("Now try it: tap the play button at the bottom."))
        touch(onScreen("Run"))
        until("it runs") { find("It's running. The square stops it.") != null }
        until("it ran") { find("Tap the x at the top. That saves it.") != null }
        assertEquals(listOf("My First Shortcut"), log())
        touch(onScreen("Close"))
        until("the last hint") {
            assertTrue(words().count { it.first == lastHint } < 2, "not on the page that goes away too")
            model.screens.isEmpty() && find(lastHint) != null
        }
        until("its card") { find("My First Shortcut") != null }
        pass(800)
        touch(onScreen("My First Shortcut"))
        until("it ran again") { find(lastHint) == null }
        assertEquals(2, log().size)
    }

    /** Whoever is quick saves it while it still runs. The last hint has nothing to do with the end of that run. */
    @Test fun theLastHintStaysUntilItIsFollowed() {
        first()
        repeat(5) { tap("Continue") }
        tap("Make My First Shortcut")
        model.editing!!.edit { copy(actions = actions.map { if (it is Action.Wait) Action.Wait(2) else it }) }
        pass(100)
        touch(onScreen("Run"))
        pass(600)
        touch(onScreen("Close"))
        until("it ran") { log().isNotEmpty() }
        pass(600)
        assertNotNull(find(lastHint))
    }

    /** Someone with other shortcuts does something else than the last hint says. */
    @Test fun theLastHintBelongsToItsShortcut() {
        start(Action.CopyToClipboard("a"), count = 12)
        model.practise()
        pass(800)
        touch(onScreen("Close"))
        until("the last hint") { model.screens.isEmpty() && find(lastHint) != null }
        pass(800)
        tap(lastHint)
        assertEquals(emptyList(), log(), "the card behind it wasn't tapped")
        tap("No. 12")
        until("another one ran") { log() == listOf("No. 12") }
        pass(600)
        assertNotNull(find(lastHint))
        model.delete(model.automations.value!!.filter { it.title == "My First Shortcut" })
        until("the hint went with it") { find(lastHint) == null }
    }

    @Test fun stoppedHalfWayItPutsOutTheLight() = theLightGoesOut { touch(onScreen("Stop")) }
    @Test fun thrownAwayHalfWayItPutsOutTheLight() = theLightGoesOut { model.discardDraft() }

    private fun theLightGoesOut(after: () -> Unit) {
        val camera = ShadowCameraCharacteristics.newCameraCharacteristics()
        shadowOf(camera).set(CameraCharacteristics.FLASH_INFO_AVAILABLE, true)
        val cameras = shadowOf(app.getSystemService(CameraManager::class.java))
        cameras.addCamera("0", camera)
        fun lit() = runCatching { cameras.getTorchMode("0") }.getOrDefault(false) // it fails as long as nobody has asked for light
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_FLASH, true)
        first()
        model.practise()
        model.editing!!.edit { copy(actions = actions.map { if (it is Action.Wait) Action.Wait(30) else it }) }
        pass(800)
        touch(onScreen("Run"))
        until("the light is on") { lit() }
        pass(600) // a second tap right after the first doesn't stop it
        after()
        until("the light is off") { !lit() }
    }

    @Test fun withoutStepsThereIsNothingToHintAt() {
        first()
        model.practise()
        model.editing!!.edit { copy(actions = emptyList()) }
        pass(800)
        val hint = "Now try it: tap the play button at the bottom."
        assertNull(find(hint))
        model.editing!!.edit { copy(actions = listOf(Action.Wait(3))) }
        pass(100)
        assertNotNull(find(hint))
    }

    /** Those who look at it later have shortcuts already. */
    @Test fun fromSettingsItLeadsBackThere() {
        start(Action.CopyToClipboard("a"))
        tap("Settings")
        tap("How to Use Cuelet")
        assertEquals(titles[0], page())
        tap("Skip")
        assertEquals(listOf(Screen.SETTINGS), model.screens)
        tap("How to Use Cuelet")
        repeat(5) { tap("Continue") }
        assertNull(find("Make My First Shortcut"))
        tap("Practise with a Shortcut")
        val hint = "Blue words can be changed. Tap “1 s” and choose how long to wait."
        assertNotNull(find(hint))
        tap("Hide This Hint")
        assertNull(find(hint), "its x only takes the hint away")
        model.open(Screen.CONNECTIONS) // as a step of the shortcut offers it
        pass(800)
        assertNull(find("Settings"), "that isn't where it leads back to")
        tap("Back")
        assertEquals(Screen.EDITOR, model.screens.last())
        tap("Close")
        until("it is in the list") { find("Edit My First Shortcut") != null }
        assertEquals(emptyList(), model.screens)
        assertEquals(11, model.automations.value!!.size)
    }

    @Test fun withoutAnimationsAndInHebrew() {
        I18n.useForTest(true)
        open(moving = false) { find("ברוכים הבאים ל-Cuelet") != null }
        repeat(5) { tap("המשך") }
        assertNotNull(find("כדאי לדעת"))
        tap("סיום")
        assertEquals(emptyList(), model.screens)
    }
}
