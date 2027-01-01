package com.tuvin.pixelautomations.classic

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.editor.AppViewModel
import com.tuvin.pixelautomations.editor.Draft
import com.tuvin.pixelautomations.editor.Editing
import com.tuvin.pixelautomations.editor.GALLERY
import com.tuvin.pixelautomations.editor.Gap
import com.tuvin.pixelautomations.editor.Kind
import com.tuvin.pixelautomations.editor.RunState
import com.tuvin.pixelautomations.editor.SearchForSun
import com.tuvin.pixelautomations.editor.backNote
import com.tuvin.pixelautomations.editor.details
import com.tuvin.pixelautomations.editor.gallery
import com.tuvin.pixelautomations.editor.gaps
import com.tuvin.pixelautomations.editor.helpFor
import com.tuvin.pixelautomations.editor.lostCalendars
import com.tuvin.pixelautomations.editor.onceNote
import com.tuvin.pixelautomations.editor.rememberAllow
import com.tuvin.pixelautomations.editor.runners
import com.tuvin.pixelautomations.editor.textApp
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.PutBack
import com.tuvin.pixelautomations.model.RunMode
import com.tuvin.pixelautomations.outside.Outside
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.setup.apart
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.LateTaps
import com.tuvin.pixelautomations.ui.LocalDetails
import com.tuvin.pixelautomations.voice.remarks

private enum class Asking { LEAVE, SAVE, RUN, DELETE }

/**
 * An automation as cards: when it runs, what it does, and how. [others]: the saved ones besides it. [refresh]: changes when permissions may
 * have changed. [onTrigger] opens the list of triggers, and [onRun] runs the draft or stops it.
 */
