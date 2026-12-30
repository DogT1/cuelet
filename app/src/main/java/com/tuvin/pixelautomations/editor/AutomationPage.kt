package com.tuvin.pixelautomations.editor

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AlarmOn
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.flatten
import com.tuvin.pixelautomations.model.label
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.setup.apart
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.BarSymbol
import com.tuvin.pixelautomations.ui.CardRow
import com.tuvin.pixelautomations.ui.Glyphs
import com.tuvin.pixelautomations.ui.Lift
import com.tuvin.pixelautomations.ui.Page
import com.tuvin.pixelautomations.ui.SwitchMark
import com.tuvin.pixelautomations.ui.TabSwipes
import com.tuvin.pixelautomations.ui.Tile
import com.tuvin.pixelautomations.ui.card
import com.tuvin.pixelautomations.ui.liftedBy
import com.tuvin.pixelautomations.ui.margin
import com.tuvin.pixelautomations.ui.signals
import com.tuvin.pixelautomations.ui.tickFor
import com.tuvin.pixelautomations.ui.withText
import com.tuvin.pixelautomations.voice.Voice
import kotlinx.coroutines.launch

/** The shortcuts that run by themselves, each as a sentence that says when, with its switch. */
@Composable
fun AutomationPage(state: HomeState, cards: CardEvents, lift: Lift) {
    val rows = state.all?.asReversed()?.filter { it.trigger != Trigger.Manual }.orEmpty()
    val catalog = remember(I18n.setting) { actionCatalog() }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var choosing by remember { mutableStateOf(false) }
    LaunchedEffect(state.fresh, rows) {
        val at = rows.indexOfFirst { it.id == state.fresh }
        if (at < 0) return@LaunchedEffect
        // By itself: a finger may stop it, and then that is that.
        if (list.layoutInfo.visibleItemsInfo.none { it.key == state.fresh }) scope.launch { list.animateScrollToItem(if (at == 0) 0 else at + 1) }
        cards.home.onFreshShown()
    }
    val new = @Composable {
        if (Voice.on) BarSymbol(Icons.Rounded.Mic, t("New Shortcut by Voice"), onClick = cards.home.onVoice)
        BarSymbol(Glyphs.Plus, t("New Automation")) { choosing = true }
    }
    Page(t("Automation"), end = { new() }, list = list, overTabs = true) {
        if (state.heldBack) item("held back") { HeldBack(Modifier.padding(bottom = 16.dp), cards.home.onUnblock, cards.home.onAlive) }
        itemsIndexed(rows, { _, a -> a.id }) { i, a ->
            CardRow(i == 0, i == rows.lastIndex, Modifier.animateItem().liftedBy(lift, a.id), inset = 18.dp) {
                val row = @Composable {
                    AutomationRow(
                        a, catalog, state.runs[a.id], state.needs[a.id].orEmpty(), onOpen = { cards.home.onEdit(a) }, onHold = { lift.take(a.id) },
                        onSwitch = { cards.home.onSave(a.copy(enabled = it)) },
                    )
                }
                // A swipe can't mean both: the next tab, and away with this row.
                if (TabSwipes.on) row() else Swiped(onDelete = { cards.onDelete(listOf(a)) }, row)
            }
        }
        if (state.all != null && rows.isEmpty()) {
            item("empty") {
                Empty(
                    Icons.Rounded.AlarmOn, t("No Automations"), t("Have your phone react to changes in conditions."), t("New Automation"),
                    onClick = { choosing = true },
                )
            }
        }
    }
    if (choosing) TriggerSheet(null, onClose = { choosing = false }, onPick = cards.home.onNew)
}

/** A row that is deleted by swiping it away; Undo brings it back. The same is in its menu, for those who can't swipe. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Swiped(onDelete: () -> Unit, content: @Composable () -> Unit) {
    val view = LocalView.current
    val delete by rememberUpdatedState(onDelete)
    // Whether it was pulled far enough. Material also counts a quick flick, however short.
    var past by remember { mutableStateOf(false) }
    val state = rememberSwipeToDismissBoxState(
        // It goes back to its place, and is gone as soon as it is deleted.
        confirmValueChange = { if (it == SwipeToDismissBoxValue.EndToStart && past) delete(); it == SwipeToDismissBoxValue.Settled },
        positionalThreshold = { it * 0.4f },
    )
    val far = state.targetValue == SwipeToDismissBoxValue.EndToStart
    LaunchedEffect(far) {
        past = far
        if (far) view.performHapticFeedback(HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE)
    }
    val moved by remember { derivedStateOf { state.dismissDirection != SwipeToDismissBoxValue.Settled } }
    SwipeToDismissBox(
        state, enableDismissFromStartToEnd = false,
        backgroundContent = {
            // Not there while the row is in its place, or a hint of red shows at the card's round corners.
            if (moved) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.error).padding(horizontal = 18.dp), Alignment.CenterEnd) {
                Text(t("Delete"), color = MaterialTheme.colorScheme.onError)
            }
        },
    ) { Box(Modifier.background(MaterialTheme.colorScheme.surfaceContainer)) { content() } }
}

/** A row as it looks when it is lifted off the page. */
@Composable
fun RowFace(a: Automation, run: RunState?, needs: List<String>) = Box(Modifier.card()) {
    AutomationRow(a, remember(I18n.setting) { actionCatalog() }, run, needs, onOpen = {}, onHold = {}, onSwitch = {})
}

