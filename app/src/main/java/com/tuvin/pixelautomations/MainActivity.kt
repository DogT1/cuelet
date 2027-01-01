package com.tuvin.pixelautomations

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.ViewTreeObserver
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.lifecycleScope
import com.tuvin.pixelautomations.car.CarPage
import com.tuvin.pixelautomations.classic.ClassicApp
import com.tuvin.pixelautomations.classic.ClassicEvents
import com.tuvin.pixelautomations.editor.AlivePage
import com.tuvin.pixelautomations.editor.AppViewModel
import com.tuvin.pixelautomations.editor.ConnectionsPage
import com.tuvin.pixelautomations.editor.DeleteQuestion
import com.tuvin.pixelautomations.editor.Draft
import com.tuvin.pixelautomations.editor.EditScreen
import com.tuvin.pixelautomations.editor.Editing
import com.tuvin.pixelautomations.editor.EditorEvents
import com.tuvin.pixelautomations.editor.GALLERY
import com.tuvin.pixelautomations.editor.Home
import com.tuvin.pixelautomations.editor.HomeEvents
import com.tuvin.pixelautomations.editor.HomeState
import com.tuvin.pixelautomations.editor.RunState
import com.tuvin.pixelautomations.editor.Screen
import com.tuvin.pixelautomations.editor.SettingsPage
import com.tuvin.pixelautomations.editor.TutorialPage
import com.tuvin.pixelautomations.editor.gaps
import com.tuvin.pixelautomations.editor.needs
import com.tuvin.pixelautomations.editor.openSettings
import com.tuvin.pixelautomations.editor.runners
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.sends
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.setup.Updates
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.Alert
import com.tuvin.pixelautomations.ui.Answer
import com.tuvin.pixelautomations.ui.BarsInTheme
import com.tuvin.pixelautomations.ui.CueletTheme
import com.tuvin.pixelautomations.ui.LateTaps
import com.tuvin.pixelautomations.ui.ThemeSettings
import com.tuvin.pixelautomations.ui.numb
import com.tuvin.pixelautomations.voice.VoicePage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The page in front: one of the [screen]s, or the tabs. [depth]: how many pages are below it. The editor's page has its
 * [editing] with it, so that it still shows that one while it goes away.
 */