@Composable
fun EditScreen(
    vm: AppViewModel, editing: Editing, others: List<Automation>, refresh: Int, onTrigger: () -> Unit, onConnections: () -> Unit, onRun: (Automation) -> Unit,
) {
    val ctx = LocalContext.current
    val draft = editing.draft
    val trigger = draft.trigger
    val saved = editing.base
    val gaps = remember(draft, others, I18n.setting) { draft.gaps(others) }
    val red = if (editing.strict) gaps.groupBy({ it.at }, { it.text }) else emptyMap()
    var answers by remember { mutableIntStateOf(0) }
    val setup = remember(draft, others, refresh, answers) { Permissions.missing(ctx, draft.build(), others) }
    val lost = lostCalendars(remember(draft) { draft.build() }, others, refresh)
    var asking by rememberSaveable { mutableStateOf<Asking?>(null) }
    SearchForSun(editing)

    // What was taken away last comes back with Undo, until something else is changed.
    val messages = remember { SnackbarHostState() }
    var removed by remember { mutableStateOf<Pair<String, Draft>?>(null) }
    val undoable = removed?.takeIf { it.second === draft } // an equal one may have come about by other changes
    LaunchedEffect(undoable) {
        val name = undoable?.first ?: return@LaunchedEffect
        if (messages.showSnackbar(t("Deleted “%s”", name), t("Undo"), duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) {
            LateTaps.ignore()
            editing.undo()
        }
    }

    fun leave() {
        // Whoever only looked at a ready-made one has nothing to lose.
        val asItWas = saved == null && vm.tab == GALLERY && gallery(textApp(ctx)).any { (_, ideas) -> ideas.any { Draft.of(it) == draft } }
        if (editing.kept.changed && !asItWas) asking = Asking.LEAVE else vm.discardDraft()
    }
    fun save() {
        editing.strict = editing.strict || gaps.isNotEmpty()
        when {
            saved != null && !editing.kept.changed -> vm.discardDraft()
            gaps.isNotEmpty() -> asking = Asking.SAVE
            else -> vm.saveDraft()
        }
    }
    /** Undo in the list brings back what was saved, without changes that nobody confirmed. */
    fun delete(a: Automation) {
        vm.discardDraft()
        vm.delete(listOf(a))
    }
    // The place for sunrise may turn up while its question is open.
    LaunchedEffect(gaps.isEmpty()) {
        if (gaps.isEmpty() && asking == Asking.SAVE) {
            asking = null
            save()
        }
    }
    BackHandler { leave() }

    // One without a trigger is a shortcut that runs when it is tapped.
    val title = when {
        saved == null -> if (trigger == null) t("New Shortcut") else t("New Automation")
        else -> if (trigger == null) t("Edit") else t("Edit Automation")
    }
    CardPage(
        title, start = { TextButton(::leave) { Text(t("Cancel")) } },
        end = { TextButton(::save) { Text(t("Done")) } }, messages,
    ) {
        vm.heard?.let {
            Section(t("You said")) {
                Text(apart("“${it.said}”"))
                it.remarks.forEach { remark -> Small(remark, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        Section(t("When")) {
            val kind = trigger?.let(Kind::of)
            Beside(
                240.dp,
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Tile(symbolOf(kind), colorOf(kind))
                        Text(
                            if (kind == null) t("When I tap it") else t(kind.label), Modifier.padding(start = 14.dp),
                            fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium,
                        )
                    }
                },
            ) { TextButton(onTrigger) { Text(t("Change")) } }
        }
        if (trigger != null) Section(t(Kind.of(trigger)!!.label), Modifier.goal(editing, Editing.TRIGGER)) {
            red[emptyList()]?.forEach { Wrong(it) }
            TriggerFields(trigger, editing.triggers, draft.once, editing.sun) { editing.edit { copy(trigger = it) } }
        }
        if (setup.isNotEmpty() || lost.isNotEmpty()) SetupCard(setup, lost, onConnections) { answers++ }
        Section(t("Do")) {
            if (draft.actions.isEmpty()) red[listOf(0)]?.forEach { Wrong(it) }
            val groups = remember(I18n.setting) { actionGroups() }
            val details = remember(draft, others) { draft.details(others) }
            CompositionLocalProvider(LocalDetails provides details) {
                Steps(draft.actions, StepsContext(editing, others, groups, red) { removed = it to editing.draft })
            }
        }
        Section(t("Options")) {
            if (trigger != null) {
                Choices(listOf(t("Run After Confirmation") to RunMode.AFTER_CONFIRMATION, t("Run Immediately") to RunMode.IMMEDIATELY), draft.runMode) {
                    editing.edit { copy(runMode = it) }
                }
                if (draft.runMode == RunMode.IMMEDIATELY) OnOff(t("Notify When Run"), draft.notifyWhenRun) { editing.edit { copy(notifyWhenRun = it) } }
                val back = remember(draft, others, I18n.setting) { draft.backNote(others) }
                OnOff(t("Only Once"), draft.once) { editing.edit { copy(once = it) } }
                Small(draft.onceNote(back))
                if (back != null) {
                    OnOff(t("Put It Back Afterwards"), draft.putBack != null) { editing.edit { copy(putBack = if (it) PutBack() else null) } }
                    if (draft.putBack != null && trigger is Trigger.TimeOfDay) TimeField(t("Until"), draft.putBack.minute) { editing.edit { copy(putBack = PutBack(it)) } }
                    Small(back)
                }
            }
            Field(t("Name (optional)"), draft.name) { editing.edit { copy(name = it) } }
        }

        val running = vm.runs[draft.id] == RunState.RUNNING
        OutlinedButton(
            {
                // The steps can be tried while the trigger isn't finished yet.
                if (running || gaps.none { it.at.isNotEmpty() }) onRun(draft.build()) else { editing.strict = true; asking = Asking.RUN }
            },
            Modifier.fillMaxWidth(),
        ) {
            Icon(if (running) Icons.Filled.Stop else Icons.Filled.PlayArrow, null)
            Text(if (running) t("Stop") else t("Run Now"), Modifier.padding(start = 8.dp))
        }
        if (saved != null) {
            if (remember { Outside.canPin(ctx) }) TextButton(
                {
                    LateTaps.ignore() // a second tap would ask for another icon
                    Outside.pin(ctx, saved)
                },
                Modifier.fillMaxWidth(),
            ) { Text(t("Add to Home Screen")) }
            val onTile = Outside.tile == saved.id
            TextButton(
                {
                    LateTaps.ignore() // the same button does the opposite next
                    if (onTile) Outside.clearTile(ctx) else Outside.addTile(ctx, saved)
                },
                Modifier.fillMaxWidth(),
            ) { Text(if (onTile) t("Remove from Quick Settings") else t("Add to Quick Settings")) }
            TextButton({ if (runners(listOf(saved), others).isEmpty()) delete(saved) else asking = Asking.DELETE }, Modifier.fillMaxWidth()) {
                Text(if (trigger == null) t("Delete") else t("Delete Automation"), color = Color(0xFFE5484D))
            }
        }
    }

    fun lacking(of: List<Gap>) = of.map { it.text }.distinct().take(4).joinToString("\n")
    val close = { asking = null }
    when (asking) {
        Asking.LEAVE -> Question(t("Discard your changes?"), yes = t("Discard Changes"), onYes = vm::discardDraft, no = t("Keep Editing"), onClose = close)
        Asking.SAVE -> Question(
            t("Something is still missing"), lacking(gaps), yes = t("Keep Editing"), onYes = { gaps.firstOrNull()?.let(editing::show) },
            no = if (trigger == null) t("Save Anyway") else t("Save Turned Off"),
            onNo = {
                if (trigger != null) editing.edit { copy(enabled = false) }
                vm.saveDraft()
            },
            onClose = close,
        )
        Asking.RUN -> {
            val here = gaps.filter { it.at.isNotEmpty() }
            Question(t("Something is still missing"), lacking(here), yes = t("OK"), onYes = { here.firstOrNull()?.let(editing::show) }, onClose = close)
        }
        Asking.DELETE -> if (saved != null) Question(
            t("Delete “%s”?", saved.title), t("Still needed by: %s", runners(listOf(saved), others).joinToString { it.title }), yes = t("Delete"),
            onYes = { delete(saved) }, no = t("Cancel"), onClose = close,
        )
        null -> {}
    }
}

/** What the automation still needs from the phone, and where to find what Android hides well. */
@Composable
private fun SetupCard(missing: List<String>, lost: List<String>, onConnections: () -> Unit, onAnswer: () -> Unit) =
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.errorContainer)) {
        val allow = rememberAllow(onAnswer)
        val android = missing.filterNot(Permissions::isInApp)
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
            Text(t("Needs setup: %s", (missing.map(Permissions::describe) + lost.map { t("Calendar “%s”", it) }).joinToString()), style = MaterialTheme.typography.titleSmall)
            missing.mapNotNull(::helpFor).forEach { Small(it) }
            if (missing.isNotEmpty()) OutlinedButton({ if (android.isEmpty()) onConnections() else allow(android) }) { Text(if (android.isEmpty()) t("Set Up") else t("Allow")) }
        }
    }
