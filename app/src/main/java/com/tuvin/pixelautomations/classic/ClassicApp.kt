package com.tuvin.pixelautomations.classic

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.tuvin.pixelautomations.editor.AppViewModel
import com.tuvin.pixelautomations.editor.Draft
import com.tuvin.pixelautomations.editor.GALLERY
import com.tuvin.pixelautomations.editor.Kind
import com.tuvin.pixelautomations.editor.RunState
import com.tuvin.pixelautomations.editor.Screen
import com.tuvin.pixelautomations.editor.make
import com.tuvin.pixelautomations.editor.textApp
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.sends
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.LateTaps
import com.tuvin.pixelautomations.ui.numb

/** What these pages leave to the activity. */
class ClassicEvents(
    val onExport: () -> Unit,
    val onImport: () -> Unit,
    /** Asks Android not to hold the app back to save battery. */
    val onUnblock: () -> Unit,
    /** Something was set up that an automation may have been waiting for. */
    val onSetUp: () -> Unit,
)

/** The tab of the new design that has the run log. Here it is a page over the list. */
const val LOG = 2

/**
 * The app in its classic design, with the same automations and the same draft as the new one. [refresh]: changes when permissions
 * may have changed. [heldBack]: Android may delay the triggers to save battery.
 */
@Composable
fun ClassicApp(vm: AppViewModel, refresh: Int, heldBack: Boolean, events: ClassicEvents) = ClassicTheme {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val all = vm.automations.collectAsState().value ?: return@Surface
        val ctx = LocalContext.current
        val needs = remember(all, refresh) { Permissions.missing(ctx, all) }
        // The list of triggers is open, to begin a new automation or to change the one in the editor.
        var picking by rememberSaveable { mutableStateOf(false) }
        // One that waits for a yes, because it would send a message.
        var sending by remember { mutableStateOf<Automation?>(null) }

        fun start(a: Automation) {
            Toast.makeText(ctx, t("Running “%s”…", a.title), Toast.LENGTH_SHORT).show()
            vm.runNow(a)
        }
        /** Runs [a], or stops it if it is running. */
        fun run(a: Automation) {
            LateTaps.ignore() // a second tap would undo what the first one did
            when {
                vm.runs[a.id] == RunState.RUNNING -> vm.stop(a.id)
                vm.finish(a) -> {}
                a.sends(all) -> sending = a
                else -> start(a)
            }
        }
        /** Changes the kind of the trigger. What had been set about one comes back with its kind. */
        fun pick(kind: Kind?) {
            picking = false
            val editing = vm.editing ?: return vm.new(kind?.make(textApp(ctx)))
            val now = editing.draft.trigger
            if (kind == now?.let(Kind::of)) return
            val picked = kind?.let { editing.triggers.fold(it.make(textApp(ctx)), Trigger::with) }
            val on = when {
                picked == null -> true // one without a trigger can't be turned off
                now == null -> editing.base?.takeIf { it.trigger != Trigger.Manual }?.enabled ?: true // as it was before that
                else -> editing.draft.enabled
            }
            editing.edit { copy(trigger = picked, enabled = on) }
        }

        // From the list up to the page in front. Each keeps its place while others are over it, and starts anew when it was closed.
        val open = buildList {
            add("LIST")
            if (vm.tab == LOG) add("LOG")
            if (vm.tab == GALLERY) add("GALLERY")
            vm.screens.forEach { add(if (it == Screen.EDITOR) "$it ${vm.number}" else it.name) }
            if (picking) add("TRIGGERS")
        }
        val pages = rememberSaveableStateHolder()
        var before by remember { mutableStateOf(open) }
        LaunchedEffect(open) {
            (before - open.toSet()).forEach(pages::removeState)
            before = open
        }
        // A second tap that comes too late for the page that went would hit something on the one that came. On a busy phone it follows
        // right after the first frame of that page, so this can't wait its turn.
        DisposableEffect(open) {
            LateTaps.ignore()
            onDispose {}
        }
        Box(Modifier.fillMaxSize().numb()) {
            pages.SaveableStateProvider(open.last()) {
                val screen = vm.screens.lastOrNull()
                when {
                    picking -> {
                        BackHandler { picking = false }
                        TriggerPage(onCancel = { picking = false }, onPick = ::pick)
                    }
                    screen == Screen.EDITOR -> vm.editing?.let { editing ->
                        val others = remember(all, editing) { all.filter { it.id != editing.base?.id } }
                        EditScreen(vm, editing, others, refresh, onTrigger = { picking = true }, onConnections = { vm.open(Screen.CONNECTIONS) }, onRun = ::run)
                    }
                    screen == Screen.SETTINGS -> {
                        BackHandler { vm.close(Screen.SETTINGS) }
                        SettingsScreen(
                            refresh, onBack = { vm.close(Screen.SETTINGS) }, onConnections = { vm.open(Screen.CONNECTIONS) }, onCar = { vm.open(Screen.CAR) },
                            onAlive = { vm.open(Screen.ALIVE) }, events.onUnblock,
                        )
                    }
                    screen == Screen.VOICE -> {
                        BackHandler { vm.close(Screen.VOICE) }
                        VoiceScreen(vm.telling, onBack = { vm.close(Screen.VOICE) })
                    }
                    screen == Screen.CAR -> {
                        BackHandler { vm.close(Screen.CAR) }
                        CarScreen(onBack = { vm.close(Screen.CAR) })
                    }
                    screen == Screen.ALIVE -> {
                        BackHandler { vm.close(Screen.ALIVE) }
                        AliveScreen(refresh, all, vm.log.collectAsState().value.orEmpty(), onBack = { vm.close(Screen.ALIVE) }, events.onUnblock)
                    }
                    screen == Screen.CONNECTIONS -> ConnectionsScreen(vm, refresh, onClose = { events.onSetUp(); vm.close(Screen.CONNECTIONS) })
                    vm.tab == LOG -> {
                        BackHandler { vm.show(0) }
                        LogScreen(vm.log.collectAsState().value, onBack = { vm.show(0) })
                    }
                    vm.tab == GALLERY -> {
                        BackHandler { vm.show(0) }
                        GalleryScreen(onBack = { vm.show(0) }, onPick = { vm.begin(Draft.of(it)) })
                    }
                    else -> ListScreen(vm, all, needs, heldBack && all.any { it.waits }, events, onNew = { picking = true }, onRun = ::run)
                }
            }
        }

        sending?.let { a ->
            Question(
                t("Run “%s”?", a.title), t("It sends a message without asking again."), yes = t("Run"), onYes = { start(a) }, no = t("Cancel"),
                onClose = { sending = null },
            )
        }
        vm.failure?.let { Question(t("“%s” failed", it.name), it.why, yes = t("OK"), onYes = {}, onClose = { vm.failure = null }) }
    }
}

/** This one with everything from [other] that it can have too. */
private fun Trigger.with(other: Trigger): Trigger = when {
    this::class == other::class -> other
    this is Trigger.Arrive && other is Trigger.Leave -> copy(other.place, other.window)
    this is Trigger.Leave && other is Trigger.Arrive -> copy(other.place, other.window)
    this is Trigger.Email && other is Trigger.Message -> copy(senders = other.senders, subjectContains = other.contains)
    this is Trigger.Message && other is Trigger.Email -> copy(senders = other.senders, contains = other.subjectContains)
    else -> this
}
