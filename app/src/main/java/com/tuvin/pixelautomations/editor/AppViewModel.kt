package com.tuvin.pixelautomations.editor

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.tuvin.pixelautomations.App
import com.tuvin.pixelautomations.app
import com.tuvin.pixelautomations.engine.Engine
import com.tuvin.pixelautomations.engine.RunResult
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.AutomationJson
import com.tuvin.pixelautomations.model.RunLogRow
import com.tuvin.pixelautomations.model.Toggle
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.Updates
import com.tuvin.pixelautomations.setup.bare
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.triggers.TimeOfDayTrigger
import com.tuvin.pixelautomations.voice.Telling
import com.tuvin.pixelautomations.voice.Understood
import com.tuvin.pixelautomations.voice.lookAround
import com.tuvin.pixelautomations.ui.Hue
import com.tuvin.pixelautomations.ui.ThemeSettings
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The pages that open over the three tabs. */
enum class Screen { EDITOR, SETTINGS, CONNECTIONS, CAR, TUTORIAL, VOICE, ALIVE }

/** How an automation's run is going or, if it was started here, how it ended. */
enum class RunState { RUNNING, DONE, FAILED }

/** A run that was started here and failed: which one, and why. */
class Failure(val name: String, val why: String)

/**
 * What the app shows and does. Android may end the app behind your back, so the open pages are in [saved], and the draft in
 * the editor is in a file of its own until it is saved or thrown away.
 */
class AppViewModel(application: Application, private val saved: SavedStateHandle = SavedStateHandle()) : AndroidViewModel(application) {
    private val repo = application.app.repo
    private val settings = application.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Null until they are read. An automation that runs another one shows the name that one has now. */
    val automations: StateFlow<List<Automation>?> = flow {
        greet()
        // One without a name is called by its trigger, in the app's language.
        emitAll(combine(repo.automations, snapshotFlow { I18n.locale to Clock.is24Hour }) { all, _ -> all.withCurrentNames() })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val log: StateFlow<List<RunLogRow>?> =
        repo.log.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // ---- Pages ----

    var tab by mutableIntStateOf(saved["tab"] ?: 0)
        private set

    /** The pages over the tabs, the one in front last. */
    var screens by mutableStateOf(saved.get<String>("screens").orEmpty().split(',').mapNotNull { name -> Screen.entries.find { it.name == name } })
        private set

    var editing by mutableStateOf<Editing?>(null)
        private set

    /** Goes up with every editor that opens. Its page keeps its state under this number, also when Android ended the app meanwhile. */
    var number by mutableIntStateOf(saved["number"] ?: 0)
        private set

    /**
     * The address and the token as they are typed in the classic design's Connections, until Done keeps them. They stay together: Android
     * isn't given a secret to keep, so when it ends the app, both are gone.
     */
    var typed by mutableStateOf<Pair<String, String>?>(null)

    /** The automation that was just saved: the lists bring it into view. */
    var fresh by mutableStateOf<Long?>(null)

    fun show(tab: Int) {
        this.tab = tab
        saved["tab"] = tab
    }

    fun open(screen: Screen) {
        if (screen !in screens) go(screens + screen)
    }

    /** Closes [screen], if it is still the one in front: a second tap on Back closes no second page. */
    fun close(screen: Screen) {
        if (screens.lastOrNull() == screen) go(screens - screen)
    }

    private fun go(to: List<Screen>) {
        if (Screen.TUTORIAL in screens - to.toSet()) greeted()
        if (Screen.CONNECTIONS !in to) typed = null
        if (Screen.SETTINGS in screens - to.toSet()) Updates.leave(getApplication())
        screens = to
        saved["screens"] = to.joinToString(",") { it.name }
    }

    // ---- The tutorial ----

    /** Comes by itself once, and only where nothing is there yet. That is known before the empty page would show up. The classic design has none. */
    private suspend fun greet() {
        if (ThemeSettings.classic || settings.getBoolean(GREETED, false)) return
        if (repo.all().isNotEmpty()) greeted() else if (screens.isEmpty()) open(Screen.TUTORIAL)
    }

    private fun greeted() = settings.edit().putBoolean(GREETED, true).apply()

    /** The shortcut that is being made with a hint for each step. */
    var practice by mutableStateOf<Practice?>(null)

    /** Opens the editor with a few steps that need no permission and do no harm, and says there what to do with them. */
    fun practise() {
        val light = getApplication<App>().packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)
        val steps = listOf(
            if (light) Action.Flashlight(Toggle.ON) else Action.Vibrate(), Action.Wait(1), if (light) Action.Flashlight(Toggle.OFF) else Action.Vibrate(),
        )
        val all = automations.value.orEmpty()
        val names = all.map { it.title.bare() }.toSet()
        val name = t("My First Shortcut")
        edit(Kept(Draft(name = if (name in names) nextName(name, names) else name, actions = steps, color = nextColor(all), symbol = "bulb")))
        practice = Practice(steps)
        greeted()
    }

