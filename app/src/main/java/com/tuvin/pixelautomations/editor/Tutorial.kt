package com.tuvin.pixelautomations.editor

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.R
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.RingerMode
import com.tuvin.pixelautomations.model.RunLogRow
import com.tuvin.pixelautomations.model.Toggle
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.label
import com.tuvin.pixelautomations.model.sentence
import com.tuvin.pixelautomations.model.text
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.apart
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.ActionRow
import com.tuvin.pixelautomations.ui.BarButton
import com.tuvin.pixelautomations.ui.Capped
import com.tuvin.pixelautomations.ui.ChoiceRow
import com.tuvin.pixelautomations.ui.Group
import com.tuvin.pixelautomations.ui.Hairline
import com.tuvin.pixelautomations.ui.LateTaps
import com.tuvin.pixelautomations.ui.SwipedPages
import com.tuvin.pixelautomations.ui.TabSwipes
import com.tuvin.pixelautomations.ui.Tile
import com.tuvin.pixelautomations.ui.WideButton
import com.tuvin.pixelautomations.ui.belowBars
import com.tuvin.pixelautomations.ui.besideBars
import com.tuvin.pixelautomations.ui.givesWay
import com.tuvin.pixelautomations.ui.reachable
import com.tuvin.pixelautomations.ui.signals
import com.tuvin.pixelautomations.ui.withText
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One page of the tutorial: something to look at or try out, and a few words about it. */
private class Lesson(val title: String, val text: String, val picture: @Composable ColumnScope.() -> Unit)

private fun lessons() = listOf(
    Lesson(t("Welcome to Cuelet"), t("A shortcut does a few things for you, one after the other. Tap the card to see how it runs.")) { ARun() },
    Lesson(t("Put Steps Together"), t("The plus at the top makes a new shortcut. Whatever is blue in its steps can be changed: try it here.")) { Steps() },
    Lesson(t("Let It Run by Itself"), t("Add a trigger, such as a time, a place or a message. It asks you first, unless you choose otherwise.")) { ATrigger() },
    Lesson(t("Allow What It Needs"), t("Some steps need your OK. A red mark shows that something is missing. Tap “%s” here to see it go.", t("Camera"))) { ASetup() },
    Lesson(t("See What Happened"), t("The Run Log shows what ran and says why something failed. It stays on this phone.")) { ALog() },
    Lesson(t("Good to Know"), t("That's all you need for a start. The rest shows as you go.")) { More() },
)

/**
 * How the app works, on a few pages. They come by themselves at the first start, and from Settings. Nothing that is tried
 * out here really runs or is saved. [first]: there is no shortcut yet. [onPractise]: make one with a hint for each step.
 */
@Composable
fun TutorialPage(first: Boolean, onClose: () -> Unit, onPractise: () -> Unit) {
    val lessons = remember(I18n.locale) { lessons() }
    var at by rememberSaveable { mutableIntStateOf(0) }
    val last = at == lessons.lastIndex
    BackHandler { if (at > 0) at-- else onClose() }

    @Composable fun Next(modifier: Modifier) =
        WideButton(if (!last) t("Continue") else if (first) t("Make My First Shortcut") else t("Practise with a Shortcut"), modifier) {
            if (last) return@WideButton onPractise()
            LateTaps.ignore() // the second of two quick taps would skip a page, or start what the last one offers
            at = minOf(at + 1, lessons.lastIndex) // a second key press may come before the next page
        }
    @Composable fun Leave() = BarButton(if (last) t("Done") else t("Skip"), onClick = onClose)

    val low = LocalConfiguration.current.screenHeightDp < 480 // it shares the screen with another app
    Column(Modifier.fillMaxSize().background(MaterialTheme.signals.paper).besideBars().belowBars().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        SwipedPages(at, lessons.size, { at = it }, Modifier.weight(1f), glides = true) { i -> LessonPage(lessons[i]) }
        Capped {
            Dots(at, lessons.size, Modifier.padding(top = 10.dp, bottom = if (low) 8.dp else 14.dp))
            val wide = Modifier.padding(horizontal = 24.dp).widthIn(max = 440.dp).fillMaxWidth()
            if (low) Row(wide.padding(bottom = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Leave()
                Next(Modifier.weight(1f))
            } else {
                Next(wide)
                Leave()
            }
        }
    }
}

@Composable
private fun LessonPage(lesson: Lesson) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).semantics { paneTitle = lesson.title }.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 8.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    // Equally high on all pages, so that the title doesn't jump from one to the next.
    val height = (LocalConfiguration.current.screenHeightDp * 0.44f).dp.coerceIn(220.dp, 420.dp)
    Column(
        Modifier.widthIn(max = 440.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.background)
            .heightIn(min = height).padding(horizontal = 16.dp, vertical = 20.dp),
        Arrangement.Center, Alignment.CenterHorizontally,
    ) { lesson.picture(this) }
    Text(
        lesson.title, Modifier.padding(top = 24.dp).widthIn(max = 440.dp).semantics { heading() }, style = MaterialTheme.typography.headlineMedium,
        textAlign = TextAlign.Center,
    )
    Text(
        lesson.text, Modifier.padding(top = 10.dp).widthIn(max = 440.dp).reachable(), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodyLarge.copy(lineBreak = LineBreak.Heading),
    )
}

