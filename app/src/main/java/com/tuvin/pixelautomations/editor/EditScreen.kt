package com.tuvin.pixelautomations.editor

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.RunMode
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.label
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.setup.apart
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.Alert
import com.tuvin.pixelautomations.ui.Answer
import com.tuvin.pixelautomations.ui.BarSymbol
import com.tuvin.pixelautomations.ui.Capped
import com.tuvin.pixelautomations.ui.Emblem
import com.tuvin.pixelautomations.ui.Glyphs
import com.tuvin.pixelautomations.ui.Grip
import com.tuvin.pixelautomations.ui.Group
import com.tuvin.pixelautomations.ui.Hairline
import com.tuvin.pixelautomations.ui.LateTaps
import com.tuvin.pixelautomations.ui.LocalDetails
import com.tuvin.pixelautomations.ui.Menu
import com.tuvin.pixelautomations.ui.MenuItem
import com.tuvin.pixelautomations.ui.PlainField
import com.tuvin.pixelautomations.ui.SearchLook
import com.tuvin.pixelautomations.ui.SwitchRow
import com.tuvin.pixelautomations.ui.belowBars
import com.tuvin.pixelautomations.ui.besideBars
import com.tuvin.pixelautomations.ui.fades
import com.tuvin.pixelautomations.ui.focusWhen
import com.tuvin.pixelautomations.ui.margins
import com.tuvin.pixelautomations.ui.signals
import com.tuvin.pixelautomations.voice.HeardCard
import com.tuvin.pixelautomations.voice.Understood
import kotlinx.coroutines.delay

/** What the editor hands on to the rest of the app. */
class EditorEvents(
    /** Keep the changes and close. */
    val onSave: () -> Unit,
    /** Close and forget the changes, if there are any. */
    val onDiscard: () -> Unit,
    val onDelete: () -> Unit,
    val onShare: () -> Unit,
    /** Saves a copy; the original stays open. */
    val onDuplicate: () -> Unit,
    val onRun: () -> Unit,
    val onStop: () -> Unit,
    val onConnections: () -> Unit,
    val onHintClosed: () -> Unit,
)

private enum class Asking { GAPS, ADD, SETUP, RUN }

