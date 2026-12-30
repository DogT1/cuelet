package com.tuvin.pixelautomations.editor

import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Pending
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.ToggleOn
import androidx.compose.material.icons.rounded.AlarmOn
import androidx.compose.material.icons.rounded.AutoAwesomeMotion
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.RunLogRow
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.flatten
import com.tuvin.pixelautomations.outside.Outside
import com.tuvin.pixelautomations.setup.bare
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.Alert
import com.tuvin.pixelautomations.ui.Answer
import com.tuvin.pixelautomations.ui.BarButton
import com.tuvin.pixelautomations.ui.BottomBar
import com.tuvin.pixelautomations.ui.Capped
import com.tuvin.pixelautomations.ui.LateTaps
import com.tuvin.pixelautomations.ui.Lift
import com.tuvin.pixelautomations.ui.LiftArea
import com.tuvin.pixelautomations.ui.MenuItem
import com.tuvin.pixelautomations.ui.SwipedPages
import com.tuvin.pixelautomations.ui.Tab
import com.tuvin.pixelautomations.ui.TabBar
import com.tuvin.pixelautomations.ui.TabSwipes
import com.tuvin.pixelautomations.ui.WideButton
import com.tuvin.pixelautomations.ui.signals
import com.tuvin.pixelautomations.ui.withText
import java.time.LocalDate
import kotlinx.coroutines.delay

/**
 * What the tabs show. [all] and [log] are null until they are read from the phone. [runs] and [needs]: by the id of an
 * automation, how its run is going and which permissions it still lacks. [heldBack]: Android may delay the
 * triggers to save battery. [deleted]: those that Undo brings back. [fresh]: the one to bring into view. [practice]: a
 * first shortcut was just made, and a hint says how to run it.
 */
class HomeState(
    val tab: Int, val all: List<Automation>?, val log: List<RunLogRow>?, val runs: Map<Long, RunState> = emptyMap(),
    val needs: Map<Long, List<String>> = emptyMap(), val heldBack: Boolean = false, val deleted: List<Automation> = emptyList(), val fresh: Long? = null,
    val practice: Practice? = null,
)

class HomeEvents(
    val onTab: (Int) -> Unit,
    val onSettings: () -> Unit,
    val onUnblock: () -> Unit,
    /** Opens the page with everything else that could stop the automations. */
    val onAlive: () -> Unit,
    /** Opens the editor for a new one. */
    val onNew: (Trigger?) -> Unit,
    val onEdit: (Automation) -> Unit,
    val onRun: (Automation) -> Unit,
    val onStop: (Automation) -> Unit,
    /** Saves an automation that was changed right here. */
    val onSave: (Automation) -> Unit,
    val onDuplicate: (List<Automation>) -> Unit,
    val onShare: (List<Automation>) -> Unit,
    val onDelete: (List<Automation>) -> Unit,
    val onUndoDelete: () -> Unit,
    val onUndoGone: () -> Unit,
    val onFreshShown: () -> Unit,
    val onHintClosed: () -> Unit,
    /** Opens the page where a shortcut is said. */
    val onVoice: () -> Unit = {},
    /** Opens a ready-made one in the editor. */
    val onIdea: (Automation) -> Unit = {},
)

/** What a page's menus can start for one automation, on top of [HomeEvents]. */
class CardEvents(val home: HomeEvents, val onRename: (Automation) -> Unit, val onIcon: (Automation) -> Unit, val onDelete: (List<Automation>) -> Unit)

