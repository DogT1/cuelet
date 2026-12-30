package com.tuvin.pixelautomations.editor

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.flatten
import com.tuvin.pixelautomations.model.label
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.setup.apart
import com.tuvin.pixelautomations.setup.bare
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.BarButton
import com.tuvin.pixelautomations.ui.BarSymbol
import com.tuvin.pixelautomations.ui.Glyphs
import com.tuvin.pixelautomations.ui.Highlight
import com.tuvin.pixelautomations.ui.LargeTitle
import com.tuvin.pixelautomations.ui.LateTaps
import com.tuvin.pixelautomations.ui.Lift
import com.tuvin.pixelautomations.ui.PageBar
import com.tuvin.pixelautomations.ui.SearchField
import com.tuvin.pixelautomations.ui.besideBars
import com.tuvin.pixelautomations.ui.brush
import com.tuvin.pixelautomations.ui.givesWay
import com.tuvin.pixelautomations.ui.liftedBy
import com.tuvin.pixelautomations.ui.margin
import com.tuvin.pixelautomations.ui.shades
import com.tuvin.pixelautomations.ui.signals
import com.tuvin.pixelautomations.ui.withText
import com.tuvin.pixelautomations.voice.Voice
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** An automation's name, or what it is about: this is what the search looks through. */
private fun Automation.matches(query: String): Boolean =
    query.isBlank() || (listOf(title, trigger.label(once)) + flatten(actions).map { it.label() }).any { it.bare().contains(query.trim(), ignoreCase = true) }

/** What stands under the name of a card: when it runs, or what it does. The name of one without a name says when it runs. */
fun Automation.about(): String {
    val about = when {
        trigger != Trigger.Manual && name.isNotBlank() -> trigger.label(once)
        trigger != Trigger.Manual && actions.size == 1 -> actions.single().label()
        actions.size == 1 -> t("1 action")
        else -> t("%d actions", actions.size)
    }
    return if (enabled) about else t("Off · %s", about)
}

/**
 * All shortcuts as coloured cards. A tap runs one, its round button opens it, and a long press shows what else can be done.
 * [picked]: while several are being selected, those that are.
 */