private data class Front(val depth: Int, val screen: Screen?, val editing: Editing?, val number: Int) {
    /** Different for every page that can be seen at the same time as another, and the same again after Android ended the app. */
    val key get() = if (editing == null) screen?.name ?: "TABS" else "${Screen.EDITOR} $number"
}

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    /** Android may delay the triggers to save battery. */
    private var heldBack by mutableStateOf(false)

    /** Goes up whenever the app comes back to the front: permissions may have changed meanwhile. */
    private var refresh by mutableIntStateOf(0)

    /** Export: the user picks where to save; passwords and tokens (Connections) are never included. */
    private val exportFile = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@registerForActivityResult
        lifecycleScope.launch {
            val done = runCatching {
                val json = vm.exportJson()
                withContext(Dispatchers.IO) { contentResolver.openOutputStream(uri)!!.use { it.write(json.toByteArray()) } }
            }
            val count = vm.automations.value.orEmpty().size
            toast(done.fold({ if (count == 1) t("Exported 1 shortcut") else t("Exported %d shortcuts", count) }, { t("Export failed: %s", it.message) }))
        }
    }

    private val importFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@registerForActivityResult
        lifecycleScope.launch {
            val done = runCatching {
                val json = withContext(Dispatchers.IO) { contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }
                vm.importJson(json)
            }
            toast(done.fold({ if (it == 1) t("Imported 1 shortcut") else t("Imported %d shortcuts", it) }, { t("Import failed: not a Cuelet file, or one from a newer version (%s)", it.message) }))
        }
    }

    private fun exportAll() = exportFile.launch("Cuelet.json")
    private fun importSome() = importFile.launch(arrayOf("application/json", "text/plain", "*/*"))

    /** The automation that was run, stopped or opened by a tap last, and when. */
    private var tapped = 0L to 0L

    /** Whether this is the second of two quick taps on [a]. It would run it twice, or stop at once what the first one started. */
    private fun again(a: Automation): Boolean {
        val now = SystemClock.uptimeMillis()
        val again = tapped.first == a.id && now - tapped.second < 500 // from one release to the next
        if (!again) tapped = a.id to now
        return again
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    /** Every page of another app or of Android's settings opens through here, and a second quick tap would open it twice. */
    @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        LateTaps.ignore()
        super.startActivityForResult(intent, requestCode, options)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(ThemeSettings.style)
        super.onCreate(savedInstanceState)
        waitForTheList()
        setContent {
            BarsInTheme()
            val style = ThemeSettings.style
            LaunchedEffect(style) {
                setTheme(style)
                splashScreen.setSplashScreenTheme(style) // from the next start on
            }
            LaunchedEffect(Updates.question) { Updates.ask(this@MainActivity) }
            // Right-to-left in Hebrew, left-to-right in English, whatever the phone's own language is.
            CompositionLocalProvider(LocalLayoutDirection provides if (I18n.hebrew) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                if (ThemeSettings.classic) {
                    ClassicApp(
                        vm, refresh, heldBack,
                        remember {
                            ClassicEvents(onExport = ::exportAll, onImport = ::importSome, onUnblock = ::askBatteryExemption, onSetUp = { refresh++ })
                        },
                    )
                } else CueletTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Pages() } }
            }
        }
    }

    /** Android's start screen stays until the shortcuts are read, or an empty page would flash up first. */
    private fun waitForTheList() {
        val root = findViewById<View>(android.R.id.content)
        val latest = SystemClock.uptimeMillis() + 1_500
        root.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (vm.automations.value == null && SystemClock.uptimeMillis() < latest) return false
                root.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        })
    }

    @Composable
    private fun Pages() {
        val all by vm.automations.collectAsState()
        if (all == null) return // they would fade in instead of being there
        val log by vm.log.collectAsState()
        val needs = needs(all.orEmpty(), refresh)
        // Two that wait for a yes: one to run, which would send a message, and one to delete, which others still run.
        var sending by remember { mutableStateOf<Automation?>(null) }
        var deleting by remember { mutableStateOf<Automation?>(null) }
        fun run(a: Automation) {
            if (again(a) || vm.runs[a.id] == RunState.RUNNING || vm.finish(a)) return
            if (a.sends(all.orEmpty())) sending = a else vm.runNow(a)
        }

        val front = Front(vm.screens.size, vm.screens.lastOrNull(), vm.editing.takeIf { vm.screens.lastOrNull() == Screen.EDITOR }, vm.number)
        val first = remember { front.depth }
        val pages = rememberSaveableStateHolder()
        // A page that was closed starts at its top the next time.
        LaunchedEffect(vm.screens) { Screen.entries.filter { it !in vm.screens }.forEach { pages.removeState(if (it == Screen.EDITOR) "$it ${vm.number}" else it.name) } }
        val moves = updateTransition(front, "pages")
        // A second tap that comes too late for the page that goes would hit something on the one that comes. That one is there
        // at once if animations are switched off, or if the design has just been changed: on a busy phone the tap follows right after
        // the first frame, so this can't wait its turn.
        DisposableEffect(front.key) {
            LateTaps.ignore()
            onDispose {}
        }
        Box(Modifier.fillMaxSize().numb { moves.isRunning }) {
            moves.AnimatedContent(Modifier.fillMaxSize(), transitionSpec = { motion(first) }, contentKey = { it.key }) { page ->
                pages.SaveableStateProvider(page.key) {
                    when (page.screen) {
                        null -> Home(
                            HomeState(
                                vm.tab, all, log, vm.runs, needs, heldBack = heldBack && all.orEmpty().any { it.waits }, deleted = vm.deleted, fresh = vm.fresh,
                                practice = vm.practice?.takeIf { it.id != null },
                            ),
                            remember {
                                HomeEvents(
                                    onTab = vm::show, onSettings = { vm.open(Screen.SETTINGS) }, onUnblock = ::askBatteryExemption,
                                    onAlive = { vm.open(Screen.ALIVE) }, onNew = vm::new,
                                    onEdit = { if (!again(it)) vm.edit(it) }, onRun = ::run, onStop = { if (!again(it)) vm.stop(it.id) }, onSave = { vm.save(it) },
                                    onDuplicate = { vm.duplicate(it) }, onShare = ::share,
                                    onDelete = { vm.delete(it) }, onUndoDelete = vm::undoDelete, onUndoGone = { vm.deleted = emptyList() },
                                    onFreshShown = { vm.fresh = null }, onHintClosed = { vm.practice = null }, onVoice = { vm.open(Screen.VOICE) },
                                    onIdea = { vm.begin(Draft.of(it)) },
                                )
                            },
                        )
                        Screen.EDITOR -> page.editing?.let { editing ->
                            val others = remember(all, editing) { all.orEmpty().filter { it.id != editing.base?.id } }
                            EditScreen(
                                editing, others, refresh, vm.runs[editing.draft.id],
                                EditorEvents(
                                    onSave = vm::saveDraft, onDiscard = vm::discardDraft, onConnections = { vm.open(Screen.CONNECTIONS) },
                                    onDelete = {
                                        val a = editing.base ?: return@EditorEvents
                                        if (runners(listOf(a), all.orEmpty()).isEmpty()) deleteFromEditor(a) else deleting = a
                                    },
                                    onShare = { share(listOf(editing.draft.build())) },
                                    onDuplicate = { vm.duplicate(listOf(editing.draft.build())); toast(t("The copy is in All Shortcuts.")) },
                                    onRun = { run(editing.draft.build()) }, onStop = { if (!again(editing.draft.build())) vm.stop(editing.draft.id) },
                                    onHintClosed = { vm.practice = null; vm.heard = null },
                                ),
                                vm.practice?.takeIf { it.id == null }, vm.heard, idea = vm.tab == GALLERY && editing.base == null,
                            )
                        }
                        Screen.SETTINGS -> {
                            BackHandler { vm.close(Screen.SETTINGS) }
                            SettingsPage(
                                refresh, onBack = { vm.close(Screen.SETTINGS) }, onTutorial = { vm.open(Screen.TUTORIAL) },
                                onConnections = { vm.open(Screen.CONNECTIONS) }, onCar = { vm.open(Screen.CAR) },
                                onExport = ::exportAll, onImport = ::importSome, onAlive = { vm.open(Screen.ALIVE) }, onUnblock = ::askBatteryExemption,
                            )
                        }
                        Screen.CONNECTIONS -> {
                            // What was typed there may be what an automation was waiting for.
                            fun leave() { refresh++; vm.close(Screen.CONNECTIONS) }
                            BackHandler { leave() }
                            ConnectionsPage(refresh, from = if (Screen.EDITOR in vm.screens) t("Back") else t("Settings"), onBack = ::leave)
                        }
                        Screen.CAR -> {
                            BackHandler { vm.close(Screen.CAR) }
                            CarPage(onBack = { vm.close(Screen.CAR) })
                        }
                        Screen.ALIVE -> {
                            BackHandler { vm.close(Screen.ALIVE) }
                            AlivePage(
                                refresh, all.orEmpty(), log.orEmpty(), from = if (Screen.SETTINGS in vm.screens) t("Settings") else t("Automation"),
                                onBack = { vm.close(Screen.ALIVE) }, onUnblock = ::askBatteryExemption,
                            )
                        }
                        Screen.VOICE -> {
                            BackHandler { vm.close(Screen.VOICE) }
                            VoicePage(vm.telling, onBack = { vm.close(Screen.VOICE) })
                        }
                        Screen.TUTORIAL -> TutorialPage(first = all.orEmpty().isEmpty(), onClose = { vm.close(Screen.TUTORIAL) }, onPractise = vm::practise)
                    }
                }
            }
        }

        sending?.let { a ->
            Alert(
                t("Run “%s”?", a.title), t("It sends a message without asking again."), onClose = { sending = null },
                answers = listOf(Answer(t("Cancel")) { sending = null }, Answer(t("Run"), strong = true) { sending = null; vm.runNow(a) }),
            )
        }
        deleting?.let { a -> DeleteQuestion(listOf(a), all.orEmpty(), onClose = { deleting = null }) { deleteFromEditor(a) } }
        vm.failure?.let { failure ->
            val close = { vm.failure = null }
            Alert(t("“%s” failed", failure.name), failure.why, close, listOf(Answer(t("OK"), strong = true, onClick = close)))
        }
    }

    /** Undo brings it back with the changes that were just made, unless something is still missing in them. */
    private fun deleteFromEditor(a: Automation) {
        val others = vm.automations.value.orEmpty().filter { it.id != a.id }
        val last = vm.editing?.draft?.takeIf { it.gaps(others).isEmpty() }?.build()
        vm.discardDraft()
        vm.delete(listOf(last ?: a))
    }

    override fun onStart() {
        super.onStart()
        app.inFront = true
    }

    override fun onResume() {
        super.onResume()
        Clock.load(this)
        heldBack = !getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        refresh++
        vm.refresh()
    }

    override fun onStop() {
        app.inFront = false
        vm.keepNow()
        super.onStop()
    }

    @SuppressLint("BatteryLife") // personal sideloaded app; the user asked for reliable background triggers
    private fun askBatteryExemption() {
        // Some makers left this question out of their Android. Cuelet's own page there has the same setting.
        runCatching { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
            .onFailure { openSettings(this, Permissions.BATTERY) }
    }
}

/** As on the iPhone: the editor and the tutorial come up from below, the other pages come from the side and push the one before away. */
private fun AnimatedContentTransitionScope<Front>.motion(first: Int): ContentTransform {
    val deeper = targetState.depth > initialState.depth
    val above = if (deeper) targetState else initialState
    val rises = above.screen == Screen.EDITOR || above.screen == Screen.TUTORIAL
    val slide = tween<IntOffset>(420, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f))
    fun aside(way: Int) = way * 3 / 10
    val (enter, exit) = when {
        rises && deeper -> slideIntoContainer(SlideDirection.Up, slide) to ExitTransition.KeepUntilTransitionsFinished
        rises -> EnterTransition.None to slideOutOfContainer(SlideDirection.Down, slide)
        deeper -> slideIntoContainer(SlideDirection.Start, slide) to slideOutOfContainer(SlideDirection.Start, slide, ::aside)
        else -> slideIntoContainer(SlideDirection.End, slide, ::aside) to slideOutOfContainer(SlideDirection.End, slide)
    }
    return ContentTransform(enter, exit, targetContentZIndex = (targetState.depth - first).toFloat(), sizeTransform = null)
}