/** The tabs, each with its own page. */
@Composable
fun Home(state: HomeState, events: HomeEvents) {
    val all = state.all.orEmpty()
    // Null while nothing is being selected.
    var picked by rememberSaveable { mutableStateOf<List<Long>?>(null) }
    fun pick(ids: List<Long>?) {
        if ((ids == null) != (picked == null)) LateTaps.ignore(300) // other buttons take the place of the one that was tapped
        picked = ids
    }
    var renaming by remember { mutableStateOf<Automation?>(null) }
    var dressing by remember { mutableStateOf<Automation?>(null) }
    var deleting by remember { mutableStateOf(emptyList<Automation>()) }
    fun gone(list: List<Automation>) {
        events.onDelete(list)
        pick(null)
    }
    fun delete(list: List<Automation>) {
        if (runners(list, all).isEmpty()) gone(list) else deleting = list
    }
    val cards = CardEvents(events, onRename = { renaming = it }, onIcon = { dressing = it }, onDelete = ::delete)
    // While one page is pulled in, the same automation is on both of them.
    val lifts = remember { List(2) { Lift() } }
    val onCards = state.tab == 0
    fun find(id: Long) = all.firstOrNull { it.id == id }
    BackHandler(picked != null) { pick(null) }

    LiftArea(
        lifts[if (onCards) 0 else 1], cards = onCards,
        menu = { id -> find(id)?.let { menuFor(it, cards, row = !onCards, running = state.runs[id] == RunState.RUNNING) }.orEmpty() },
        face = { id -> find(id)?.let { if (onCards) CardFace(it, state.runs[id], !state.needs[id].isNullOrEmpty()) else RowFace(it, state.runs[id], state.needs[id].orEmpty()) } },
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                SwipedPages(state.tab, count = 4, events.onTab, on = TabSwipes.on && picked == null) { tab ->
                    when (tab) {
                        0 -> ShortcutsPage(state, cards, lifts[0], picked, onPicked = ::pick)
                        1 -> AutomationPage(state, cards, lifts[1])
                        GALLERY -> GalleryPage(events.onIdea)
                        else -> LogPage(state.log, LocalDate.now())
                    }
                }
                Column(Modifier.align(Alignment.BottomCenter)) {
                    if (state.practice != null && onCards && picked == null) {
                        Hint(state.practice, false, events.onHintClosed, Modifier.padding(horizontal = 16.dp, vertical = 12.dp).shadow(8.dp, MaterialTheme.shapes.medium))
                    }
                    UndoBar(state.deleted, events)
                }
            }
            Bottom(state, events, picked?.let { ids -> all.filter { it.id in ids } }, onDelete = ::delete, onDone = { pick(null) })
        }
    }

    // Meanwhile it may have turned itself off.
    renaming?.let { a ->
        TypeDialog(t("Rename"), t("Name"), start = a.title.bare(), yes = t("Save"), onClose = { renaming = null }) { events.onSave((find(a.id) ?: a).copy(name = it)) }
    }
    dressing?.let { a ->
        IconSheet(Draft.of(a), onClose = { dressing = null }) { draft ->
            dressing = (find(a.id) ?: a).copy(color = draft.color, symbol = draft.symbol).also(events.onSave)
        }
    }
    if (deleting.isNotEmpty()) DeleteQuestion(deleting, all, onClose = { deleting = emptyList() }) { gone(deleting) }
}

/** The names of the tabs or, while some are being [chosen], what can be done to all of those at once. [onDone]: enough was chosen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Bottom(state: HomeState, events: HomeEvents, chosen: List<Automation>?, onDelete: (List<Automation>) -> Unit, onDone: () -> Unit) {
    if (WindowInsets.isImeVisible) return
    if (chosen == null) {
        val tabs = listOf(
            Tab(t("My Shortcuts"), Icons.Rounded.GridView),
            Tab(t("Automation"), Icons.Rounded.AlarmOn, note = t("Let automations run in the background").takeIf { state.heldBack }),
            Tab(t("Run Log"), Icons.AutoMirrored.Rounded.Assignment),
            Tab(t("Gallery"), Icons.Rounded.AutoAwesomeMotion),
        )
        TabBar(tabs, state.tab, events.onTab)
        return
    }
    Capped {
        BottomBar(Modifier.padding(horizontal = 6.dp, vertical = 3.dp)) {
            val any = chosen.isNotEmpty()
            Box(Modifier.weight(1f), Alignment.CenterStart) { BarButton(t("Duplicate"), enabled = any) { events.onDuplicate(chosen); onDone() } }
            BarButton(t("Share"), enabled = any) { events.onShare(chosen); onDone() }
            Box(Modifier.weight(1f), Alignment.CenterEnd) { BarButton(t("Delete"), enabled = any, color = MaterialTheme.colorScheme.error) { onDelete(chosen) } }
        }
    }
}

/** The automations that run one of [list] and stay when those are deleted. */
fun runners(list: List<Automation>, all: List<Automation>): List<Automation> {
    val ids = list.map { it.id }.toSet()
    return all.filter { a -> a.id !in ids && flatten(a.actions).any { it is Action.RunAutomation && it.automationId in ids } }
}

/** Asked before something is deleted that other automations run. */
@Composable
fun DeleteQuestion(list: List<Automation>, all: List<Automation>, onClose: () -> Unit, onDelete: () -> Unit) = Alert(
    list.singleOrNull()?.let { t("Delete “%s”?", it.title) } ?: t("Delete %d shortcuts?", list.size),
    t("Still needed by: %s", runners(list, all).joinToString { it.title }), onClose,
    answers = listOf(Answer(t("Cancel"), strong = true, onClick = onClose), Answer(t("Delete"), danger = true) { onDelete(); onClose() }),
)

/**
 * What can be done to one automation. [row]: it stands in the list of those that run by themselves, where a tap opens it and
 * its switch is right there. [running]: a run of it is going on.
 */
