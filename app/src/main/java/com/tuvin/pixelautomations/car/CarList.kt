package com.tuvin.pixelautomations.car

import android.content.Context
import android.media.MediaDescription
import android.media.browse.MediaBrowser.MediaItem
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.core.net.toUri
import androidx.core.os.bundleOf
import com.tuvin.pixelautomations.R
import com.tuvin.pixelautomations.actions.ShizukuShell
import com.tuvin.pixelautomations.editor.about
import com.tuvin.pixelautomations.editor.gaps
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.EventFilter
import com.tuvin.pixelautomations.model.SendVia
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.everyStep
import com.tuvin.pixelautomations.model.sends
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.setup.t
import java.text.Normalizer

/**
 * An automation as the car may name it, where others read along. One without a name is called by what it does. A web address in there may
 * hold a key, so no more of it is left than says whose it is.
 */
fun Automation.forTheCar(): Automation = copy(
    name = sites(name),
    trigger = when (val it = trigger) {
        is Trigger.Email -> it.copy(subjectContains = sites(it.subjectContains))
        is Trigger.Message -> it.copy(contains = sites(it.contains))
        is Trigger.Notification -> it.copy(contains = sites(it.contains))
        is Trigger.Calendar -> it.copy(which = it.which.forTheCar())
        else -> it
    },
    actions = actions.map {
        when (it) {
            is Action.OpenUrl -> it.copy(url = whose(it.url))
            is Action.Webhook -> it.copy(url = whose(it.url))
            is Action.ShowNotification -> it.copy(title = sites(it.title))
            is Action.Speak -> it.copy(text = sites(it.text))
            is Action.CopyToClipboard -> it.copy(text = sites(it.text))
            is Action.Reply -> it.copy(text = sites(it.text))
            is Action.RunAutomation -> it.copy(name = sites(it.name))
            is Action.If -> (it.condition as? Condition.InCalendar)?.let { c -> it.copy(condition = c.copy(which = c.which.forTheCar())) } ?: it
            else -> it
        }
    },
)

/** The name of a calendar can be somebody's address. */
private fun EventFilter.forTheCar() = copy(contains = sites(contains), calendars = emptyList())

private fun whose(address: String): String = address.toUri().run { if (scheme?.lowercase() in setOf("http", "https")) host else scheme }.orEmpty()

/** The same for a web address in a [text]. It may have spaces in it, so what follows goes too, up to the next arrow or dot. */
fun sites(text: String): String =
    text.replace(Regex("""\w+://(?:[^/\s]*@)?(\[[^\]\s]*\]|[^/\s?#:]+).*?(?= [→·] |$)""", RegexOption.DOT_MATCHES_ALL), "$1")

/** The saved automations as the car shows them, on pages like those of a music library. [all]: every one of them. */
class CarList(private val ctx: Context, private val all: List<Automation>) {
    /** Whether Android lets the app open something by itself. */
    private val mayOpen by lazy { Permissions.granted(ctx, Permissions.ACCESSIBILITY) }
    private val shizuku by lazy { ShizukuShell.permitted() }

    /** The newest one first. Left out are those that would need someone at the phone. */
    private val shown = all.asReversed().filter(::runsAlone)

    val isEmpty: Boolean get() = shown.isEmpty()

    /** What stands on [page]. */
    fun on(page: String): List<MediaItem> {
        val (shortcuts, automations) = shown.partition { it.trigger == Trigger.Manual }
        return when (page) {
            HOME -> listOfNotNull(
                tab(SHORTCUTS, t("Shortcuts"), R.drawable.ic_car_shortcuts, GRID).takeIf { shortcuts.isNotEmpty() },
                tab(AUTOMATION, t("Automation"), R.drawable.ic_car_automation, LIST).takeIf { automations.isNotEmpty() },
            )
            SHORTCUTS -> shortcuts.map { entry(it) }
            AUTOMATION -> automations.map { entry(it, it.forTheCar().about()) }
            else -> shown.filter { page == ASK + it.id }.map {
                item(SEND + it.id, t("Run “%s”", it.forTheCar().title), t("It sends a message without asking again."), CarPictures.of(ctx, it))
            }
        }
    }

    /** The one that a tap on the entry [id] runs. */
    fun tapped(id: String?): Automation? = shown.firstOrNull { id == (if (it.sends(all)) SEND else RUN) + it.id }