/**
 * An automation as a page of sentences: when it runs, then what it does, one card for each step. Everything can be changed
 * in place. The page keeps its changes when it closes and only asks if something is still missing. [others]: the saved
 * automations besides this one. [refresh]: changes when permissions may have changed. [run]: how a run from here is going.
 * [practice]: it is a first shortcut, and a hint above the panel says what to do next. [heard]: what it was made of, if it was said.
 * [idea]: a ready-made one that someone may only have looked at, so it asks before it keeps it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditScreen(editing: Editing, others: List<Automation>, refresh: Int, run: RunState?, events: EditorEvents, practice: Practice? = null, heard: Understood? = null, idea: Boolean = false) {
    val ctx = LocalContext.current
    val draft = editing.draft
    val catalog = remember(I18n.setting) { actionCatalog() }
    val gaps = remember(draft, others) { draft.gaps(others) }
    var answers by remember { mutableIntStateOf(0) }
    val setup = remember(draft, others, refresh, answers) { Permissions.missing(ctx, draft.build(), others) }
    val lost = lostCalendars(remember(draft) { draft.build() }, others, refresh)
    // What the saved automation lacks was seen before; only what the changes brought along is asked about at the end.
    val known = remember(editing, others, refresh, answers) { editing.base?.let { Permissions.missing(ctx, it, others) }.orEmpty() }
    val fresh = setup.filter { it !in known }

    var asking by remember { mutableStateOf<Asking?>(null) }
    var wanted by remember { mutableStateOf(!idea) }
    var naming by remember { mutableStateOf(false) }
    var choosingIcon by remember { mutableStateOf(false) }
    var choosingTrigger by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf<Path?>(null) }
    var typing by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    val drag = rememberDragging(list, editing)
    val allow = rememberAllow { answers++ }
    LaunchedEffect(editing.leaving, fresh) { if (editing.leaving && fresh.isEmpty()) events.onSave() }
    SearchForSun(editing)

    // The rows above the trigger. A list stays where it is when one appears above its first row, so it has to be taken there.
    val above = listOf(heard != null, setup.isNotEmpty() || lost.isNotEmpty(), draft.trigger != null && !draft.enabled).count { it }
    LaunchedEffect(above) { if (list.firstVisibleItemIndex <= above && list.firstVisibleItemScrollOffset == 0) list.animateScrollToItem(0) }

    // A step that was just added, or the first card that still lacks something, comes into sight with room below it for its settings.
    LaunchedEffect(editing.goal) {
        val goal = editing.goal?.takeIf { !it.granted } ?: return@LaunchedEffect
        withFrameNanos {} // only now the list has a new step
        goal.granted = true
        val key = if (goal.id == Editing.TRIGGER) "trigger" else Line.keyOf(goal.id)
        val room = list.layoutInfo.viewportSize.height
        val row = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
        if (row?.offset !in 0..room / 2) list.animateScrollToItem(above + 1 + editing.lines.indexOfFirst { it.key == key }, -room / 3)
    }

    fun leave() {
        editing.drop() // a step may still hang on another finger
        editing.strict = editing.strict || gaps.isNotEmpty()
        when {
            !editing.kept.changed -> events.onDiscard()
            !wanted -> asking = Asking.ADD
            gaps.isNotEmpty() -> asking = Asking.GAPS
            fresh.isNotEmpty() -> asking = Asking.SETUP
            else -> events.onSave()
        }
    }
    // What the question at the end is about may still turn up: the place for sunrise, or a permission given in Android's settings.
    LaunchedEffect(gaps.isEmpty(), fresh.isEmpty()) {
        if (asking == Asking.GAPS && gaps.isEmpty() || asking == Asking.SETUP && fresh.isEmpty()) {
            asking = null
            leave()
        }
    }
    fun add(at: Path, search: Boolean = false) { typing = search; adding = at }
    BackHandler { leave() } // it would go on with an old ::leave, since that one counts as equal to every newer one

    val menu = listOf(
        listOfNotNull(
            MenuItem(t("Rename"), Icons.Outlined.Edit) { naming = true },
            MenuItem(t("Choose Icon"), Icons.Outlined.Palette) { choosingIcon = true },
            MenuItem(t("Duplicate"), Icons.Rounded.ContentCopy, onClick = events.onDuplicate).takeIf { editing.base != null && gaps.isEmpty() },
        ),
        listOfNotNull(
            MenuItem(if (draft.enabled) t("Turn Off") else t("Turn On"), Icons.Rounded.PowerSettingsNew) { editing.edit { copy(enabled = !enabled) } }
                .takeIf { draft.trigger != null },
            MenuItem(t("Share"), Icons.Rounded.IosShare, onClick = events.onShare).takeIf { draft.actions.isNotEmpty() },
        ),
        editing.base?.let { outside(it) }.orEmpty(),
        listOfNotNull(
            MenuItem(t("Discard Changes"), Icons.Rounded.Restore, danger = true, onClick = events.onDiscard).takeIf { editing.kept.changed },
            MenuItem(t("Delete"), Icons.Outlined.Delete, danger = true, onClick = events.onDelete).takeIf { editing.base != null },
        ),
    ).filter { it.isNotEmpty() }

    // Without steps it can't be tried or saved.
    val lesson = practice?.takeIf { draft.actions.isNotEmpty() }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).besideBars().semantics { paneTitle = draft.title }.imePadding()) {
        Header(draft, naming, { naming = it }, { name -> editing.edit { copy(name = name) } }, { choosingIcon = true }, menu, beckons = lesson?.next == 3, ::leave)
        val rows = editing.lines
        val order = rows.map { it.key }
        // The cards glide when one comes, goes or moves. When one only opens or closes, those below stay at its edge.
        var gliding by remember(order) { mutableStateOf(true) }
        LaunchedEffect(order) { delay(450); gliding = false }
        val beside = margins()
        val details = remember(draft, others) { draft.details(others) }
        CompositionLocalProvider(LocalDetails provides details) { LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, contentPadding = PaddingValues(beside, 10.dp, beside, 28.dp)) {
            if (heard != null) item(key = "heard") { HeardCard(heard, events.onHintClosed, Modifier.padding(bottom = 16.dp)) }
            if (setup.isNotEmpty() || lost.isNotEmpty()) {
                item(key = "setup") { Box(Modifier.padding(bottom = 16.dp)) { SetupCard(setup, lost, events.onConnections) { answers++ } } }
            }
            if (draft.trigger != null && !draft.enabled) {
                item(key = "off") {
                    Group(Modifier.padding(bottom = 12.dp)) {
                        SwitchRow(t("Turned Off"), false, t("It doesn't run by itself.")) {
                            LateTaps.ignore() // the trigger comes to the same place
                            editing.edit { copy(enabled = true) }
                        }
                    }
                }
            }
            item(key = "trigger") {
                if (draft.trigger == null) NoTriggerCard({ choosingTrigger = true }) else TriggerCard(draft.trigger, editing, others, gaps, { choosingTrigger = true })
            }
            itemsIndexed(rows, key = { _, row -> row.key }, contentType = { _, row -> row::class }) { i, row ->
                val id = (row as? Line.Step)?.id
                val place = if (id != null && drag.has(id)) Modifier.zIndex(1f).graphicsLayer { translationY = drag.offsetOf(id) }
                else Modifier.animateItem(placementSpec = if (gliding) spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntOffset.VisibilityThreshold) else null)
                LineRow(row, rows.getOrNull(i - 1), editing, others, catalog, gaps, drag, onAdd = { add(it) }, modifier = place)
            }
            if (draft.actions.isEmpty()) item(key = "first") { FirstStepButton(editing.strict) { add(listOf(0)) } }
            val next = suggestions(draft, catalog)
            if (next.isNotEmpty()) item(key = "next") {
                Suggestions(next) {
                    LateTaps.ignore(300) // the next one comes to the same place
                    editing.add(listOf(draft.actions.size), it)
                }
            }
        } }
        if (!WindowInsets.isImeVisible) {
            if (lesson != null) Hint(lesson, run == RunState.RUNNING, events.onHintClosed, Modifier.padding(start = beside, end = beside, top = 8.dp, bottom = 10.dp))
            Panel(
                // The steps can be tried while the trigger isn't finished yet.
                editing, run, events, beckons = lesson?.next == 2, onRun = { if (gaps.none { it.at.isNotEmpty() }) events.onRun() else { editing.strict = true; asking = Asking.RUN } },
                onList = { typing -> add(listOf(draft.actions.size), typing) },
            )
        }
    }

    adding?.let { at ->
        // A menu waits for a tap, which it can't do inside an If or another menu.
        val offered = if (at.size == 1) catalog else catalog.map { g -> EntryGroup(g.title, g.entries.filter { it.make().fits(at) }, g.icon) }
        CatalogSheet(
            offered, onClose = { adding = null }, onPick = { editing.add(at, it) }, label = t("Search for actions"),
            suggested = suggestions(draft, offered), ready = typing,
        )
    }
    if (choosingTrigger) {
        TriggerSheet(draft.trigger, draft.once, onClose = { choosingTrigger = false }) { chosen ->
            editing.edit { copy(trigger = chosen, enabled = enabled || trigger == null) }
            editing.unfold(Editing.TRIGGER, chosen.missing().firstOrNull()?.first)
        }
    }
    if (choosingIcon) IconSheet(draft, onClose = { choosingIcon = false }) { to -> editing.edit { copy(color = to.color, symbol = to.symbol) } }
    fun lacking(of: List<Gap>) = of.map { it.text }.distinct().take(4).joinToString("\n")
    when (asking) {
        Asking.RUN -> {
            val here = gaps.filter { it.at.isNotEmpty() }
            Alert(
                t("Something is still missing"), lacking(here), onClose = { asking = null },
                answers = listOf(Answer(t("OK"), strong = true) { asking = null; here.firstOrNull()?.let(editing::show) }),
            )
        }
        Asking.GAPS -> Alert(
            t("Something is still missing"), lacking(gaps), onClose = { asking = null },
            answers = listOf(
                Answer(t("Keep Editing"), strong = true) { asking = null; gaps.firstOrNull()?.let(editing::show) },
                Answer(if (draft.trigger == null) t("Save Anyway") else t("Save Turned Off")) {
                    asking = null
                    if (draft.trigger != null) editing.edit { copy(enabled = false) }
                    events.onSave()
                },
                Answer(t("Discard Changes"), danger = true) { asking = null; events.onDiscard() },
            ),
        )
        Asking.ADD -> Alert(
            t("Add “%s”?", draft.title),
            when {
                draft.trigger == null -> t("It runs when you tap it in My Shortcuts.")
                draft.runMode == RunMode.AFTER_CONFIRMATION -> t("A notification asks you first.")
                else -> t("From then on it runs by itself.")
            }, onClose = { asking = null },
            answers = listOf(
                Answer(t("Don't Add")) { asking = null; events.onDiscard() },
                Answer(t("Add"), strong = true) { asking = null; wanted = true; leave() },
            ),
        )
        Asking.SETUP -> {
            val here = fresh.all(Permissions::isInApp) // then there is nothing to allow, only something to fill in
            Alert(
                if (here) t("“%s” isn't set up yet", draft.title) else t("“%s” needs your OK", draft.title),
                t("It can't do its job yet. Still needed: %s", fresh.joinToString { Permissions.describe(it) }), onClose = { asking = null },
                answers = listOf(
                    Answer(t("Not Now")) { asking = null; events.onSave() },
                    Answer(if (here) t("Set Up") else t("Allow"), strong = true) {
                        asking = null
                        editing.leaving = true
                        if (here) events.onConnections() else allow(fresh.filterNot(Permissions::isInApp))
                    },
                ),
            )
        }
        null -> {}
    }
}

/** The triggers to choose from; gives a new one of the chosen kind. */
@Composable
fun TriggerSheet(current: Trigger?, once: Boolean = false, onClose: () -> Unit, onPick: (Trigger) -> Unit) {
    val ctx = LocalContext.current
    val kinds = remember { triggerCatalog() }
    val chosen = current?.let { now -> kinds.flatMap { it.entries }.firstOrNull { it.make() == Kind.of(now) }?.run { set(make(), "“${now.label(once)}”") } }
    CatalogSheet(
        kinds, onClose, onPick = { onPick(it.make(textApp(ctx))) }, title = if (chosen == null) t("New Automation") else t("Trigger"), chosen = chosen, bare = true,
    )
}