@Composable
private fun Dots(at: Int, count: Int, modifier: Modifier = Modifier) {
    val spoken = t("Page %d of %d", at + 1, count)
    Row(modifier.clearAndSetSemantics { contentDescription = spoken }, Arrangement.spacedBy(9.dp)) {
        repeat(count) { Box(Modifier.size(8.dp).background(if (it == at) MaterialTheme.signals.fill else MaterialTheme.signals.pale, CircleShape)) }
    }
}

// ---- What can be tried out ----

/** A card that looks as if it ran, with its steps ticked off below. */
@Composable
private fun ColumnScope.ARun() {
    val catalog = remember(I18n.locale) { actionCatalog() }
    val a = remember(I18n.locale) {
        Automation(
            name = t("Movie Night"), trigger = Trigger.Manual, actions = listOf(Action.SetDnd(), Action.Brightness(20), Action.SetVolume(percent = 60)),
            color = "INDIGO", symbol = "tv",
        )
    }
    var run by remember { mutableStateOf<RunState?>(null) }
    var tapped by remember { mutableStateOf(false) }
    var done by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    Box {
        Example(a, run, needs = false) {
            if (run != null) return@Example
            tapped = true
            scope.launch {
                run = RunState.RUNNING
                a.actions.indices.forEach { done = it; delay(800) }
                done = a.actions.size
                run = RunState.DONE
                delay(1_500)
                run = null
            }
        }
        if (!tapped) Finger(Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 8.dp))
    }
    Group(Modifier.padding(top = 16.dp).widthIn(max = 340.dp), inset = 16.dp + 34.dp.withText()) {
        a.actions.forEachIndexed { i, step ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 16.dp, vertical = 8.dp).semantics(mergeDescendants = true) {},
                Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
            ) {
                val entry = catalog.of(step)
                Tile(entry.icon, entry.hue.solid, size = 24.dp)
                Text(apart(step.label()), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Box(Modifier.size(20.dp)) {
                    if (i < done) Icon(Icons.Rounded.CheckCircle, t("Done"), tint = MaterialTheme.signals.good)
                    else if (i == done && run == RunState.RUNNING) CircularProgressIndicator(Modifier.padding(2.dp), strokeWidth = 2.dp)
                }
            }
        }
    }
}

/** A card of the first tab, as wide as it is there. */
@Composable
private fun Example(a: Automation, run: RunState?, needs: Boolean, onClick: (() -> Unit)? = null) {
    val touch = remember { MutableInteractionSource() }
    val spoken = listOfNotNull(a.title, t("Needs setup").takeIf { needs }).joinToString(". ")
    val going = run.said()
    CardFace(
        a, run, needs,
        Modifier.width(172.dp.withText()).givesWay(touch).clip(MaterialTheme.shapes.large)
            .then(if (onClick != null) Modifier.clickable(touch, LocalIndication.current, onClickLabel = t("Run"), role = Role.Button, onClick = onClick) else Modifier)
            .semantics {
                contentDescription = spoken
                if (going != null) stateDescription = going
            },
    )
}

/** Points to what can be tapped, until it was. */
@Composable
private fun Finger(modifier: Modifier) {
    val size by rememberInfiniteTransition("finger").animateFloat(1f, 0.82f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "finger")
    Icon(Icons.Rounded.TouchApp, null, modifier.size(44.dp).scale(size), tint = Color.White)
}