    /**
     * What [said] may mean: the one to run, none, or several with the same name. Only letters and figures count. One letter may have been
     * misheard in a longer name, or the name may be among what the assistant takes for a [song], unless that leaves a doubt or a message
     * would go out.
     */
    fun called(said: String, song: List<String> = emptyList()): List<Automation> {
        val name = letters(said)
        if (name.isEmpty()) return emptyList()
        // Among those that aren't shown, too: one of them may be meant.
        val same = all.filter { letters(it.forTheCar().title) == name }
        if (same.size > 1) return same
        val others = song.map(::letters).filter { it.isNotEmpty() }
        val a = same.singleOrNull()
            ?: all.singleOrNull { it.forTheCar().title.let { title -> nearly(title, said) || letters(title) in others } }?.takeUnless { it.sends(all) }
        return listOfNotNull(a.takeIf { it in shown })
    }

    /** Whether [a] gets to its end without a tap on the phone, together with those it runs. */
    private fun runsAlone(a: Automation): Boolean {
        val ids = mutableSetOf(a.id)
        // What the trigger lacks doesn't matter for a tap.
        return everyStep(a.actions, all, ids).all(::runsAlone) && all.none { it.id in ids && it.gaps(all).any { gap -> gap.at.isNotEmpty() } }
    }

    private fun runsAlone(step: Action) = when (step) {
        is Action.ChooseFromMenu, is Action.Ring -> false
        // The other apps can't send while the phone is locked, and Telegram always asks for the chat.
        is Action.SendLocation -> step.via == SendVia.SMS
        is Action.SetRadio, is Action.ForceStop -> shizuku
        else -> mayOpen || !Permissions.opens(step)
    }

    private fun tab(id: String, title: String, @DrawableRes icon: Int, style: Int) =
        item(id, title, null, "android.resource://${ctx.packageName}/drawable/${ctx.resources.getResourceEntryName(icon)}".toUri(), style)

    /** A tap runs it. One that sends a message opens a page that asks first, so that a slip of the finger doesn't send it. */
    private fun entry(a: Automation, about: String? = null): MediaItem {
        val asks = a.sends(all)
        return item((if (asks) ASK else RUN) + a.id, a.forTheCar().title, about, CarPictures.of(ctx, a), LIST.takeIf { asks })
    }

    /** [opens]: how the entries of the page look that it opens. Null: it runs something. */
    private fun item(id: String, title: String, about: String?, picture: Uri, opens: Int? = null): MediaItem {
        val text = MediaDescription.Builder().setMediaId(id).setTitle(title).setSubtitle(about).setIconUri(picture)
        if (opens != null) text.setExtras(bundleOf(STYLE_OF_WHAT_RUNS to opens, STYLE_OF_WHAT_OPENS to opens))
        return MediaItem(text.build(), if (opens == null) MediaItem.FLAG_PLAYABLE else MediaItem.FLAG_BROWSABLE)
    }

    companion object {
        /** The page with the tabs. */
        const val HOME = "home"
        private const val SHORTCUTS = "shortcuts"
        private const val AUTOMATION = "automation"

        // Before an automation's number: a tap runs it, opens the page that asks before a message is sent, or says yes there.
        private const val RUN = "run/"
        const val ASK = "ask/"
        private const val SEND = "send/"

        // As Android Auto knows them, from MediaConstants in androidx.media.
        private const val STYLE_OF_WHAT_RUNS = "android.media.browse.CONTENT_STYLE_PLAYABLE_HINT"
        private const val STYLE_OF_WHAT_OPENS = "android.media.browse.CONTENT_STYLE_BROWSABLE_HINT"
        private const val LIST = 1
        private const val GRID = 2

        /** Accents and vowel points become characters of their own, which are no letters. */
        private fun letters(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).lowercase().filter(Char::isLetterOrDigit)

        /** Whether one letter is another, missing or too much. */
        private fun nearly(title: String, said: String): Boolean {
            val (a, b) = letters(title) to letters(said)
            val start = a.commonPrefixWith(b).length
            val end = a.drop(start).commonSuffixWith(b.drop(start)).length
            return minOf(a.length, b.length) >= 5 && maxOf(a.length, b.length) - start - end <= 1 && exactly(title) == exactly(said)
        }

        /** What has to be right: “Door 2” isn't “Door 3”, and “Door A” isn't “Door B”. */
        private fun exactly(text: String) = text.split(' ').map(::letters).filter { it.length == 1 || it.any(Char::isDigit) }
    }
}
