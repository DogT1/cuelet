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
import android.os.Bundle
import android.os.Looper
import android.os.Parcel
import android.os.Process
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.core.app.ApplicationProvider
import com.tuvin.pixelautomations.actions.ActionRunner
import com.tuvin.pixelautomations.actions.Details
import com.tuvin.pixelautomations.actions.RunReport
import com.tuvin.pixelautomations.actions.reason
import com.tuvin.pixelautomations.editor.Draft
import com.tuvin.pixelautomations.editor.details
import com.tuvin.pixelautomations.editor.isComplete
import com.tuvin.pixelautomations.engine.ConfirmReceiver
import com.tuvin.pixelautomations.engine.Engine
import com.tuvin.pixelautomations.engine.MenuReceiver
import com.tuvin.pixelautomations.engine.NotifListener
import com.tuvin.pixelautomations.engine.PendingMenus
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.Apps
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.AutomationRow
import com.tuvin.pixelautomations.model.Detail
import com.tuvin.pixelautomations.model.Into
import com.tuvin.pixelautomations.model.MenuOption
import com.tuvin.pixelautomations.model.RunMode
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.setup.bare
import com.tuvin.pixelautomations.triggers.plain
import com.tuvin.pixelautomations.ui.DetailNames
import com.tuvin.pixelautomations.ui.behindInserted
import com.tuvin.pixelautomations.ui.tidy
import com.tuvin.pixelautomations.ui.with
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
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
import java.io.IOException
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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

    /** How many there are when nothing comes any more. */
    private fun runs(): Int {
        soon("the engine rests") { Engine.scope.coroutineContext.job.children.none() }
        return log().size
    }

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
        assertFalse(notifications().single().extras.toString().run { "secret" in this || "Dana" in this })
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

    /** What the question, or each menu, says below its title. */
    private fun asked() = notifications().filter { it.deleteIntent != null }.map { it.extras.getCharSequence(Notification.EXTRA_TEXT).toString().plain() }

    /** The question is one for all chats: the newest message is the one that gets the reply. */
    @Test fun theQuestionSaysWhoGetsTheReply() {
        val answers = save(Action.Reply("Hi $sender", groups = true), trigger = Trigger.Manual)
        save(Action.RunAutomation(answers, "It"), mode = RunMode.AFTER_CONFIRMATION)
        arrives("hello")
        soon("the question") { asked() == listOf("Message (WhatsApp) · Dana") }
        arrives("hello", chat = "3", group = true)
        soon("the group's") { asked() == listOf("Message (WhatsApp) · Family: Dana") }
        val outdated = notifications().single().contentIntent
        arrives("hello", from = "Tom", chat = "2")
        soon("the other one's") { asked() == listOf("Message (WhatsApp) · Tom") }
        assertFailsWith<PendingIntent.CanceledException>("a watch may still show it for a moment") { outdated.send() }
        notifications().single().contentIntent.send()
        soon("the reply") { replies == listOf("Hi Tom") }
        assertFalse("Tom" in log().toString() || "Dana" in log().toString(), log().toString())
    }

    @Test fun aGroupThatGetsNoReplyIsNotNamed() {
        save(Action.Reply("Hi"), mode = RunMode.AFTER_CONFIRMATION)
        arrives("hello", group = true)
        soon("the question") { asked() == listOf("Message (WhatsApp)") }
    }

    /** A tap or a swipe takes a moment to arrive. Meanwhile the next message may have put its own question there. */
    @Test fun anAnswerOnlyCountsForItsOwnQuestion() {
        save(Action.Reply("Hi $sender"), mode = RunMode.AFTER_CONFIRMATION)
        arrives("hello")
        soon("the question") { asked() == listOf("Message (WhatsApp) · Dana") }
        val late = notifications().single().run { listOf(contentIntent, deleteIntent) }.map { shadowOf(it).savedIntent }
        arrives("hello", from = "Tom", chat = "2")
        soon("the next one") { asked() == listOf("Message (WhatsApp) · Tom") }
        late.forEach(app::sendBroadcast)
        assertEquals(2, runs(), "neither ran")
        assertEquals(listOf("Message (WhatsApp) · Tom"), asked())
        assertEquals(0, notifications().single().flags and Notification.FLAG_AUTO_CANCEL, "or Android would take this one away after a tap on the one before")
        val run = notifications().single().contentIntent
        run.send()
        assertFailsWith<PendingIntent.CanceledException>("a second tap") { run.send() }
        soon("the reply") { replies == listOf("Hi Tom") }
        assertEquals(3, runs())
        assertEquals(emptyList(), notifications().map { it.extras.getCharSequence(Notification.EXTRA_TEXT).toString() }, "and says nothing")
    }

    /** Whoever tapped Run would believe that it is on its way. */
    @Test fun afterATapCueletSaysIfNoReplyWentOut() {
        save(Action.Reply("Hi"), mode = RunMode.AFTER_CONFIRMATION)
        fun tapRun(times: Int) {
            arrives("hello $times")
            soon("the question") { asked().size == 1 }
            notifications().single { it.deleteIntent != null }.contentIntent.send()
            assertEquals(2 * times, runs())
        }
        tapRun(1)
        assertEquals(1, replies.size)
        assertEquals(0, notifications().size)
        tapRun(2)
        assertEquals(1, replies.size)
        assertTrue("less than 5 minutes ago" in notifications().single().extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }

    @Test fun aMenuSaysWhoGetsTheReplyToo() {
        save(Action.ChooseFromMenu("Answer?", listOf(MenuOption("Busy", listOf(Action.Reply("Busy"))))))
        arrives("hello")
        arrives("hello", from = "Tom", chat = "2")
        soon("both menus") { asked().sorted() == listOf("Test · Dana", "Test · Tom") }
    }

    /** The menu stays there, but what it would go on with was only in memory. */
    @Test fun aMenuFromBeforeAndroidClosedCueletSaysSo() {
        save(Action.ChooseFromMenu("Answer?", listOf(MenuOption("Busy", listOf(Action.Reply("Busy"))))))
        arrives("hello")
        soon("the menu") { asked().size == 1 }
        val busy = notifications().single { it.deleteIntent != null }.actions.single().actionIntent
        fun forgotten() = log().filter { it.result.startsWith("Not run: what started it was forgotten") }
        app.sendBroadcast(Intent(shadowOf(busy).savedIntent).putExtra(MenuReceiver.EXTRA_TOKEN, 1)) // not a number of this process
        soon("the log says so") { forgotten().singleOrNull()?.trigger == "Chose “Busy”" }
        soon("and a notification") { notifications().any { it.extras.getCharSequence(Notification.EXTRA_TITLE).toString() == "“Test” failed" } }
        assertEquals(emptyList(), replies)
        repeat(2) { busy.send() }
        soon("the reply") { replies == listOf("Busy") }
        runs()
        assertEquals(1, forgotten().size, "a second tap is none of these")
    }

    /** Menus from before Android closed Cuelet may still be there. With their numbers used again, a tap on one could answer someone else. */
    @Test fun menuNumbersDontStartFromOneAgain() = assertTrue(PendingMenus.put(Automation(name = "Test", trigger = Trigger.Manual), 0) > 1_000_000)

    @Test fun twoMessagesAtOnceDontMixUpTheQuestion() {
        val id = save(Action.Reply("Hi"), mode = RunMode.AFTER_CONFIRMATION)
        repeat(60) {
            arrives("hello $it")
            arrives("hello $it", from = "Tom", chat = "2")
            soon("both have asked") { log().size == 2 * (it + 1) }
            assertEquals("Message (WhatsApp) · ${Engine.asked.getValue(id).details.replyTo}", notifications().single().extras.getCharSequence(Notification.EXTRA_TEXT).toString().plain())
        }
    }

    /** Android quotes an address with a space in the site's name, for one. */
    @Test fun anAddressThatCannotBeReadStaysOutOfTheLog() = with(ActionRunner) {
        val report = RunReport().apply { inserted = true }
        assertFalse("secret" in report.safe(IOException("http://a b/?q=secret")).reason)
        assertEquals("timeout", report.safe(IOException("timeout")).reason)
    }

    @Test fun runByHandTheNamesStandInForTheDetails() = runBlocking {
        val a = Automation(name = "Test", trigger = Trigger.Message(), actions = listOf(Action.CopyToClipboard("$sender!"), Action.Reply("Hi")))
        Engine.run(app, a, "Run Now", notify = false)
        assertEquals("[Sender]!", clipboard())
        assertTrue("Nothing to reply to" in log().single().result, log().single().result)
        assertEquals(emptyList(), replies)
    }

    // ---- From a notification of any app ----

    private val began = System.currentTimeMillis()
    private var clock = began

    private fun posts(text: String, pkg: String = "a.b", id: Int = 1, set: Notification.Builder.() -> Unit = {}) = StatusBarNotification(
        pkg, pkg, id, null, Process.myUid(), 0, 0,
        Notification.Builder(app, "c").setSmallIcon(android.R.drawable.ic_dialog_email).setContentTitle("Parcel").setContentText(text).apply(set).build(),
        Process.myUserHandle(), ++clock,
    )

    private fun shows(text: String, pkg: String = "a.b", id: Int = 1, set: Notification.Builder.() -> Unit = {}) =
        posts(text, pkg, id, set).also(listener::onNotificationPosted)

    private fun waitFor(trigger: Trigger, vararg steps: Action) = save(*steps, trigger = trigger).also {
        soon("the listener knows it") { listener.waitsFor("a.b") }
    }

    @Test fun aNotificationReachesTheStepsButNotTheLog() {
        waitFor(Trigger.Notification(listOf(AppRef("a.b", "Parcels")), contains = "secret"), Action.CopyToClipboard("${Detail.TITLE.mark}: ${Detail.TEXT.mark} (${Detail.APP.mark})"))
        shows("nothing")
        shows("the secret", pkg = "c.d")
        shows("the secret 1", id = 2) { setOngoing(true) }
        shows("the secret 2", id = 3) { setProgress(100, 40, false) }
        shows("the secret 3", id = 4) { setCategory(Notification.CATEGORY_TRANSPORT) }
        shows("the secret 4", id = 5) { setGroup("g").setGroupSummary(true) }
        shows("the secret 5", id = 6) { setProgress(0, 0, true) }
        shows("the secret 6", id = 7) { setProgress(100, 100, false).setCategory(Notification.CATEGORY_PROGRESS) }
        lines(1)
        assertEquals("Parcel: the secret 6 (a.b)", clipboard(), "a download that is done")
        assertFalse("secret" in log().toString(), log().toString())
    }

    @Test fun cueletsOwnNotificationsAndThoseOfNobodyAreNotRead() {
        val id = waitFor(Trigger.Notification(any = true, contains = "secret"), Action.CopyToClipboard("x"))
        assertFalse(listener.waitsFor(app.packageName))
        shows("the secret", pkg = app.packageName)
        shows("the secret")
        lines(1)
        runBlocking { app.repo.save(app.repo.get(id)!!.copy(enabled = false)) }
        soon("switched off, it waits for nothing") { !listener.waitsFor("a.b") }
    }

    @Test fun whatOnlyShowsWhenItIsOpenedCountsToo() {
        waitFor(Trigger.Notification(listOf(AppRef("a.b", "Parcels")), contains = "delivered"), Action.CopyToClipboard(Detail.TEXT.mark))
        shows("2 updates") { setStyle(Notification.InboxStyle().addLine("Shoes: delivered").addLine("Book: on its way")) }
        lines(1)
        assertEquals("Shoes: delivered\nBook: on its way", clipboard())
        shows("DHL", id = 2) { setStyle(Notification.BigTextStyle().setBigContentTitle("It was delivered").bigText("Behind the door")) }
        lines(2)
        soon("its text") { clipboard() == "Behind the door" }
        ShadowSystemClock.advanceBy(Duration.ofMinutes(1))
        shows("2 updates") { setStyle(Notification.InboxStyle().addLine("Shoes: delivered").addLine("Book: delivered")) }
        lines(3)
        soon("only a line is new") { clipboard() == "Shoes: delivered\nBook: delivered" }
    }

    /** Android 16's way to show how far a delivery has come. Pinned, it stays there like a route. */
    @Test fun theBarOfADeliveryIsNoDownload() {
        waitFor(Trigger.Notification(listOf(AppRef("a.b", "Parcels"))), Action.CopyToClipboard(Detail.TEXT.mark))
        fun way(text: String, id: Int, pinned: Boolean) = shows(text, id = id) {
            setProgress(100, 75, false).setOngoing(pinned).addExtras(Bundle().apply { putString(Notification.EXTRA_TEMPLATE, "android.app.Notification\$ProgressStyle") })
        }
        way("pinned", 1, pinned = true)
        way("out for delivery", 2, pinned = false)
        assertEquals(1, runs())
        assertEquals("out for delivery", clipboard())
    }

    /** Android only takes one of the two flags away when a service lets go of its notification, and hands that out again. */
    @Test fun whatAServiceLeavesBehindCounts() {
        waitFor(Trigger.Notification(listOf(AppRef("a.b", "Backup")), contains = "e"), Action.CopyToClipboard(Detail.TEXT.mark))
        fun shows(text: String, service: Boolean, set: Notification.Builder.() -> Unit = {}) = shows(text) {
            setFlag(Notification.FLAG_FOREGROUND_SERVICE, service).setFlag(Notification.FLAG_NO_CLEAR, true).set()
        }
        shows("The backup has begun", service = true)
        shows("The backup is done", service = true)
        assertEquals(0, runs(), "it still goes on")
        clock--
        shows("The backup is done", service = false)
        lines(1)
        assertEquals("The backup is done", clipboard())
        ShadowSystemClock.advanceBy(Duration.ofMinutes(2))
        shows("The next song", service = false) { setStyle(Notification.MediaStyle()) }
        shows("The next one", service = false) { setStyle(Notification.MediaStyle()).setCategory(Notification.CATEGORY_SERVICE) }
        assertEquals(1, runs(), "paused music")
    }

    @Test fun whatAndroidTookAwayIsNotNewWhenItComesBack() {
        waitFor(Trigger.Notification(listOf(AppRef("a.b", "Doors"))), Action.CopyToClipboard("x"))
        fun again(reason: Int) {
            ShadowSystemClock.advanceBy(Duration.ofMinutes(2))
            listener.onNotificationRemoved(posts("Someone is there") { setWhen(1) }, null, reason)
            shows("Someone is there") { setWhen(1) }
        }
        shows("Someone is there") { setWhen(1) }
        assertEquals(1, runs())
        again(NotificationListenerService.REASON_LOCKDOWN)
        again(NotificationListenerService.REASON_SNOOZED)
        again(NotificationListenerService.REASON_PACKAGE_CHANGED)
        assertEquals(1, runs())
        again(NotificationListenerService.REASON_CANCEL)
        assertEquals(2, runs(), "swiped away, and then a new one")
    }

    /** An app can take away what is snoozed, and nobody is told. Its next one shows another time. */
    @Test fun whatComesAfterASnoozedOneIsNew() {
        waitFor(Trigger.Notification(listOf(AppRef("a.b", "Shop")), contains = "delivered"), Action.CopyToClipboard("x"))
        fun day(at: Long, runs: Int, vararg lines: String) {
            ShadowSystemClock.advanceBy(Duration.ofMinutes(2))
            shows(lines.first()) { if (lines.size > 1) setStyle(Notification.InboxStyle().apply { lines.forEach(::addLine) }); setWhen(at) }
            assertEquals(runs, runs(), "$at")
            listener.onNotificationRemoved(posts("") { setWhen(at) }, null, NotificationListenerService.REASON_SNOOZED)
        }
        day(1, runs = 1, "The milk was delivered")
        day(1, runs = 1, "The milk was delivered") // it comes back
        day(2, runs = 2, "The milk was delivered")
        day(3, runs = 2, "Eggs: on their way", "The milk was delivered") // or its app only added something
    }

    /** Chat apps show what is still unread again when the next message comes, even if it was swiped away. */
    @Test fun aMessageCountsOnceAndNotIfItWasThereBefore() {
        waitFor(Trigger.Notification(listOf(AppRef("a.b", "Chat"))), Action.CopyToClipboard("x"))
        chat("Tom" to -3_600_000, id = 2)
        chat("Ron" to -30_000, id = 3)
        assertEquals(0, runs(), "sent before the automation was there")
        chat("Dana" to -1_000)
        assertEquals(1, runs(), "the clocks of two phones are never the same")
        ShadowSystemClock.advanceBy(Duration.ofMinutes(10))
        listener.onNotificationRemoved(posts(""), null, NotificationListenerService.REASON_CANCEL)
        chat("Dana" to -1_000)
        assertEquals(1, runs(), "swiped away, and shown again")
        chat("Dana" to -1_000, "Dana" to 2)
        assertEquals(2, runs())
    }

    /** Android then hands out everything from the meantime, with the time at which it was posted. */
    @Test fun lockdownMakesNoMessageYounger() {
        waitFor(Trigger.Notification(listOf(AppRef("a.b", "Chat"))), Action.CopyToClipboard("x"))
        ShadowSystemClock.advanceBy(Duration.ofHours(1))
        clock -= 1_800_000
        chat("Dana" to -5_400_000)
        assertEquals(0, runs(), "half an hour older than the automation")
        chat("Tom" to -1_800_000, id = 2)
        assertEquals(1, runs())
    }

    @Test fun afterARestartOnlyNewMessagesCount() {
        waitFor(Trigger.Notification(listOf(AppRef("a.b", "Chat"))), Action.CopyToClipboard("x"))
        ShadowSystemClock.advanceBy(Duration.ofHours(1))
        chat("Dana" to -180_000)
        chat("Tom" to -120_000, id = 2)
        assertEquals(2, runs(), "there was no reception")
        chat("Ron" to -30_000, id = 4)
        assertEquals(3, runs())
        val restarted = Robolectric.setupService(NotifListener::class.java)
        soon("it knows it, too") { restarted.waitsFor("a.b") }
        chat("Dana" to -180_000, on = restarted)
        chat("Tom" to -120_000, id = 3, on = restarted)
        chat("Ron" to -30_000, id = 4, on = restarted)
        assertEquals(3, runs(), "a phone may restart in half a minute")
        chat("Tom" to -120_000, "Tom" to 6, id = 3, on = restarted)
        assertEquals(4, runs())
    }

    @Test fun anAppMayPutSomethingElseInPlaceOfTheTime() {
        waitFor(Trigger.Notification(listOf(AppRef("a.b", "Chat"))), Action.CopyToClipboard("x"))
        chat("Dana" to 7, began = 0)
        chat("Tom" to 8, id = 2, began = 0)
        chat("Ron" to 9, id = 3, began = Long.MAX_VALUE / 2)
        assertEquals(3, runs())
        listener.onNotificationRemoved(posts(""), null, NotificationListenerService.REASON_CANCEL)
        chat("Dana" to 7, began = 0)
        assertEquals(3, runs(), "less than a minute ago")
        ShadowSystemClock.advanceBy(Duration.ofMinutes(2))
        listener.onNotificationRemoved(posts(""), null, NotificationListenerService.REASON_CANCEL)
        chat("Dana" to 7, began = 0)
        assertEquals(4, runs(), "nothing tells it from a new one")
    }

    @Test fun anOlderMessageIsNotNewWhenTheNewestIsDeleted() {
        waitFor(Trigger.Notification(listOf(AppRef("a.b", "Chat"))), Action.CopyToClipboard("x"))
        chat("Dana" to 1, "Dana" to 2, "Dana" to 3)
        assertEquals(1, runs())
        ShadowSystemClock.advanceBy(Duration.ofMinutes(2))
        chat("Dana" to 1, "Dana" to 2, title = "Dana (2 messages)")
        chat("Dana" to 1)
        assertEquals(1, runs())
        chat("Dana" to 1, "Dana" to 4)
        assertEquals(2, runs())
    }

    /** A step may have been written for another trigger, or for a shortcut that several run. */
    @Test fun everyTriggerWithAMessageTellsTheSame() {
        val all = "$sender: $message, ${Detail.TITLE.mark}: ${Detail.TEXT.mark}"
        waitFor(Trigger.Notification(listOf(AppRef("a.b", "Chat"))), Action.CopyToClipboard(all))
        chat("Dana" to 1)
        lines(1)
        assertEquals("Dana: hello 1, Dana: hello 1", clipboard()?.bare())
        save(Action.CopyToClipboard(all))
        arrives("are you there?")
        lines(2)
        assertEquals("Dana: are you there?, Dana: are you there?", clipboard()?.bare())
    }

    /** A chat app that nobody knows. Each message is by whom and when, in milliseconds from [began], and null is oneself. */
    private fun chat(
        vararg messages: Pair<String?, Int>, id: Int = 1, title: String? = null, group: Boolean = false, began: Long = this.began, on: NotifListener = listener,
    ) = on.onNotificationPosted(
        posts("", id = id) {
            button(id)
            setStyle(
                Notification.MessagingStyle(Person.Builder().setName("Me").build()).setConversationTitle(title).setGroupConversation(group).also { style ->
                    messages.forEach { (from, at) -> style.addMessage("hello $at", began + at, from?.let { Person.Builder().setName(it).build() }) }
                },
            )
        },
    )

    private fun Notification.Builder.button(id: Int) {
        val answer = PendingIntent.getBroadcast(app, 100 + id, Intent("answer").setPackage(app.packageName), PendingIntent.FLAG_MUTABLE)
        addAction(Notification.Action.Builder(null as Icon?, "Reply", answer).addRemoteInput(RemoteInput.Builder("answer").build()).build())
    }

    @Test fun aReplyWorksInOtherChatAppsButNotInWhatMayBeAGroup() {
        waitFor(Trigger.Notification(listOf(AppRef("a.b", "Chat"))), Action.Reply("Hi"))
        shows("hello")
        assertTrue("has no reply button" in lines(1).first())
        shows("hello", id = 2) { button(2) }
        assertTrue("doesn't say whether" in lines(2).first())
        val groups = listOf("#general" to "Dana", "#marketing" to "mark", "Dana, Tom, Ron" to "Tom", "Dance class" to "Dan", "שיפוצים" to "שי", "Team" to "")
        groups.forEachIndexed { i, (title, from) ->
            chat(from to 1, id = 3 + i, title = title)
            assertTrue("it came from a group" in lines(3 + i).first(), title)
        }
        chat("Tom" to 1, "Dana" to 2, id = 10)
        chat("Tom" to 1, "Dana" to 2, id = 11, title = "Dana")
        assertTrue(lines(10).take(2).all { "it came from a group" in it }, "two write there")
        assertEquals(emptyList(), replies)
        ShadowSystemClock.advanceBy(Duration.ofMinutes(1))
        chat("Dana" to 1, null to 2, "Dana" to 3, id = 12, title = "Dana (2 messages)")
        chat("Noa (2nd floor)" to 1, id = 13, title = "Noa (2nd floor)")
        chat("שי" to 1, id = 14, title = "\u200Fשי\u200F (2 הודעות)")
        chat("Gil" to 1, "Me" to 2, "Gil" to 3, id = 15)
        chat("Roni" to 1, "\u200FRoni" to 2, id = 16)
        chat("גל" to 1, id = 17, title = "\u061Cגל (שתי הודעות)")
        lines(16)
        soon("the replies") { replies.size == 6 }
    }

    @Test fun aGroupGetsOneReplyWhoeverWrites() {
        waitFor(Trigger.Notification(listOf(AppRef("a.b", "Chat"))), Action.Reply("Hi", groups = true))
        listOf("Dana", "Tom", "Ron").forEachIndexed { i, from ->
            chat(from to i + 1, id = i, title = "Family (${i + 1} messages)", group = true)
            lines(i + 1)
        }
        assertTrue(lines(3).take(2).all { "less than 5 minutes ago" in it })
        soon("the reply") { replies.size == 1 }
        chat("Dana" to 4, id = 4)
        chat("Dana" to 5, id = 5, title = "Work", group = true)
        lines(5)
        soon("she writes in other chats, too") { replies.size == 3 }
    }

    @Test fun nobodyGetsTwoRepliesWhereEveryMessageIsANewNotification() {
        waitFor(Trigger.Notification(listOf(AppRef("a.b", "Chat"))), Action.Reply("Hi"))
        chat("Dana" to 1, id = 1)
        lines(1)
        chat("Dana" to 2, id = 2)
        assertTrue("less than 5 minutes ago" in lines(2).first())
        chat("Tom" to 3, id = 3)
        lines(3)
        soon("the reply to each") { replies.size == 2 }
    }

    /** Contents as they arrive if only the app that sent them knows what they are. */
    private fun unreadable(extras: Bundle) = Parcel.obtain().run {
        writeBundle(extras)
        setDataPosition(0)
        readBundle(object : ClassLoader(null) {})!!
    }

    @Test fun anUnreadableNotificationDoesNotStopTheApp() {
        waitFor(Trigger.Notification(any = true, contains = "hello"), Action.CopyToClipboard("x"))
        shows("hello") { addExtras(unreadable(Bundle().apply { putParcelableArray(Notification.EXTRA_MESSAGES, arrayOf(Intent())) })) }
        val forWatch = Bundle().apply { putParcelableArrayList("actions", arrayListOf(Intent())) }
        shows("hello", id = 2) { addExtras(unreadable(Bundle().apply { putBundle("android.wearable.EXTENSIONS", forWatch) })) }
        lines(1)
    }

    @Test fun anUnreadableAutomationDoesNotStopTheApp() {
        waitFor(Trigger.Notification(listOf(AppRef("a.b", "Chat"))), Action.CopyToClipboard("x"))
        val failed = mutableListOf<Throwable>()
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> failed += e }
        try {
            runBlocking { app.db.automations().insert(AutomationRow(json = "{")) }
            repeat(50) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before)
        }
        assertEquals(emptyList(), failed)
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