    // ---- A shortcut that is said ----

    /** What was said so far. What becomes of it opens in the editor, and nothing is kept before someone has seen it there. */
    val telling = Telling(saved, viewModelScope, { lookAround(application, repo.all()) }, ::made)

    /** What the draft in the editor was made of, if it was said. */
    var heard by mutableStateOf<Understood?>(null)

    private fun made(it: Understood) {
        if (screens.lastOrNull() != Screen.VOICE) return // they went back meanwhile
        begin(it.draft.copy(color = nextColor(automations.value.orEmpty())))
        heard = it
    }

    // ---- The editor ----

    private val file = AtomicFile(File(application.noBackupFilesDir, "draft.json"))
    private var keeping: Job? = null

    /** A new automation; without a [trigger] it runs when it is tapped. */
    fun new(trigger: Trigger? = null) {
        edit(Kept(Draft(trigger = trigger, color = nextColor(automations.value.orEmpty()))))
        if (trigger != null) editing?.unfold(Editing.TRIGGER, trigger.missing().firstOrNull()?.first)
    }

    private fun nextColor(all: List<Automation>) = Hue.after(all.maxByOrNull { it.id }?.look?.hue).name

    /** One that isn't new to the person who wants it, such as a ready-made one. It opens where something is missing. */
    fun begin(draft: Draft) {
        edit(Kept(draft))
        editing?.show(draft.gaps(automations.value.orEmpty()).firstOrNull() ?: return)
    }

    fun edit(a: Automation) {
        edit(Kept(Draft.of(a), a))
        editing?.strict = a.gaps(automations.value.orEmpty()).isNotEmpty()
    }

    /** One whose steps can't run yet opens where something is missing. False: they lack nothing. The trigger may still be unfinished. */
    fun finish(a: Automation): Boolean {
        val gap = a.gaps(automations.value.orEmpty()).firstOrNull { it.at.isNotEmpty() } ?: return false
        edit(a)
        editing?.show(gap)
        return true
    }

    /** [again]: it was open when Android ended the app. */
    private fun edit(kept: Kept, again: Boolean = false) {
        if (!again) saved["number"] = ++number
        if (ends[kept.draft.id] == RunState.FAILED) ends.remove(kept.draft.id)
        practice = null
        heard = null
        editing = Editing(kept.base, kept.draft, kept.ids, onChange = ::keep)
        open(Screen.EDITOR)
        keep()
    }

    private fun keep() {
        practice?.let { if (editing?.draft?.actions != it.steps) it.changed = true }
        keeping?.cancel()
        keeping = viewModelScope.launch {
            delay(400)
            withContext(Dispatchers.IO) { write() }
        }
    }

    /** Puts what was typed last on the phone now: the app is about to leave the screen. */
    fun keepNow() {
        if (keeping?.isActive == true) {
            keeping?.cancel()
            write()
        }
    }

