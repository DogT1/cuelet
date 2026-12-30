package com.tuvin.pixelautomations.editor

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.PutBack
import com.tuvin.pixelautomations.model.RunMode
import com.tuvin.pixelautomations.model.Sentence
import com.tuvin.pixelautomations.model.Slot
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.label
import com.tuvin.pixelautomations.model.sentence
import com.tuvin.pixelautomations.model.text
import com.tuvin.pixelautomations.setup.apart
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.ActionRow
import com.tuvin.pixelautomations.ui.ChoiceRow
import com.tuvin.pixelautomations.ui.Glyphs
import com.tuvin.pixelautomations.ui.LateTaps
import com.tuvin.pixelautomations.ui.Lined
import com.tuvin.pixelautomations.ui.Menu
import com.tuvin.pixelautomations.ui.MenuItem
import com.tuvin.pixelautomations.ui.Note
import com.tuvin.pixelautomations.ui.SmallX
import com.tuvin.pixelautomations.ui.SwitchRow
import com.tuvin.pixelautomations.ui.Tile
import com.tuvin.pixelautomations.ui.ValueRow
import com.tuvin.pixelautomations.ui.signals
import com.tuvin.pixelautomations.ui.softShadow
import com.tuvin.pixelautomations.ui.withText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// ---- What all cards of the editor share ----

/** A white card with a soft shadow. [lifted]: it hangs on a finger. */
@Composable
internal fun EditorCard(modifier: Modifier = Modifier, lifted: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val shape = MaterialTheme.shapes.medium
    val rim = MaterialTheme.signals.rim
    val up by animateFloatAsState(if (lifted) 1f else 0f, label = "lift")
    Column(
        modifier.fillMaxWidth().scale(1f + 0.02f * up).softShadow(14.dp, blur = 7.dp + 13.dp * up, down = 2.dp + 7.dp * up, strength = 0.07f + 0.15f * up)
            .clip(shape).background(MaterialTheme.colorScheme.surfaceContainer).then(if (rim != null) Modifier.border(1.dp, rim, shape) else Modifier),
        content = content,
    )
}

/** The blue circle behind a sentence: its arrow points down while the settings are shown. */
@Composable
private fun FoldMark(open: Boolean) {
    val blue = MaterialTheme.signals.fill
    val turn by animateFloatAsState(if (open) 90f else 0f, label = "fold")
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(Modifier.padding(start = 8.dp).size(22.dp.withText()).border(1.5.dp, blue, CircleShape), Alignment.Center) {
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(19.dp.withText()).graphicsLayer { rotationZ = if (mirrored) -turn else turn },
            tint = blue,
        )
    }
}

/**
 * The upper part of a card: a symbol and the sentence, with a [note] below. A tap next to the values shows or hides the
 * settings. A screen reader starts with the branch the step is [inside] and offers its [moves] too. [remove]: the x in the corner.
 */
