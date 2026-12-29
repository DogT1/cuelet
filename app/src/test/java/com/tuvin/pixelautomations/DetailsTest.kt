package com.tuvin.pixelautomations

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon
import android.os.Looper
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.core.app.ApplicationProvider
import com.tuvin.pixelautomations.actions.Details
import com.tuvin.pixelautomations.editor.Draft
import com.tuvin.pixelautomations.editor.details
import com.tuvin.pixelautomations.editor.isComplete
import com.tuvin.pixelautomations.engine.ConfirmReceiver
import com.tuvin.pixelautomations.engine.Engine
import com.tuvin.pixelautomations.engine.NotifListener
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Apps
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.Detail
import com.tuvin.pixelautomations.model.Into
import com.tuvin.pixelautomations.model.MenuOption
import com.tuvin.pixelautomations.model.RunMode
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.setup.bare
import com.tuvin.pixelautomations.ui.DetailNames
import com.tuvin.pixelautomations.ui.behindInserted
import com.tuvin.pixelautomations.ui.tidy
import com.tuvin.pixelautomations.ui.with
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Details of what started a run in the texts of its steps, and the Reply step. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = App::class)
class DetailsTest {
    private val app: App = ApplicationProvider.getApplicationContext()
    private val sender = Detail.SENDER.mark
    private val message = Detail.MESSAGE.mark
    private val replies = mutableListOf<String?>()