// ---- The strip on top ----

/** Icon, name, a menu and the x, which [beckons] if it is the next thing to tap. The name is changed right where it stands. */
@Composable
private fun Header(
    draft: Draft, naming: Boolean, onNaming: (Boolean) -> Unit, onName: (String) -> Unit, onIcon: () -> Unit, menu: List<List<MenuItem>>, beckons: Boolean,
    onClose: () -> Unit,
) = Capped {
    Column(Modifier.background(MaterialTheme.signals.bar).belowBars()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            val look = draft.look
            val shape = RoundedCornerShape(13.dp)
            val iconName = t("Choose Icon")
            Box(
                Modifier.size(48.dp).border(1.5.dp, MaterialTheme.signals.fill, shape).clip(shape).clickable(role = Role.Button, onClick = onIcon)
                    .semantics { contentDescription = iconName },
                Alignment.Center,
            ) { Emblem(look.hue, look.icon, 40.dp) }
            Name(draft, naming, onNaming, onName, Modifier.weight(1f).padding(start = 6.dp))
            var open by remember { mutableStateOf(false) }
            Box {
                RoundSymbol(Glyphs.Sliders, t("More"), MaterialTheme.signals.fill, Color.White) { open = true }
                Menu(open, onClose = { open = false }, menu)
            }
            RoundSymbol(Icons.Rounded.Close, t("Close"), MaterialTheme.signals.knob, MaterialTheme.signals.cross, Modifier.beckons(beckons), onClose)
        }
        Hairline()
    }
}