@Composable
private fun <T> Head(
    sentence: Sentence, current: T, options: (Slot) -> Options<T>?, onPick: (T) -> Unit, onOpen: (Slot) -> Unit, missing: Set<Slot>,
    open: Boolean, onFold: () -> Unit, modifier: Modifier = Modifier, note: String? = null, inside: String? = null,
    moves: List<CustomAccessibilityAction> = emptyList(), remove: (@Composable () -> Unit)? = null, symbol: @Composable () -> Unit,
) = Box {
    val spoken = listOfNotNull(inside?.let { t("In “%s”", it) }, sentence.text(), note).joinToString(". ")
    Column(
        modifier.fillMaxWidth().clickable(onClickLabel = if (open) t("Hide settings") else t("Show settings"), role = Role.Button, onClick = onFold)
            .semantics {
                contentDescription = spoken
                if (open) collapse { onFold(); true } else expand { onFold(); true }
                customActions = moves
            }
            .heightIn(min = 52.dp).padding(start = 14.dp, end = if (remove == null) 14.dp else 44.dp, top = 13.dp, bottom = 13.dp),
        Arrangement.Center,
    ) {
        SentenceView(
            sentence, current, options, onPick, onOpen, missing = missing,
            // Whatever its size, the words after it start at the same place in all cards.
            start = { Box(Modifier.padding(end = 8.dp).widthIn(min = 24.dp)) { symbol() } }, end = { FoldMark(open) },
        )
        if (note != null) Text(note, Modifier.padding(top = 3.dp).clearAndSetSemantics {}, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (remove != null) Box(Modifier.align(Alignment.TopEnd).padding(top = 2.dp)) { remove() }
}

/**
 * The settings below the sentence, each group of them behind a thicker line, unless there is nothing in it. Their names are
 * a little bolder than their values.
 */
@Composable
private fun ColumnScope.Unfolded(open: Boolean, vararg groups: @Composable () -> Unit) =
    AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        ProvideTextStyle(MaterialTheme.typography.labelLarge) {
            Column {
                groups.forEach { rows ->
                    Layout({ Box(Modifier.fillMaxWidth().height(2.dp).background(MaterialTheme.signals.split)); Lined(rows = rows) }) { (line, all), limits ->
                        val below = all.measure(limits)
                        val split = line.measure(limits).takeIf { below.height > 0 }
                        val top = split?.height ?: 0
                        layout(limits.maxWidth, top + below.height) { split?.place(0, 0); below.place(0, top) }
                    }
                }
            }
        }
    }

/** The line from one card to the next, or only some room where a branch begins or ends. A [lifted] card has none, but keeps its room. */
@Composable
internal fun Wire(tied: Boolean, lifted: Boolean) = Box(Modifier.fillMaxWidth().height(if (tied) 10.dp else 20.dp), Alignment.Center) {
    if (tied && !lifted) Box(Modifier.size(2.dp, 10.dp).background(MaterialTheme.signals.wire))
}

// ---- The trigger ----

/** Unfolds a card, or none, after a tap. The page moves then, and the second of two quick taps would hit something else on it. */
private fun Editing.turn(id: Int?, at: Slot? = null) {
    LateTaps.ignore(300)
    unfold(id, at)
}

/** When it runs, whether it asks before that, and what happens afterwards. */
@Composable
fun TriggerCard(trigger: Trigger, editing: Editing, others: List<Automation>, gaps: List<Gap>, onChooseKind: () -> Unit, modifier: Modifier = Modifier) {
    val draft = editing.draft
    val open = editing.open == Editing.TRIGGER
    val missing = gaps.at(emptyList(), editing)
    var picking by remember { mutableStateOf<Slot?>(null) }
    fun change(to: Trigger) = editing.edit { copy(trigger = to) }
    fun open(slot: Slot) { if (trigger.picker(slot, ::change) != null) picking = slot else editing.turn(Editing.TRIGGER, slot) }

    EditorCard(modifier) {
        Head(
            trigger.sentence(draft.once), trigger, trigger::options, ::change, ::open, missing.keys, open,
            onFold = { editing.turn(Editing.TRIGGER.takeIf { !open }) },
            note = when {
                !draft.enabled -> t("Turned off")
                draft.runMode == RunMode.IMMEDIATELY -> t("Runs immediately")
                else -> t("Asks before running")
            },
        ) { Icon(trigger.icon, null, Modifier.size(24.dp.withText()), tint = if (draft.enabled) trigger.hue.solid else MaterialTheme.colorScheme.onSurfaceVariant) }
        Unfolded(
            open,
            { ValueRow(t("Trigger"), Kind.of(trigger)?.let { t(it.label) }.orEmpty(), onClick = onChooseKind) },
            { trigger.options(Slot.EVENT)?.forEach { (label, option) -> ChoiceRow(label, option == trigger) { change(option) } } },
            { TriggerFields(trigger, draft.once, missing, editing.ready, editing.sun, ::open, ::change) },
            {
                fun run(mode: RunMode) = editing.edit { copy(runMode = mode) }
                ChoiceRow(t("Run After Confirmation"), draft.runMode == RunMode.AFTER_CONFIRMATION, t("A notification asks you first.")) { run(RunMode.AFTER_CONFIRMATION) }
                ChoiceRow(t("Run Immediately"), draft.runMode == RunMode.IMMEDIATELY, t("It just runs, also while the phone is locked.")) { run(RunMode.IMMEDIATELY) }
                if (draft.runMode == RunMode.IMMEDIATELY) {
                    SwitchRow(t("Notify When Run"), draft.notifyWhenRun) { on -> editing.edit { copy(notifyWhenRun = on) } }
                }
                val back = remember(draft, others) { draft.backNote(others) }
                SwitchRow(t("Only Once"), draft.once, draft.onceNote(back)) { on -> editing.edit { copy(once = on) } }
                if (back != null) {
                    SwitchRow(t("Put It Back Afterwards"), draft.putBack != null, back) { on -> editing.edit { copy(putBack = if (on) PutBack() else null) } }
                    if (draft.putBack != null && trigger is Trigger.TimeOfDay) TimeRow(t("Until"), draft.putBack.minute) { editing.edit { copy(putBack = PutBack(it)) } }
                }
            },
            {
                ActionRow(t("Remove Trigger"), danger = true) {
                    LateTaps.ignore()
                    editing.edit { copy(trigger = null, enabled = true) }
                }
            },
        )
    }
    picking?.let { slot -> trigger.picker(slot, ::change)?.invoke { picking = null } }
}

/** Stands in place of the trigger while there is none. */
@Composable
fun NoTriggerCard(onClick: () -> Unit, modifier: Modifier = Modifier) = EditorCard(modifier) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.AddCircle, null, Modifier.size(24.dp.withText()), tint = MaterialTheme.signals.fill)
        Column(Modifier.weight(1f)) {
            Text(t("Add a Trigger"), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text(
                t("Then it runs by itself. Without one, it runs when you tap it."),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun List<Gap>.at(place: Path, editing: Editing): Map<Slot, String> =
    if (!editing.strict) emptyMap() else filter { it.at == place && it.slot != null }.associate { it.slot!! to it.text }

// ---- The steps ----

/** One row below the trigger. [above] is the row before it, null for the trigger itself. */
@Composable
fun LineRow(
    line: Line, above: Line?, editing: Editing, others: List<Automation>, catalog: List<EntryGroup<Action>>, gaps: List<Gap>,
    drag: Dragging, onAdd: (Path) -> Unit, modifier: Modifier = Modifier,
) = Column(modifier) {
    val lifted = line is Line.Step && editing.dragged == line.id
    val behind = above is Line.Step && editing.dragged == above.id // the card it would lead away from hangs on the finger
    if (line !is Line.Add) Wire(tied = line.isPlain() && (above == null || above.isPlain()), lifted || behind)
    val inset = Modifier.padding(start = (20 * line.depth).dp)
    when (line) {
        is Line.Step -> StepCard(line, editing, others, catalog, gaps, drag, onAdd, inset)
        is Line.Mark -> MarkCard(line, catalog.of(line.of), editing, inset)
        is Line.Add -> AddButton(inset) { onAdd(line.at) }
    }
}

private fun Line.isPlain() = this is Line.Step && action.branches.isEmpty()

@Composable
private fun StepCard(
    step: Line.Step, editing: Editing, others: List<Automation>, catalog: List<EntryGroup<Action>>, gaps: List<Gap>, drag: Dragging,
    onAdd: (Path) -> Unit, modifier: Modifier,
) {
    val a = step.action
    val entry = catalog.of(a)
    val open = editing.open == step.id
    val missing = gaps.at(step.at, editing)
    var picking by remember { mutableStateOf<Slot?>(null) }
    fun change(to: Action) = editing.change(step.id, to)
    val pickContact = rememberContactPicker { number, name ->
        if (a is Action.SendLocation) change(a.copy(to = number, toName = name)) else if (a is Action.SendSms) change(a.copy(to = number))
    }
    fun open(slot: Slot) = when {
        slot == Slot.CONTACT -> pickContact()
        slot == Slot.CONDITION || a.picker(slot, ::change) != null -> picking = slot
        else -> editing.turn(step.id, slot)
    }

    val more = listOf(
        MenuItem(t("Duplicate"), Icons.Rounded.ContentCopy) { editing.duplicate(step.id) },
        MenuItem(t("Add Action Below"), Icons.Rounded.Add) { onAdd(step.at.dropLast(1) + (step.at.last() + 1)) },
    )
    val moves = listOfNotNull(
        MenuItem(t("Move Up"), Icons.Rounded.ArrowUpward) { editing.move(step.id, -1) }.takeIf { editing.canMove(step.at, -1) },
        MenuItem(t("Move Down"), Icons.Rounded.ArrowDownward) { editing.move(step.id, 1) }.takeIf { editing.canMove(step.at, 1) },
    )
    val remove = MenuItem(t("Remove"), Icons.Outlined.Delete, danger = true) { editing.remove(step.id) }

    EditorCard(modifier, lifted = editing.dragged == step.id) {
        Head(
            a.sentence(), a, { a.options(it, others) }, ::change, ::open, missing.keys, open,
            onFold = { editing.turn(step.id.takeIf { !open }) },
            modifier = Modifier.liftable(step.id, drag), inside = step.inside,
            moves = (moves + more).map { CustomAccessibilityAction(it.text) { it.onClick(); true } },
            remove = { SmallX(t("Remove %s", entry.name), onClick = remove.onClick) },
        ) {
            var menu by remember { mutableStateOf(false) }
            Box {
                Tile(
                    entry.icon, entry.hue.solid,
                    Modifier.clickable(role = Role.Button) { menu = true }.semantics { contentDescription = t("Move or duplicate %s", entry.name) }, size = 22.dp,
                )
                Menu(menu, onClose = { menu = false }, listOf(more, moves, listOf(remove)).filter { it.isNotEmpty() })
            }
        }
        Unfolded(open, { ActionFields(a, others, missing, editing.ready, ::open, ::change) })
    }
    if (a is Action.If && picking == Slot.CONDITION) {
        val conditions = remember { conditionCatalog() }
        CatalogSheet(
            conditions, onClose = { picking = null }, onPick = { change(a.copy(condition = it)) }, title = t("Condition"),
            chosen = conditions.of(a.condition).set(a.condition, a.condition.label()),
        )
    } else {
        picking?.let { slot -> a.picker(slot, ::change)?.invoke { picking = null } }
    }
}

/** “Otherwise”, “End If” or the name of a menu's button: what follows belongs to it. The x takes that away. */
@Composable
private fun MarkCard(mark: Line.Mark, of: Entry<Action>, editing: Editing, modifier: Modifier) = EditorCard(modifier) {
    Row(Modifier.heightIn(min = 52.dp).padding(start = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Tile(of.icon, of.hue.solid, size = 22.dp)
        Text(apart(mark.text), Modifier.weight(1f).padding(vertical = 13.dp), style = MaterialTheme.typography.titleLarge)
        if (mark.without != null) SmallX(t("Remove “%s”", mark.text)) { editing.change(mark.id, mark.without) }
    }
}

@Composable
private fun AddButton(modifier: Modifier, onClick: () -> Unit) = Row(
    // In the middle between two cards. It is as high as a finger needs, but reaches into the room that the row below brings.
    modifier.padding(top = 5.dp).layout { button, limits ->
        val placed = button.measure(limits)
        layout(placed.width, placed.height - 15.dp.roundToPx()) { placed.place(0, 0) }
    }.clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 14.dp),
    Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    Icon(Icons.Rounded.AddCircle, null, Modifier.size(22.dp.withText()), tint = MaterialTheme.signals.fill)
    Text(t("Add Action"), color = MaterialTheme.colorScheme.primary)
}

/** The wide button in an automation that has no steps yet. */
@Composable
fun FirstStepButton(missing: Boolean, onClick: () -> Unit) = Column(Modifier.padding(top = 26.dp)) {
    Text(
        t("Add what your phone should do. The steps run one after the other."), Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
    )
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.primaryContainer)
            .clickable(role = Role.Button, onClick = onClick).heightIn(min = 52.dp).padding(horizontal = 12.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.AddCircle, null, Modifier.size(24.dp.withText()), tint = MaterialTheme.signals.fill)
        Text(t("Add Action"), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
    if (missing) Note(t("Add at least one action"), Modifier.padding(top = 8.dp), MaterialTheme.colorScheme.error)
}

/** What could come next, each with a plus. */
@Composable
fun Suggestions(entries: List<Entry<Action>>, onPick: (Action) -> Unit) = Column {
    val type = MaterialTheme.typography
    Text(
        t("Next Action Suggestions"), Modifier.padding(top = 36.dp, bottom = 9.dp).semantics { heading() },
        style = type.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        entries.forEach { entry ->
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
                    .clickable(onClickLabel = t("Add"), role = Role.Button) { onPick(entry.make()) }.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
            ) {
                Tile(entry.icon, entry.hue.solid, size = 22.dp)
                Text(entry.name, Modifier.weight(1f), style = type.titleMedium)
                Icon(Glyphs.Plus, null, Modifier.size(24.dp.withText()), tint = MaterialTheme.signals.fill)
            }
        }
    }
}

// ---- Moving a step with the finger ----

/** A card that was picked up with a long press follows the finger, and the others make room for it. */
@Stable
class Dragging(private val list: LazyListState, private val editing: Editing, private val edge: Float, private val scope: CoroutineScope) {
    /** Where the card hangs, counted from the top of the list. */
    private var top by mutableFloatStateOf(0f)

    /** The card that was let go, and how far it still is from its place. */
    private var falling by mutableStateOf<Pair<Int, Float>?>(null)

    private fun row(key: Any) = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }

    fun lift(id: Int) {
        top = (row(Line.keyOf(id)) ?: return).offset.toFloat()
        editing.lift(id)
    }

    fun move(by: Float) { top += by }

    /** Whether [id] is on its way: then it is drawn above the others, [offsetOf] away from its place. */
    fun has(id: Int) = editing.dragged == id || falling?.first == id
    fun offsetOf(id: Int): Float = if (editing.dragged == id) row(Line.keyOf(id))?.let { top - it.offset } ?: 0f else falling?.takeIf { it.first == id }?.second ?: 0f

    fun drop() {
        val id = editing.dragged ?: return
        val from = offsetOf(id)
        falling = id to from
        editing.drop()
        scope.launch {
            animate(from, 0f, animationSpec = spring(stiffness = 600f)) { now, _ -> falling = id to now }
            falling = null
        }
    }

    /** Looks at every frame whether the card has passed another one or hangs at the edge, where the list moves on. */
    suspend fun follow(onPass: () -> Unit) {
        while (true) {
            withFrameNanos {}
            val me = row(Line.keyOf(editing.dragged ?: return)) ?: continue
            val info = list.layoutInfo
            val above = info.viewportStartOffset + edge - top
            val below = top + me.size - (info.viewportEndOffset - edge)
            if (above > 0 || below > 0) list.scrollBy((if (above > 0) -above else below) * 0.14f)

            // After a move the list needs a moment to put the rows in their new order.
            val order = editing.lines.map { it.key }
            val seen = list.layoutInfo.visibleItemsInfo.map { it.key }.filter { it in order }
            if (seen != order.filter { it in seen }) continue
            val middle = top + me.size / 2f
            for (by in listOf(-1, 1)) {
                val rows = editing.passed(by).mapNotNull { row(it.key) }
                if (rows.isEmpty()) continue
                val half = (rows.minOf { it.offset } + rows.maxOf { it.offset + it.size }) / 2f
                if (if (by < 0) middle < half else middle > half) {
                    // The list must not follow the card when that one was the first in sight.
                    list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
                    editing.drag(by)
                    onPass()
                    break
                }
            }
        }
    }
}

@Composable
fun rememberDragging(list: LazyListState, editing: Editing): Dragging {
    val edge = with(LocalDensity.current) { 64.dp.toPx() }
    val scope = rememberCoroutineScope()
    val drag = remember(list, editing, edge) { Dragging(list, editing, edge, scope) }
    val view = LocalView.current
    if (editing.dragged != null) LaunchedEffect(drag) { drag.follow { view.performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK) } }
    return drag
}

/** Lets a long press pick up the step [id]. */
@Composable
private fun Modifier.liftable(id: Int, drag: Dragging): Modifier {
    val view = LocalView.current
    return pointerInput(id, drag) {
        awaitEachGesture {
            val held = awaitLongPressOrCancellation(awaitFirstDown(requireUnconsumed = false).id) ?: return@awaitEachGesture
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            drag.lift(id)
            try {
                while (true) {
                    // Taken before the card and its values see it, so that letting go is no tap on them.
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == held.id } ?: break
                    drag.move(change.positionChangeIgnoreConsumed().y)
                    change.consume()
                    if (change.changedToUpIgnoreConsumed()) break
                }
            } finally {
                drag.drop()
            }
        }
    }
}