    @Before fun phone() {
        ShadowSystemClock.advanceBy(Duration.ofHours(++tests)) // the clock starts again with every test, and the replies of the ones before are remembered
        app.registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent) {
                    replies += RemoteInput.getResultsFromIntent(intent)?.getCharSequence("answer")?.toString()
                }
            },
            IntentFilter("answer"), Context.RECEIVER_EXPORTED,
        )
    }

    @After fun close() = endRuns()

    // ---- Filling in ----

    private fun fill(text: String, into: Into, said: String) = Details(mapOf(Detail.MESSAGE to said, Detail.SENDER to "Dana")).fill(app, text, into)

    @Test fun aDetailBecomesPartOfTheTextAndNothingElse() {
        assertEquals("Dana wrote: hi", fill("$sender wrote: $message", Into.TEXT, "hi"))
        assertEquals("$sender [Subject]", fill("$message ${Detail.SUBJECT.mark}", Into.TEXT, sender), "what someone wrote is not filled in again")
        assertEquals("⟦other⟧", fill("⟦other⟧", Into.TEXT, "hi"))
        assertEquals("https://a.b/?q=x%26y%3D1%20%23", fill("https://a.b/?q=$message", Into.ADDRESS, "x&y=1 #"))
        assertEquals("https://$message/a", fill("https://$message/$message", Into.ADDRESS, "a"), "a message can't choose the site")
        assertEquals("""{"a": "say \"hi\"\n", "b": "say \"hi\"\n"}""", fill("""{"a": "$message", "b": $message}""", Into.JSON, "say \"hi\"\n"))
        assertEquals("""{"a\"": "x\",\"b\":\"y"}""", fill("""{"a\"": "$message"}""", Into.JSON, "x\",\"b\":\"y"), "nor add a field")
        assertEquals(1_001, fill(message, Into.TEXT, "a".repeat(5_000)).length)
        assertFalse(Action.OpenUrl("https://$message/a").isComplete())
        assertTrue(Action.OpenUrl("https://a.b/$message").isComplete())
    }

    // ---- Typing ----

    private fun at(text: String, cursor: Int = text.length) = TextFieldValue(text, TextRange(cursor))

    @Test fun aDetailIsDeletedAsAWhole() {
        val old = at("a $sender b", 2 + sender.length)
        assertEquals(at("a  b", 2), at("a ${sender.dropLast(1)} b", 1 + sender.length).tidy(old), "backspace")
        assertEquals(at("a x b", 3), at("a ${sender.take(3)}x b", 6).tidy(old), "typed over a part of it")
        assertEquals(at("a $sender bc"), at("a $sender bc").tidy(old))
        assertEquals(at("⟦"), at("⟦").tidy(at("")), "someone's own bracket stays")
        assertEquals(TextRange(2 + sender.length), at("a $sender b", 3).tidy(at("a $sender b", 2)).selection, "the cursor goes over it")
        assertEquals(TextRange(2), at("a $sender b", 5).tidy(old).selection)
    }

    @Test fun insertingPutsTheCursorBehindIt() {
        val old = TextFieldValue("say x now", TextRange(4, 5))
        val new = old.text.with(Detail.SENDER, old.selection)
        assertEquals("say $sender now", new)
        assertEquals(TextRange(4 + sender.length), old.behindInserted(new))
        assertEquals(null, old.behindInserted("something else"))
    }

    @Test fun everyPlaceInAFieldHasItsPlaceInTheText() {
        val text = "$sender$message, a ${Detail.TIME.mark}!"
        val shown = DetailNames(Color.Blue).filter(AnnotatedString(text))
        assertEquals("[Sender][Message], a [Time]!", shown.text.text.bare())
        val there = (0..text.length).map(shown.offsetMapping::originalToTransformed)
        assertEquals(there.sorted(), there)
        assertEquals(0 to shown.text.length, there.first() to there.last())
        val back = (0..shown.text.length).map(shown.offsetMapping::transformedToOriginal)
        assertEquals(back.sorted(), back)
        assertEquals(0 to text.length, back.first() to back.last())
    }

    @Test fun theDetailsOfferedAreThoseOfTheTrigger() {
        val always = Detail.entries.filter { it.always }
        assertEquals(listOf(Trigger.Message().run { listOf(Detail.SENDER, Detail.MESSAGE, Detail.APP) }, always), Draft(trigger = Trigger.Message()).details(emptyList()))
        assertEquals(listOf(always), Draft(trigger = Trigger.Charger()).details(emptyList()))
        val runsIt = Automation(2, trigger = Trigger.Nfc("a", "Desk"), actions = listOf(Action.RunAutomation(7, "It")))
        assertEquals(listOf(listOf(Detail.TAG), always), Draft(id = 7).details(listOf(runsIt)), "a shortcut that an automation runs")
    }

    // ---- From a message to the steps ----

    private val listener = Robolectric.setupService(NotifListener::class.java)

    /** A chat app shows a message [from] someone, or one's own. */
    private fun arrives(text: String, from: String? = "Dana", chat: String = "1", group: Boolean = false, button: Boolean = true, pending: Int = PendingIntent.FLAG_MUTABLE): PendingIntent {
        val answer = PendingIntent.getBroadcast(app, chat.hashCode(), Intent("answer").setPackage(app.packageName), pending)
        val n = Notification.Builder(app, "chat").setSmallIcon(android.R.drawable.ic_dialog_email).setShortcutId(chat).setStyle(
            Notification.MessagingStyle(Person.Builder().setName("Me").build()).setGroupConversation(group).setConversationTitle(if (group) "Family" else null)
                .addMessage(text, 1, from?.let { Person.Builder().setName(it).build() }),
        )
        if (button) n.addAction(Notification.Action.Builder(null as Icon?, "Reply", answer).addRemoteInput(RemoteInput.Builder("answer").build()).build())
        listener.onNotificationPosted(
            StatusBarNotification(Apps.WHATSAPP, Apps.WHATSAPP, 1, chat, Process.myUid(), 0, 0, n.build(), Process.myUserHandle(), System.currentTimeMillis()),
        )
        return answer
    }

    private fun save(vararg steps: Action, mode: RunMode = RunMode.IMMEDIATELY, id: Long = 0, trigger: Trigger = Trigger.Message(apps = listOf(Apps.WHATSAPP))) =
        runBlocking { app.repo.save(Automation(id, "Test", trigger = trigger, actions = steps.toList(), runMode = mode)) }

    private fun log() = runBlocking { app.repo.log.first() }
    private fun clipboard() = app.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString()
    private fun notifications() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications

    private fun soon(what: String, check: () -> Boolean) {
        repeat(1_000) {
            shadowOf(Looper.getMainLooper()).idle()
            if (check()) return
            Thread.sleep(5)
        }
        throw AssertionError("never: $what. The log: ${log().map { it.result }}")
    }

    private fun lines(count: Int) = soon("$count runs") { log().size == count }.let { log().map { it.result } }

    @Test fun aMessageReachesTheStepsButNotTheLog() {
        val inner = save(Action.CopyToClipboard("$sender: $message (${Detail.APP.mark})"), trigger = Trigger.Manual)
        save(Action.RunAutomation(inner, "It"), Action.OpenUrl("nothing://a.b/?q=$message"), Action.SetAlarm(7, 0, message))
        arrives("the secret")
        lines(1)
        assertEquals("Dana: the secret (WhatsApp)", clipboard())
        assertFalse("secret" in log().toString(), log().toString())
    }

    @Test fun whatStartedItIsKeptUntilTheQuestionIsAnswered() {
        val id = save(Action.ChooseFromMenu("Which?", listOf(MenuOption("This", listOf(Action.CopyToClipboard(message))))), mode = RunMode.AFTER_CONFIRMATION)
        arrives("the secret")
        soon("the question") { notifications().size == 1 }
        assertFalse("secret" in notifications().single().extras.toString())
        notifications().single().contentIntent.send()
        soon("the menu") { notifications().any { n -> n.actions.orEmpty().any { it.title.toString() == "This" } } }
        notifications().first { n -> n.actions.orEmpty().any { it.title.toString() == "This" } }.actions.first().actionIntent.send()
        soon("the choice") { clipboard() == "the secret" }

        // Swiped away, it is forgotten. A tap that still comes, as after a restart of the app, doesn't run with empty hands.
        soon("the runs are over") { Engine.runs.isEmpty() }
        arrives("another secret")
        fun ask() = notifications().firstOrNull { it.deleteIntent != null && it.contentIntent != null }
        soon("the question again") { ask() != null }
        assertTrue(Engine.asked.containsKey(id))
        ask()!!.deleteIntent.send()
        soon("it is forgotten") { !Engine.asked.containsKey(id) }
        app.sendBroadcast(Intent(app, ConfirmReceiver::class.java).putExtra(ConfirmReceiver.EXTRA_ID, id))
        soon("the log says so") { log().any { it.result.startsWith("Not run: what started it was forgotten") } }
        assertEquals("the secret", clipboard())
        assertFalse("secret" in log().toString())
    }

    @Test fun runByHandTheNamesStandInForTheDetails() = runBlocking {
        val a = Automation(name = "Test", trigger = Trigger.Message(), actions = listOf(Action.CopyToClipboard("$sender!"), Action.Reply("Hi")))
        Engine.run(app, a, "Run Now", notify = false)
        assertEquals("[Sender]!", clipboard())
        assertTrue("Nothing to reply to" in log().single().result, log().single().result)
        assertEquals(emptyList(), replies)
    }

    // ---- Reply ----

    @Test fun aReplyGoesThroughTheMessagesOwnButtonOnceIn5Minutes() {
        save(Action.Reply("Hi $sender"))
        arrives("hello")
        assertTrue("Reply handed to WhatsApp" in lines(1).first())
        soon("the reply") { replies == listOf("Hi Dana") }
        arrives("hello again")
        assertTrue("less than 5 minutes ago" in lines(2).first())
        arrives("hello", chat = "2")
        lines(3)
        soon("the other chat has its own") { replies.size == 2 }
        ShadowSystemClock.advanceBy(Duration.ofMinutes(5))
        arrives("still there?")
        lines(4)
        soon("the next one") { replies.size == 3 }
    }

    @Test fun ownMessagesStartNothing() {
        save(Action.Reply("Hi"))
        arrives("what I wrote myself", from = null)
        arrives("hello")
        lines(1)
        soon("one reply") { replies == listOf("Hi") }
    }

    @Test fun aGroupIsOnlyAnsweredWhenAllowed() {
        val id = save(Action.Reply("Hi"))
        arrives("hello", group = true)
        assertTrue("it came from a group" in lines(1).first())
        assertEquals(emptyList(), replies)
        save(Action.Reply("Hi", groups = true), id = id)
        arrives("hello", group = true)
        lines(2)
        soon("the reply") { replies == listOf("Hi") }
    }

    @Test fun aReplyThatCannotGoOutFails() {
        save(Action.Reply("Hi"))
        arrives("hello", button = false)
        assertTrue("has no reply button" in lines(1).first())
        arrives("hello", pending = PendingIntent.FLAG_IMMUTABLE, chat = "3")
        assertTrue("has no reply button" in lines(2).first())
        assertEquals(emptyList(), replies)
    }

    private companion object {
        var tests = 0L
    }
}
