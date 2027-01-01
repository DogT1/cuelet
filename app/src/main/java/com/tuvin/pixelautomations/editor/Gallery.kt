package com.tuvin.pixelautomations.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.AlarmEvent
import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.Apps
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.CalendarEvent
import com.tuvin.pixelautomations.model.CallEvent
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.Detail
import com.tuvin.pixelautomations.model.LevelCondition
import com.tuvin.pixelautomations.model.MediaCommand
import com.tuvin.pixelautomations.model.MenuOption
import com.tuvin.pixelautomations.model.Place
import com.tuvin.pixelautomations.model.PutBack
import com.tuvin.pixelautomations.model.Radio
import com.tuvin.pixelautomations.model.RingerMode
import com.tuvin.pixelautomations.model.RunMode
import com.tuvin.pixelautomations.model.TimeWindow
import com.tuvin.pixelautomations.model.Toggle
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.Turn
import com.tuvin.pixelautomations.model.VolumeStream
import com.tuvin.pixelautomations.model.label
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.Glyphs
import com.tuvin.pixelautomations.ui.Hue
import com.tuvin.pixelautomations.ui.LargeTitle
import com.tuvin.pixelautomations.ui.PageBar
import com.tuvin.pixelautomations.ui.besideBars
import com.tuvin.pixelautomations.ui.signals

/** The tab with the ready-made ones, or the page in the classic design. */
const val GALLERY = 3

/**
 * Ready-made ones to begin with, in groups. Each opens in the editor, where a place, an app or a person may still have to be chosen, and
 * nothing is kept before someone has seen it there. [textApp]: the phone's own app for texts.
 */
fun gallery(textApp: String): List<Pair<String, List<Automation>>> {
    fun idea(
        name: String, symbol: String, hue: Hue, trigger: Trigger, vararg steps: Action, mode: RunMode = RunMode.IMMEDIATELY, back: PutBack? = null,
    ) = Automation(name = name, trigger = trigger, actions = steps.asList(), runMode = mode, notifyWhenRun = false, color = hue.name, symbol = symbol, putBack = back)
    fun say(text: String) = Action.If(Condition.Headphones(), listOf(Action.Speak(text)))
    val messages = listOf(textApp, Apps.WHATSAPP).distinct()
    return listOf(
        t("Every Day") to listOf(
            idea(
                t("Good Night"), "moon", Hue.INDIGO, Trigger.TimeOfDay(22, 30),
                Action.SetDnd(true), Action.SetRadio(Radio.DARK_MODE, Toggle.ON), Action.Brightness(10), back = PutBack(),
            ),
            idea(
                t("Good Morning"), "sun", Hue.AMBER, Trigger.Alarm(AlarmEvent.STOPPED), // not after a nap
                Action.If(Condition.TimeBetween(TimeWindow(4 * 60, 12 * 60)), listOf(Action.Speak(t("Good morning. It is %s.", Detail.TIME.mark)))),
            ),
            idea(
                t("Quiet in Meetings"), "calendar", Hue.RED, Trigger.Calendar(),
                Action.If(Condition.DndOn(false), listOf(Action.SetRinger(RingerMode.VIBRATE))), back = PutBack(), // it may be quieter already
            ),
            idea(
                t("Ten Minutes Before"), "timer", Hue.TEAL, Trigger.Calendar(CalendarEvent.BEFORE, 10),
                Action.ShowNotification(Detail.TITLE.mark, "${Detail.BEGINS.mark} ${Detail.PLACE.mark}"),
            ),
            idea(t("Drink Water"), "coffee", Hue.CYAN, Trigger.Every(60), Action.ShowNotification(t("Time for a glass of water"))),
            idea(
                t("Plug In for the Night"), "battery", Hue.GREEN, Trigger.TimeOfDay(22, 0),
                Action.If(
                    Condition.BatteryBelow(40),
                    listOf(Action.If(Condition.Charging(false), listOf(Action.ShowNotification(t("Plug in the phone"), t("The battery is at %s.", Detail.BATTERY.mark))))),
                ),
            ),
        ),
        t("On the Way") to listOf(
            idea(t("Quiet at Work"), "work", Hue.BLUE, Trigger.Arrive(Place.NONE), Action.SetRinger(RingerMode.VIBRATE), back = PutBack()),
            idea(t("On My Way"), "walk", Hue.TEAL, Trigger.Leave(Place.NONE), Action.SendSms(body = t("I'm on my way"), includeLocation = false), mode = RunMode.AFTER_CONFIRMATION),
            idea(t("Music in the Car"), "car", Hue.ORANGE, Trigger.AndroidAuto(), Action.SetVolume(VolumeStream.MEDIA, 80), Action.Media(MediaCommand.PLAY)),
            idea(t("Music in My Ears"), "headphones", Hue.PINK, Trigger.Headphones(), Action.SetVolume(VolumeStream.MEDIA, 40), Action.Media(MediaCommand.PLAY)),
        ),
        t("Battery and Screen") to listOf(
            idea(t("Battery Low"), "bolt", Hue.RED, Trigger.BatteryLevel(LevelCondition.FALLS_BELOW, 20), Action.SetRadio(Radio.BATTERY_SAVER, Toggle.ON)),
            idea(
                t("Charged Enough"), "leaf", Hue.GREEN, Trigger.BatteryLevel(LevelCondition.RISES_ABOVE, 80),
                Action.If(
                    Condition.TimeBetween(TimeWindow(7 * 60, 22 * 60)), // nobody gets up for that
                    listOf(Action.ShowNotification(t("Charged enough"), t("The battery lives longer if you unplug the phone now."))),
                ),
            ),
            idea(t("Videos Sideways"), "tv", Hue.PURPLE, Trigger.App(listOf(AppRef("com.google.android.youtube", "YouTube"))), Action.RotateScreen(Turn.WITH_PHONE), back = PutBack()),
            idea(t("The Map Stays On"), "place", Hue.BLUE, Trigger.App(listOf(AppRef("com.google.android.apps.maps", "Google Maps"))), Action.ScreenTimeout(0), back = PutBack()),
        ),
        t("Calls and Messages") to listOf(
            idea(t("Find My Phone"), "phone", Hue.RED, Trigger.Message(contains = t("where is my phone"), apps = messages), Action.Ring(t("Here I am"))),
            idea(
                t("Louder After a Missed Call"), "bell", Hue.ORANGE, Trigger.Call(CallEvent.MISSED), // whoever made it silent wants to miss it
                Action.If(Condition.Ringer(RingerMode.NORMAL), listOf(Action.SetVolume(VolumeStream.RING, 100))),
            ),
            idea(t("Who Is Calling?"), "person", Hue.TEAL, Trigger.Call(CallEvent.RINGS), say(t("%s is calling", Detail.CALLER.mark))),
            idea(t("Read Messages to Me"), "chat", Hue.GREEN, Trigger.Message(apps = messages), say("${Detail.SENDER.mark}: ${Detail.MESSAGE.mark}")),
            idea(
                t("Answer for Me"), "mail", Hue.LILAC, Trigger.Message(apps = listOf(Apps.WHATSAPP)), // a text can cost money, and many come from machines
                Action.If(Condition.DndOn(), listOf(Action.Reply(t("I can't answer right now. I'll write to you later.")))),
            ),
            idea(t("Tell Me Later"), "timer", Hue.GREY, Trigger.Notification(), Action.HideNotification(60)),
        ),
        t("With One Tap") to listOf(
            idea(t("Where I Am"), "people", Hue.BLUE, Trigger.Manual, Action.SendLocation(note = t("I am here:"))),
            idea(t("What's Next?"), "calendar", Hue.RED, Trigger.Manual, Action.ShowNotification(t("What's Next?"), Detail.NEXT_EVENT.mark)),
            idea(t("Light for a Minute"), "bulb", Hue.YELLOW, Trigger.Manual, Action.Flashlight(Toggle.ON), Action.Wait(60), Action.Flashlight(Toggle.OFF)),
            idea(
                t("Movie Night"), "play", Hue.PURPLE, Trigger.Manual,
                Action.If(
                    Condition.DndOn(), listOf(Action.SetDnd(false)), // the second tap, after the movie
                    listOf(Action.SetDnd(true), Action.RotateScreen(Turn.WITH_PHONE), Action.SetVolume(VolumeStream.MEDIA, 60)),
                ),
            ),
            idea(
                t("How Loud?"), "speaker", Hue.LILAC, Trigger.Manual,
                Action.ChooseFromMenu(
                    t("How Loud?"),
                    listOf(
                        MenuOption(t("Silent"), listOf(Action.SetRinger(RingerMode.SILENT))), MenuOption(t("Vibrate"), listOf(Action.SetRinger(RingerMode.VIBRATE))),
                        MenuOption(t("Loud"), listOf(Action.SetRinger(RingerMode.NORMAL), Action.SetVolume(VolumeStream.RING, 100))),
                    ),
                ),
            ),
        ),
    )
}

