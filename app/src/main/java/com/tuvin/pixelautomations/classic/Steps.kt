package com.tuvin.pixelautomations.classic

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.editor.Editing
import com.tuvin.pixelautomations.editor.Path
import com.tuvin.pixelautomations.editor.fits
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.MenuOption
import com.tuvin.pixelautomations.setup.apart
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.LateTaps

/**
 * What every card of a step needs, however deep it stands. [others]: the automations it can run. [missing]: the red lines for a step.
 * [onRemoved] gets the name of a step or a button that was just taken away.
 */
class StepsContext(
    val editing: Editing, val others: List<Automation>, val groups: List<EntryGroup<Action>>, val missing: Map<Path, List<String>>, val onRemoved: (String) -> Unit,
)

/** The [steps] of the automation or, with [branch], those in a branch of one of them, and a button to add another. */
@Composable
fun Steps(steps: List<Action>, context: StepsContext, branch: Path = emptyList()) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    steps.forEachIndexed { i, step ->
        val id = context.editing.idOf(branch + i)
        if (id != null) key(id) { StepCard(step, id, branch + i, last = i == steps.lastIndex, context) }
    }
    var adding by rememberSaveable { mutableStateOf(false) }
    OutlinedButton({ adding = true }) {
        Icon(Icons.Filled.Add, null)
        Text(t("Add Action"))
    }
    if (adding) {
        val end = branch + steps.size
        val offered = context.groups.map { group -> EntryGroup(group.title, group.color, *group.entries.filter { it.make().fits(end) }.toTypedArray()) }
        EntrySheet(t("Add Action"), offered, onClose = { adding = false }) { context.editing.add(end, it) }
    }
}

@Composable
private fun StepCard(step: Action, id: Int, at: Path, last: Boolean, context: StepsContext) {
    val editing = context.editing
    val name = context.groups.of(step).name
    fun change(to: Action) = editing.change(id, to)
    fun move(by: Int) {
        LateTaps.ignore(300) // another step's buttons come under the finger
        editing.shift(id, by)
    }
    fun removed(what: String) {
        LateTaps.ignore()
        context.onRemoved(what)
    }
    Card(Modifier.fillMaxWidth().goal(editing, id), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(12.dp), Arrangement.spacedBy(6.dp)) {
            Beside(
                240.dp,
                text = {
                    Text(
                        "${at.last() + 1}. ${apart(name)}", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.titleSmall,
                    )
                },
            ) {
                IconButton({ move(-1) }, enabled = at.last() > 0) { Icon(Icons.Filled.ArrowUpward, t("Move Up")) }
                IconButton({ move(1) }, enabled = !last) { Icon(Icons.Filled.ArrowDownward, t("Move Down")) }
                IconButton({ editing.remove(id); removed(name) }) { Icon(Icons.Filled.Close, t("Remove %s", name)) }
            }
            context.missing[at]?.forEach { Wrong(it) }
            when (step) {
                is Action.If -> {
                    Branch(t("If"), Tint.Amber) {
                        ConditionFields(step.condition, editing.conditions.getOrPut(id) { mutableMapOf() }) { change(step.copy(condition = it)) }
                    }
                    Branch(t("Then"), Tint.Green) { Steps(step.then, context, at + 0) }
                    Branch(t("Otherwise"), Tint.Orange) { Steps(step.otherwise, context, at + 1) }
                }
                is Action.ChooseFromMenu -> {
                    ActionFields(step, context.others, ::change)
                    val options = step.options
                    options.forEachIndexed { i, option ->
                        Branch(t("Option %d", i + 1), Tint.Indigo) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Field(t("Button %d", i + 1), option.label, Modifier.weight(1f)) { label ->
                                    change(step.copy(options = options.mapIndexed { j, o -> if (j == i) o.copy(label = label) else o }))
                                }
                                IconButton({ change(step.copy(options = options.filterIndexed { j, _ -> j != i })); removed(option.label) }, enabled = options.size > 1) {
                                    Icon(Icons.Filled.Close, t("Remove “%s”", option.label))
                                }
                            }
                            Steps(option.actions, context, at + i)
                        }
                    }
                    if (options.size < 3) {
                        OutlinedButton({ change(step.copy(options = options + MenuOption(t("Option %d", options.size + 1)))) }) { Text(t("Add Button")) }
                    }
                    Small(t("Shows a notification with up to 3 buttons (Android's limit). The chosen one runs, then the actions below."))
                }
                else -> ActionFields(step, context.others, ::change)
            }
        }
    }
}

/** A part of a step under its own name, with a line in the same [color] down its side. */
@Composable
private fun Branch(name: String, color: Color, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.padding(top = 4.dp), Arrangement.spacedBy(6.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Caption(name, Modifier.padding(start = 8.dp), color)
    }
    Column(
        Modifier.fillMaxWidth().drawBehind {
            val line = Size(3.dp.toPx(), size.height)
            drawRoundRect(
                color, Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - line.width else 0f, 0f), line, CornerRadius(2.dp.toPx()), alpha = 0.45f,
            )
        }.padding(start = 15.dp),
        Arrangement.spacedBy(6.dp), content = content,
    )
}

/** Comes into sight when it was just added or when something is missing in it: see [Editing.goal]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.goal(editing: Editing, id: Int): Modifier {
    val place = remember { BringIntoViewRequester() }
    LaunchedEffect(editing.goal) {
        val goal = editing.goal?.takeIf { it.id == id && !it.granted } ?: return@LaunchedEffect
        goal.granted = true
        withFrameNanos {} // a new card has no place on the page before
        place.bringIntoView()
    }
    return bringIntoViewRequester(place)
}