/** What sets it off, what it does, and the switch. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AutomationRow(
    a: Automation, catalog: List<EntryGroup<Action>>, run: RunState?, needs: List<String>, onOpen: () -> Unit, onHold: () -> Unit, onSwitch: (Boolean) -> Unit,
) {
    val view = LocalView.current
    val colors = MaterialTheme.colorScheme
    val quiet = colors.onSurfaceVariant
    val going = run.said()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier.weight(1f).combinedClickable(
                role = Role.Button, onClick = onOpen, onClickLabel = t("Edit"), onLongClickLabel = t("More"),
                onLongClick = { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); onHold() },
            ).semantics { if (going != null) stateDescription = going }.padding(start = 18.dp, end = 4.dp, top = 16.5.dp, bottom = 19.5.dp),
        ) {
            Row(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
                val size = 27.dp.withText()
                val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
                val margin = remember(a.trigger, mirrored) { a.trigger.icon.margin(mirrored) }
                // In line with the sentence: the room that the symbol has in front of it lies outside.
                Icon(
                    a.trigger.icon, null, Modifier.width(size * (1f - margin)).wrapContentWidth(Alignment.End, unbounded = true).size(size),
                    tint = if (a.enabled) a.trigger.hue.solid else quiet,
                )
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(21.dp.withText()), tint = MaterialTheme.signals.pale)
                BoxWithConstraints(Modifier.weight(1f)) {
                    val kinds = flatten(a.actions).map(catalog::of).distinct()
                    val gap = 8.dp
                    // The last place says how many more there are, if they don't all fit.
                    val room = ((maxWidth + gap) / (29.dp.withText() + gap)).toInt().coerceIn(1, 5)
                    val shown = if (kinds.size <= room) kinds else kinds.take(room - 1)
                    Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
                        shown.forEach { Tile(it.icon, it.hue.solid, size = 29.dp, on = a.enabled) }
                        if (kinds.size > shown.size) Text("+${kinds.size - shown.size}", style = MaterialTheme.typography.bodyMedium, color = quiet)
                    }
                }
                when (run) {
                    // The row itself says that it is running.
                    RunState.RUNNING -> CircularProgressIndicator(Modifier.size(20.dp).clearAndSetSemantics {}, MaterialTheme.signals.fill, 2.dp, colors.surfaceVariant)
                    RunState.DONE -> Icon(Icons.Rounded.CheckCircle, null, Modifier.size(24.dp), tint = MaterialTheme.signals.good)
                    RunState.FAILED -> Icon(Icons.Rounded.Error, null, Modifier.size(24.dp), tint = colors.error)
                    null -> {}
                }
            }
            Text(a.trigger.label(a.once), style = MaterialTheme.typography.titleMedium, color = if (a.enabled) colors.onSurface else quiet)
            val steps = a.actions.joinToString(" · ") { it.label() }.ifEmpty { t("No actions") }
            // Next to a name only the small symbols above say what it does, so a screen reader hears it here.
            val aloud = if (a.name.isBlank()) Modifier else Modifier.semantics { contentDescription = a.name + ": " + steps }
            Text(
                apart(a.name.ifBlank { steps }), aloud.padding(top = 1.dp),
                style = MaterialTheme.typography.bodySmall, color = quiet, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (needs.isNotEmpty()) {
                Text(
                    t("Needs setup: %s", needs.joinToString { Permissions.describe(it) }), Modifier.padding(top = 3.dp),
                    style = MaterialTheme.typography.bodySmall, color = colors.error,
                )
            }
        }
        val name = a.title
        Box(
            Modifier.toggleable(a.enabled, role = Role.Switch) { view.tickFor(it); onSwitch(it) }.semantics { contentDescription = name }
                .padding(start = 10.dp, end = 18.dp, top = 24.dp, bottom = 24.dp),
        ) { SwitchMark(a.enabled) }
    }
}