@Composable
private fun Name(draft: Draft, naming: Boolean, onNaming: (Boolean) -> Unit, onName: (String) -> Unit, modifier: Modifier) {
    val style = MaterialTheme.typography.headlineSmall
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    if (!naming) {
        Box(
            modifier.clip(MaterialTheme.shapes.extraSmall).clickable(onClickLabel = t("Rename")) { onNaming(true) }.semantics { heading() }
                .heightIn(min = 48.dp).padding(horizontal = 4.dp),
            Alignment.CenterStart,
        ) {
            Text(
                apart(draft.title), style = style, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = if (draft.name.isBlank()) quiet else MaterialTheme.colorScheme.onSurface,
            )
        }
        return
    }
    var focused by remember { mutableStateOf(false) }
    val label = t("Name")
    PlainField(
        draft.name, onName,
        modifier.padding(horizontal = 4.dp).focusRequester(focusWhen(true)).onFocusChanged {
            if (focused && !it.isFocused) onNaming(false)
            focused = it.isFocused
        }.semantics { contentDescription = label },
        style.copy(color = MaterialTheme.colorScheme.onSurface), KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        KeyboardActions(onDone = { onNaming(false) }),
    ) { field ->
        Box(contentAlignment = Alignment.CenterStart) {
            if (draft.name.isEmpty()) Text(apart(draft.title), style = style, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
            field()
        }
    }
}

/** A symbol in a coloured circle, in a finger-sized area. */
@Composable
private fun RoundSymbol(icon: ImageVector, label: String, color: Color, ink: Color, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(
    modifier.size(44.dp, 48.dp).fades(onClick = onClick).semantics { contentDescription = label }, Alignment.Center,
) {
    Box(Modifier.size(31.dp).background(color, CircleShape), Alignment.Center) { Icon(icon, null, Modifier.size(21.dp), tint = ink) }
}

// ---- The panel at the bottom ----

/**
 * Stays at hand while the steps scroll: the search for the next action, undo and redo, share and run. [onList] opens the
 * list of actions, by a tap on the field ready to type, by pulling the panel up only to look. [beckons]: the button that
 * runs it is the next thing to tap.
 */
@Composable
private fun Panel(
    editing: Editing, run: RunState?, events: EditorEvents, beckons: Boolean, onRun: () -> Unit, onList: (typing: Boolean) -> Unit,
) = Capped {
    val shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
    val colors = MaterialTheme.signals
    val any = editing.draft.actions.isNotEmpty()
    val pull by rememberUpdatedState(onList)
    Column(
        Modifier.fillMaxWidth().background(colors.pale, shape).padding(top = 1.dp).background(colors.panel, shape).pointerInput(Unit) {
            var pulled = 0f
            detectVerticalDragGestures(onDragStart = { pulled = 0f }, onDragEnd = { if (pulled < -24.dp.toPx()) pull(false) }) { _, by -> pulled += by }
        },
    ) {
        Grip(Modifier.align(Alignment.CenterHorizontally))
        SearchLook(Modifier.padding(horizontal = 16.dp).fades { onList(true) }, colors.panelField) {
            Text(t("Search for actions"), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Hairline(Modifier.padding(top = 9.dp))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Ring(Glyphs.Undo, t("Undo"), editing.canUndo, editing::undo)
            Spacer(Modifier.weight(1f))
            Ring(Glyphs.Redo, t("Redo"), editing.canRedo, editing::redo)
            Spacer(Modifier.weight(2.4f))
            BarSymbol(Icons.Rounded.IosShare, t("Share"), enabled = any, size = 26.dp, onClick = events.onShare)
            Spacer(Modifier.weight(1f))
            when (run) {
                RunState.RUNNING -> BarSymbol(Icons.Rounded.Stop, t("Stop"), size = 34.dp, onClick = events.onStop)
                RunState.DONE -> BarSymbol(Icons.Rounded.Check, t("Run"), size = 30.dp, onClick = onRun)
                else -> BarSymbol(Icons.Rounded.PlayArrow, t("Run"), Modifier.beckons(beckons), enabled = any, size = 36.dp, onClick = onRun)
            }
        }
    }
}

@Composable
private fun Ring(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val color = if (enabled) MaterialTheme.signals.fill else MaterialTheme.signals.pale
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        Alignment.Center,
    ) {
        Box(Modifier.size(23.dp).border(1.5.dp, color, CircleShape), Alignment.Center) { Icon(icon, null, Modifier.size(16.dp), tint = color) }
    }
}