    private fun write() = synchronized(file) {
        val kept = editing?.kept ?: return@synchronized
        var out: FileOutputStream? = null
        try {
            out = file.startWrite()
            out.write(AutomationJson.json.encodeToString(Kept.serializer(), kept).toByteArray())
            file.finishWrite(out)
        } catch (_: Exception) {
            file.failWrite(out) // the draft stays in the editor, only not on the phone
        }
    }

    fun saveDraft() {
        val a = editing?.draft?.build() ?: return
        val base = editing?.base
        val lesson = practice
        if (Screen.VOICE in screens) telling.done()
        if (tab == GALLERY) show(if (a.trigger == Trigger.Manual) 0 else 1) // where it is from now on
        close(screens.takeWhile { it != Screen.EDITOR && it != Screen.VOICE }) {
            // It may have turned itself off since it was opened, and stays so, unless its switch was used here.
            val kept = base != null && a.enabled == base.enabled && a.trigger != Trigger.Manual && repo.change(a.id) { a.copy(enabled = it.enabled) }
            val id = if (kept) a.id else repo.save(a)
            if (a.id == 0L) numbered(id)
            lesson?.id = id
            fresh = id
            Engine.sync(getApplication())
        }
    }

    /** What was never saved can't be stopped any more once its page is gone. */
    fun discardDraft() {
        if (editing?.base == null) stop(0)
        practice = null
        close(screens.takeWhile { it != Screen.EDITOR }) {}
    }

    private fun close(below: List<Screen>, finish: suspend () -> Unit) {
        val writing = keeping
        editing = null
        go(if (Screen.TUTORIAL in below) emptyList() else below) // what was learned there is done now
        viewModelScope.launch {
            writing?.cancelAndJoin()
            finish()
            withContext(Dispatchers.IO) { file.delete() }
        }
    }

    // ---- The saved automations ----

    /** Keeps what was changed in the lists. One that is turned on but still lacks something opens instead and shows what. */
    fun save(a: Automation) {
        val all = automations.value.orEmpty()
        val before = all.firstOrNull { it.id == a.id }
        val gap = if (a.enabled && before?.enabled == false) a.gaps(all).firstOrNull() else null
        if (gap != null) {
            edit(Kept(Draft.of(a), before))
            editing?.show(gap)
            return
        }
        viewModelScope.launch {
            repo.save(a)
            Engine.sync(getApplication())
        }
    }

    /** Copies start switched off, or both would run. One without a name goes on being called by what is in it. */
    fun duplicate(list: List<Automation>) = viewModelScope.launch {
        val names = automations.value.orEmpty().map { it.title.bare() }.toMutableSet()
        list.forEach { a ->
            val name = if (a.name.isBlank()) "" else nextName(a.title.bare(), names).also { names += it }
            fresh = repo.save(a.copy(id = 0, name = name, enabled = a.trigger == Trigger.Manual, color = a.look.hue.name))
        }
        Engine.sync(getApplication())
    }

    /** Those that were just deleted, for as long as that can be undone. */
    var deleted by mutableStateOf(emptyList<Automation>())

    fun delete(list: List<Automation>) = viewModelScope.launch {
        list.forEach {
            stop(it.id)
            TimeOfDayTrigger.cancel(getApplication(), it.id)
            repo.delete(it.id)
        }
        Engine.sync(getApplication())
        if (list.any { it.id == practice?.id }) practice = null
        deleted = (deleted + list).distinctBy { it.id } // those from a moment ago can still come back too
    }

    fun undoDelete() {
        val list = deleted
        deleted = emptyList()
        viewModelScope.launch {
            list.forEach { repo.restore(it) }
            Engine.sync(getApplication())
        }
    }

    // ---- Running ----

    /** How those ended that were started here. A failure stays until its automation is run or opened again. */
    private val ends = mutableStateMapOf<Long, RunState>()

    /** By the automation's id; a draft that was never saved has the id 0. */
    val runs: Map<Long, RunState> get() = ends + Engine.runs.associateWith { RunState.RUNNING }
    var failure by mutableStateOf<Failure?>(null)

    // Whatever runs it again, how it ended before is old then.
    init {
        Engine.begins = { ends -= it }
    }