@Composable
private fun menuFor(a: Automation, cards: CardEvents, row: Boolean, running: Boolean): List<List<MenuItem>> {
    val home = cards.home
    val edit = MenuItem(t("Edit"), Icons.Outlined.Pending) { home.onEdit(a) }
    val share = MenuItem(t("Share"), Icons.Rounded.IosShare) { home.onShare(listOf(a)) }
    val copy = MenuItem(t("Duplicate"), Icons.Rounded.ContentCopy) { home.onDuplicate(listOf(a)) }
    val delete = MenuItem(t("Delete"), Icons.Outlined.Delete, danger = true) { cards.onDelete(listOf(a)) }
    if (row) {
        val run = if (running) MenuItem(t("Stop"), Icons.Outlined.Stop) { home.onStop(a) } else MenuItem(t("Run"), Icons.Outlined.PlayArrow) { home.onRun(a) }
        return listOf(listOf(run, edit, share), listOf(copy), outside(a), listOf(delete))
    }
    val rename = MenuItem(t("Rename"), Icons.Outlined.Edit) { cards.onRename(a) }
    val icon = MenuItem(t("Choose Icon"), Icons.Outlined.Palette) { cards.onIcon(a) }
    val switch = MenuItem(if (a.enabled) t("Turn Off") else t("Turn On"), Icons.Rounded.PowerSettingsNew) { home.onSave(a.copy(enabled = !a.enabled)) }
    return listOf(listOf(edit, rename, icon, share), listOfNotNull(copy, switch.takeIf { a.trigger != Trigger.Manual }), outside(a), listOf(delete))
}

/** What puts [a] where it runs without opening the app. There is only one tile, so another one can take its place. */
@Composable
fun outside(a: Automation): List<MenuItem> {
    val ctx = LocalContext.current
    val icons = remember { Outside.canPin(ctx) }
    return listOfNotNull(
        MenuItem(t("Add to Home Screen"), Icons.Outlined.AddBox) { Outside.pin(ctx, a) }.takeIf { icons },
        if (Outside.tile == a.id) MenuItem(t("Remove from Quick Settings"), Icons.Outlined.ToggleOn) { Outside.clearTile(ctx) }
        else MenuItem(t("Add to Quick Settings"), Icons.Outlined.ToggleOn) { Outside.addTile(ctx, a) },
    )
}

/** How a run is going, for a screen reader. */
fun RunState?.said(): String? = when (this) {
    RunState.RUNNING -> t("Running…")
    RunState.DONE -> t("Done")
    RunState.FAILED -> t("Failed")
    null -> null
}

/** Says for a while what was deleted, and brings it back. */
@Composable
private fun UndoBar(deleted: List<Automation>, events: HomeEvents) {
    val ctx = LocalContext.current
    // Stays the same while the bar goes away.
    var last by remember { mutableStateOf(deleted) }
    if (deleted.isNotEmpty()) last = deleted
    LaunchedEffect(deleted) {
        if (deleted.isEmpty()) return@LaunchedEffect
        val flags = AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS
        delay(ctx.getSystemService(AccessibilityManager::class.java).getRecommendedTimeoutMillis(10_000, flags).toLong())
        events.onUndoGone()
    }
    AnimatedVisibility(
        deleted.isNotEmpty(), Modifier.padding(horizontal = 16.dp, vertical = 12.dp), enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 },
    ) {
        val colors = MaterialTheme.colorScheme
        Row(
            Modifier.fillMaxWidth().shadow(8.dp, MaterialTheme.shapes.medium).background(colors.inverseSurface).pointerInput(Unit) {} // or the card behind it gets the tap
                .padding(start = 16.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            val text = last.singleOrNull()?.let { t("Deleted “%s”", it.title) } ?: t("Deleted %d shortcuts", last.size)
            Text(text, Modifier.weight(1f).padding(vertical = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = colors.inverseOnSurface, style = MaterialTheme.typography.bodyMedium)
            BarButton(t("Undo"), strong = true, color = colors.inversePrimary) {
                LateTaps.ignore() // there is a row below, with its switch
                events.onUndoDelete()
            }
        }
    }
}

/** What a page says in its middle while it has nothing to show, with a [button] to change that. */
@Composable
fun Empty(icon: ImageVector, title: String, text: String, button: String? = null, onClick: () -> Unit = {}) = Column(
    // The rest of the screen's height goes to the bars and to the page's title.
    Modifier.fillMaxWidth().heightIn(min = LocalConfiguration.current.screenHeightDp.dp - 300.dp).padding(horizontal = 24.dp),
    Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
) {
    Icon(icon, null, Modifier.size(58.dp.withText()), tint = MaterialTheme.signals.fill)
    Text(title, Modifier.padding(top = 8.dp).semantics { heading() }, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    if (button != null) WideButton(button, Modifier.padding(top = 16.dp), onClick)
}

/** Android may keep the triggers waiting to save battery. This asks to be left out of that, and [onMore] shows what else could stop them. */
@Composable
fun HeldBack(modifier: Modifier, onUnblock: () -> Unit, onMore: () -> Unit) = Column(
    modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
        .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 2.dp),
) {
    Text(t("Let automations run in the background"), Modifier.padding(end = 12.dp), style = MaterialTheme.typography.titleSmall)
    Text(
        t("Android may delay triggers while battery optimisation is on for this app."), Modifier.padding(end = 12.dp, top = 2.dp),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.End) {
        BarButton(t("More"), onClick = onMore)
        BarButton(t("Allow"), strong = true, onClick = onUnblock)
    }
}