/** Two steps as in the editor. Their blue words really open and change. */
@Composable
private fun Steps() {
    val catalog = remember(I18n.locale) { actionCatalog() }
    var steps by remember { mutableStateOf(listOf(Action.SetRinger(RingerMode.VIBRATE), Action.Flashlight(Toggle.ON))) }
    steps.forEachIndexed { i, step ->
        if (i > 0) Wire(tied = true, lifted = false)
        val entry = catalog.of(step)
        val sentence = step.sentence()
        val spoken = sentence.text()
        EditorCard(Modifier.semantics { contentDescription = spoken }) {
            SentenceView(
                sentence, step, { step.options(it, emptyList()) }, onPick = { to -> steps = steps.mapIndexed { n, old -> if (n == i) to else old } }, onOpen = {},
                Modifier.padding(horizontal = 14.dp, vertical = 16.dp),
                start = { Box(Modifier.padding(end = 8.dp)) { Tile(entry.icon, entry.hue.solid, size = 24.dp) } },
            )
        }
    }
}

/** A trigger with the choice between asking and just running, and what the phone shows then. */
@Composable
private fun ColumnScope.ATrigger() {
    val trigger = remember { Trigger.TimeOfDay(7, 30, setOf(1, 2, 3, 4, 5)) }
    var asks by remember { mutableStateOf(true) }
    val name = t("Good Morning")
    EditorCard {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 13.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Icon(trigger.icon, null, Modifier.size(24.dp.withText()), tint = trigger.hue.solid)
            Text(apart(trigger.label()), style = MaterialTheme.typography.titleLarge)
        }
        Hairline()
        ChoiceRow(t("Run After Confirmation"), asks) { asks = true }
        Hairline(Modifier.padding(start = 16.dp))
        ChoiceRow(t("Run Immediately"), !asks) { asks = false }
    }
    AnimatedVisibility(asks, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        Row(
            Modifier.padding(top = 14.dp).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(22.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp).semantics(mergeDescendants = true) {},
            Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(26.dp).background(MaterialTheme.signals.fill, CircleShape), Alignment.Center) {
                Icon(painterResource(R.drawable.ic_automation), null, Modifier.size(16.dp), tint = Color.White)
            }
            Column(Modifier.weight(1f)) {
                Text(t("Run “%s”?", name), style = MaterialTheme.typography.titleSmall)
                Text(t("Time of Day"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(t("Run"), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/** A card that lacks the camera until that is allowed. No question of Android's comes: it is only an example. */
@Composable
private fun ColumnScope.ASetup() {
    val a = remember(I18n.locale) { Automation(name = t("Selfie"), trigger = Trigger.Manual, actions = listOf(Action.CapturePhoto(back = false)), color = "PINK", symbol = "camera") }
    var allowed by remember { mutableStateOf(false) }
    Example(a, null, needs = !allowed)
    Group(Modifier.widthIn(max = 340.dp), title = t("Needs setup")) {
        if (allowed) ActionRow(t("Allowed"), Icons.Rounded.CheckCircle, enabled = false) {}
        else ActionRow(t("Camera"), Icons.Rounded.ErrorOutline) { allowed = true }
    }
}

@Composable
private fun ALog() {
    val rows = remember(I18n.locale) {
        fun ran(hour: Int, minute: Int, name: String, why: String, result: String) =
            RunLogRow(name = name, automationId = 0, at = LocalDate.now().atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), trigger = why, result = result)
        val failure = "${t("Front camera")}: ${t("another app is using it")}"
        listOf(
            ran(20, 15, t("Movie Night"), "Run Now", t("Ran %d actions", 3)),
            ran(17, 42, t("Selfie"), "Run Now", t("Failed: %s", failure)),
            ran(7, 30, t("Good Morning"), t("Time of Day"), t("Asked to run")),
        )
    }
    Group(inset = 52.dp) { rows.forEach { LogRow(it) } }
}

@Composable
private fun More() {
    @Composable fun Fact(icon: ImageVector, title: String, text: String) =
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(32.dp.withText()), tint = MaterialTheme.signals.fill)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    text, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading),
                )
            }
        }
    Fact(Icons.Rounded.TouchApp, t("Hold a card"), t("Rename, share or delete it."))
    if (TabSwipes.on) Fact(Icons.Rounded.Swipe, t("Swipe to the side"), t("The next tab comes in."))
    Fact(Icons.Rounded.DirectionsCar, t("In the car"), t("Android Auto can show your shortcuts. Turn that on in Settings."))
    Fact(Icons.Rounded.Lightbulb, t("See this again"), t("It's at the top of Settings."))
}