/** When it runs or, if that is with a tap, what it does. Of an If, that is what the first tap does. */
fun Automation.pitch(): String =
    if (trigger == Trigger.Manual) actions.flatMap { if (it is Action.If) it.otherwise.ifEmpty { it.then } else listOf(it) }.joinToString { it.label() } else about()

fun aboutGallery() = t("Tap one to look at it and change what you like. Nothing runs before you save it.")

/** The ready-made ones as cards like one's own, with a plus. */
@Composable
fun GalleryPage(onPick: (Automation) -> Unit) {
    val ctx = LocalContext.current
    val groups = remember(I18n.setting) { gallery(textApp(ctx)) }
    val grid = rememberLazyGridState()
    val gone = with(LocalDensity.current) { 36.dp.toPx() }
    val scrolled by remember { derivedStateOf { grid.firstVisibleItemIndex > 0 || grid.firstVisibleItemScrollOffset > gone } }
    val title = t("Gallery")
    val paper = MaterialTheme.signals.paper
    val type = MaterialTheme.typography
    Column(Modifier.fillMaxSize().background(paper).besideBars().semantics { paneTitle = title }) {
        PageBar(title, scrolled, paper, start = {}, end = {})
        LazyVerticalGrid(
            cardColumns(), Modifier.fillMaxSize(), grid, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp), horizontalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            item("title", { GridItemSpan(maxLineSpan) }) {
                Column {
                    LargeTitle(title, below = 2.dp)
                    Text(aboutGallery(), style = type.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            groups.forEach { (name, ideas) ->
                item(name, { GridItemSpan(maxLineSpan) }) { Text(name, Modifier.padding(top = 12.dp).semantics { heading() }, style = type.titleLarge) }
                items(ideas, { it.name }) { idea ->
                    CardFace(
                        idea, null, needs = false, sign = Glyphs.Plus, line = idea.pitch(),
                        modifier = Modifier.clip(MaterialTheme.shapes.large).clickable(role = Role.Button) { onPick(idea) }
                            .semantics { contentDescription = "${idea.title}. ${idea.pitch()}" },
                    )
                }
            }
        }
    }
}