@Composable
fun ShortcutsPage(state: HomeState, cards: CardEvents, lift: Lift, picked: List<Long>?, onPicked: (List<Long>?) -> Unit) {
    val all = state.all?.asReversed().orEmpty() // the newest one first
    var query by rememberSaveable { mutableStateOf("") }
    val shown = remember(all, query) { all.filter { it.matches(query) } }
    val grid = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val gone = with(density) { 36.dp.toPx() }
    val scrolled by remember { derivedStateOf { grid.firstVisibleItemIndex > 0 || grid.firstVisibleItemScrollOffset > gone } }
    val title = if (picked.isNullOrEmpty()) t("All Shortcuts") else t("%d Selected", picked.size)
    val paper = MaterialTheme.signals.paper

    // The list may come a moment later than the number, first without the new one, or with one as it was before it was changed.
    LaunchedEffect(state.fresh, all, query) {
        val at = shown.indexOfFirst { it.id == state.fresh }
        if (at < 0) {
            if (all.any { it.id == state.fresh }) query = "" // it isn't among what was searched for
            return@LaunchedEffect
        }
        // By itself: a finger may stop it, and then that is that.
        if (grid.layoutInfo.visibleItemsInfo.none { it.key == state.fresh }) scope.launch { grid.animateScrollToItem(if (at < 2) 0 else at + 1) }
        delay(300)
        cards.home.onFreshShown()
    }

    Column(Modifier.fillMaxSize().background(paper).besideBars().semantics { paneTitle = title }.imePadding()) {
        if (picked == null) {
            PageBar(
                title, scrolled, paper, start = { BarButton(t("Settings"), onClick = cards.home.onSettings) },
                end = {
                    if (all.isNotEmpty()) BarButton(t("Select")) { onPicked(emptyList()) }
                    if (Voice.on) BarSymbol(Icons.Rounded.Mic, t("New Shortcut by Voice"), onClick = cards.home.onVoice)
                    BarSymbol(Glyphs.Plus, t("New Shortcut")) { cards.home.onNew(null) }
                },
            )
        } else {
            PageBar(
                title, scrolled, paper,
                start = {
                    // One takes the place of the other.
                    fun pick(ids: List<Long>) { LateTaps.ignore(300); onPicked(ids) }
                    if (picked.isEmpty()) BarButton(t("Select All")) { pick(shown.map { it.id }) } else BarButton(t("Deselect All")) { pick(emptyList()) }
                },
                end = { BarButton(t("Done"), strong = true) { onPicked(null) } },
            )
        }
        LazyVerticalGrid(
            cardColumns(), Modifier.fillMaxSize(), grid,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp), horizontalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            item("title", { GridItemSpan(maxLineSpan) }) {
                Column {
                    LargeTitle(title, below = 2.dp)
                    if (all.isNotEmpty()) SearchField(query, { query = it }, t("Search"), fill = MaterialTheme.signals.field)
                }
            }
            items(shown, { it.id }) { a ->
                ShortcutCard(
                    a, state.runs[a.id], state.needs[a.id].orEmpty(), picked?.let { a.id in it }, cards, onHold = { lift.take(a.id) },
                    onTap = { if (picked == null) cards.home.onRun(a) else onPicked(if (a.id in picked) picked - a.id else picked + a.id) },
                    modifier = Modifier.animateItem().liftedBy(lift, a.id),
                )
            }
            if (state.all != null && shown.isEmpty()) {
                item("empty", { GridItemSpan(maxLineSpan) }) {
                    if (all.isEmpty()) {
                        Empty(
                            Glyphs.Stack, t("No Shortcuts"), t("Put a few steps together and run them with one tap, or have them run by themselves."),
                            t("New Shortcut"), onClick = { cards.home.onNew(null) },
                        )
                    } else {
                        Text(t("No Results"), Modifier.padding(top = 40.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** Two cards next to each other on a phone, one with very large text, and as many as fit on a tablet. */
@Composable
fun cardColumns(): GridCells {
    val scale = LocalDensity.current.fontScale
    return GridCells.Adaptive((if (LocalConfiguration.current.screenWidthDp < 600) 132.dp else 160.dp) * (if (scale > 1.3f) scale else 1f))
}

/** A card to tap. [picked]: whether it is chosen, null while nothing is being selected. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShortcutCard(
    a: Automation, run: RunState?, needs: List<String>, picked: Boolean?, cards: CardEvents, onTap: () -> Unit, onHold: () -> Unit, modifier: Modifier,
) {
    val view = LocalView.current
    val focus = LocalFocusManager.current
    val touch = remember { MutableInteractionSource() }
    val darker = remember { Highlight(Color.Black, press = 0.1f) }
    val setup = needs.takeIf { it.isNotEmpty() }?.let { list -> t("Needs setup: %s", list.joinToString { Permissions.describe(it) }) }
    val spoken = listOfNotNull(a.title, a.about(), setup).joinToString(". ")
    val going = run.said()
    Box(modifier.givesWay(touch)) {
        CardFace(
            a, run, needs.isNotEmpty(), picked = picked,
            modifier = Modifier.clip(MaterialTheme.shapes.large).combinedClickable(
                touch, darker, role = if (picked == null) Role.Button else Role.Checkbox, onClick = onTap,
                onClickLabel = if (picked == null) t("Run") else null, onLongClickLabel = if (picked == null) t("More") else null,
                onLongClick = if (picked != null) null else ({
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    focus.clearFocus() // or the keyboard would stay in front of the menu
                    onHold()
                }),
            ).semantics {
                contentDescription = spoken
                if (going != null) stateDescription = going
                if (picked != null) toggleableState = ToggleableState(picked)
            },
        )
        if (picked == null) {
            val stops = run == RunState.RUNNING
            val label = if (stops) t("Stop %s", a.title) else t("Edit %s", a.title)
            Box(
                Modifier.align(Alignment.TopEnd).padding(top = 3.dp, end = 2.5.dp).size(48.dp).clip(CircleShape)
                    .clickable(role = Role.Button) { if (stops) cards.home.onStop(a) else cards.home.onEdit(a) }.semantics { contentDescription = label },
            )
        }
    }
}

/**
 * How a card looks. The white circle in its corner opens it or, while it runs, stops it. [needs]: it lacks a permission, and
 * a second circle warns of that. [picked]: whether it is chosen, null while nothing is being selected. [sign]: what is in the circle.
 * [line]: what stands under the name.
 */
@Composable
fun CardFace(
    a: Automation, run: RunState?, needs: Boolean, modifier: Modifier = Modifier, picked: Boolean? = null, sign: ImageVector = Icons.Rounded.MoreHoriz,
    line: String = a.about(),
) {
    val look = a.look
    val type = MaterialTheme.typography
    val ink = look.hue.shades.bottom
    // All cards are equally high, with room for a name of two lines, 21 each, and the line below it, which has 17.
    val texts = with(LocalDensity.current) { 17.sp.toDp() * (42f / 17) + 13.sp.toDp() * (17f / 13) }
    Box(modifier.fillMaxWidth().height(texts + 34.dp.withText() + 29.dp).background(look.hue.brush(), MaterialTheme.shapes.large)) {
        val size = 34.dp.withText()
        val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
        // In line with the name, however much room the symbol has around it.
        val margin = remember(look.icon, mirrored) { look.icon.margin(mirrored) }
        Icon(look.icon, null, Modifier.padding(start = 13.dp, top = 9.5.dp).offset(x = -size * margin).size(size), tint = Color.White)
        // A screen reader gets this from the card as a whole. What a short name leaves free goes to the line below it.
        Column(Modifier.align(Alignment.BottomStart).padding(start = 13.dp, end = 13.dp, bottom = 10.5.dp).heightIn(max = texts).clearAndSetSemantics {}) {
            Text(
                apart(a.title), color = Color.White, style = type.titleMedium.copy(lineHeight = 21.sp, fontWeight = FontWeight.Bold), maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (needs) t("Needs setup") else line, color = Color.White, style = type.bodySmall.copy(fontSize = 13.sp, lineHeight = 17.sp),
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        if (picked == true) Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.16f), MaterialTheme.shapes.large))
        val corner = Modifier.align(Alignment.TopEnd).padding(top = 14.dp, end = 13.5.dp)
        when (picked) {
            null -> {
                if (needs) Disc(corner.padding(end = 32.dp)) { Warning() }
                Disc(corner) {
                    when (run) {
                        RunState.RUNNING -> {
                            CircularProgressIndicator(Modifier.size(20.dp), ink, 2.dp, ink.copy(alpha = 0.2f))
                            Box(Modifier.size(8.dp).background(ink, RoundedCornerShape(1.5.dp)))
                        }
                        RunState.DONE -> Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = ink)
                        RunState.FAILED -> Warning()
                        null -> Icon(sign, null, Modifier.size(24.dp), tint = ink)
                    }
                }
            }
            true -> Disc(corner) {
                Box(Modifier.size(22.5.dp).background(MaterialTheme.signals.fill, CircleShape), Alignment.Center) {
                    Icon(Icons.Rounded.Check, null, Modifier.size(17.dp), tint = Color.White)
                }
            }
            false -> Box(corner.size(26.dp).padding(1.dp).border(1.75.dp, Color.White, CircleShape))
        }
    }
}

@Composable
private fun Disc(modifier: Modifier, content: @Composable () -> Unit) =
    Box(modifier.size(26.dp).background(Color.White, CircleShape).clearAndSetSemantics {}, Alignment.Center) { content() }

@Composable
private fun Warning() = Icon(Icons.Rounded.PriorityHigh, null, Modifier.size(18.dp), tint = Color(0xFFC8000F))