    /** iOS ▶: run an automation's actions now, whatever its trigger. Works for unsaved drafts too. */
    fun runNow(a: Automation) {
        if (a.id in Engine.runs) return
        val app = getApplication<App>()
        val lesson = practice
        val last = lesson?.id == a.id
        var result: RunResult? = null
        fun done(id: Long) {
            if (last && practice === lesson) practice = null else lesson?.ran = true
            val why = result?.failure
            if (why != null) {
                ends[id] = RunState.FAILED
                if (app.inFront) failure = Failure(a.title, why)
            } else if (result?.waits != true) { // it isn't done while it waits for a choice, and the notification says so
                ends[id] = RunState.DONE
                viewModelScope.launch {
                    delay(1_500)
                    if (ends[id] == RunState.DONE) ends.remove(id)
                }
            }
        }
        Engine.launchRun(app, a.id, ::done) {
            result = Engine.run(app, a, "Run Now", notify = false, tapped = true, seen = { app.inFront && viewModelScope.isActive })
        }
    }

    /** The draft is saved as number [id], and so its run goes on under that. */
    private fun numbered(id: Long) {
        Engine.saved(id)
        ends.remove(0)?.takeIf { it != RunState.DONE }?.let { ends[id] = it }
    }

    /** Ends what is going on of it, whatever started it. */
    fun stop(id: Long) {
        Engine.stop(getApplication(), id)
        ends.remove(id)
    }

    // ---- Files ----

    /** Automations as one JSON file (Connections' passwords and tokens are stored separately, so not included). */
    suspend fun exportJson(): String = AutomationJson.encodeAll(repo.all())

    /**
     * Adds the automations in [json] as new ones, which run each other as the old ones did. Returns how many were imported.
     */
    suspend fun importJson(json: String): Int {
        val here = repo.all()
        val incoming = AutomationJson.decodeAll(json).map { it to repo.save(it.copy(id = 0)) }
        // One that was shared before it was ever saved has the number 0, which in a step says that nothing is chosen yet.
        val ids = incoming.associate { (old, id) -> old.id to id } - 0L
        incoming.forEach { (old, id) -> repo.save(old.copy(id = id, actions = ImportRemap.remap(old.actions, ids, here))) }
        Engine.sync(getApplication())
        return incoming.size
    }

    /** Re-arm alarms and the service whenever the app opens. */
    fun refresh() = Engine.sync(getApplication())

    // The draft that was open when Android ended the app. Last in here, because it needs everything above.
    init {
        val kept = runCatching { AutomationJson.json.decodeFromString(Kept.serializer(), file.readFully().decodeToString()) }.getOrNull()
        if (kept != null && (kept.changed || Screen.EDITOR in screens)) edit(kept, again = true) else go(screens - Screen.EDITOR)
    }
}

private const val GREETED = "greeted"

/** “Morning” becomes “Morning 2”, and that “Morning 3”: the first that isn't among [taken]. “Route 66” is a copy only if there is a “Route”. */
fun nextName(name: String, taken: Set<String>): String {
    val base = name.replace(Regex(" \\d{1,3}$"), "").takeIf { it in taken } ?: name
    return generateSequence(2) { it + 1 }.map { "$base $it" }.first { it !in taken }
}

/**
 * Points “Run Shortcut” at the imported copies' new numbers, including inside If and menus. One that isn't in the file is
 * looked for among those [here]. Its number may belong to any other there, so the name has to be the same too: the one it has
 * now, or that of the day when it was saved, for a file from then.
 */
object ImportRemap {
    fun remap(actions: List<Action>, ids: Map<Long, Long>, here: List<Automation> = emptyList()): List<Action> {
        val now = here.currentNames()
        val then = here.associate { it.id to it.title.bare() }
        return actions.eachStep { a ->
            if (a !is Action.RunAutomation) return@eachStep a
            val same = a.automationId.takeIf { a.name.bare() in listOf(now[it], then[it]) }
            a.copy(automationId = ids[a.automationId] ?: same ?: 0)
        }
    }
}
