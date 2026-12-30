package com.tuvin.pixelautomations.classic

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.editor.AppViewModel
import com.tuvin.pixelautomations.editor.GALLERY
import com.tuvin.pixelautomations.editor.Kind
import com.tuvin.pixelautomations.editor.RunState
import com.tuvin.pixelautomations.editor.Screen
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.label
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.setup.apart
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.Capped
import com.tuvin.pixelautomations.ui.LateTaps
import com.tuvin.pixelautomations.ui.justOpened
import com.tuvin.pixelautomations.voice.Voice
import kotlinx.coroutines.launch

/**
 * The first page. [needs]: the permissions that each automation still lacks, by its id. [heldBack]: Android may delay the triggers to save
 * battery. [onRun] runs one, or stops it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListScreen(
    vm: AppViewModel, all: List<Automation>, needs: Map<Long, List<String>>, heldBack: Boolean, events: ClassicEvents, onNew: () -> Unit, onRun: (Automation) -> Unit,
) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val messages = remember { SnackbarHostState() }
    LaunchedEffect(vm.fresh, all) {
        val at = all.indexOfFirst { it.id == vm.fresh }
        if (at < 0) return@LaunchedEffect
        val row = if (heldBack) at + 1 else at
        // By itself: a finger may stop it, and then that is that.
        if (list.layoutInfo.visibleItemsInfo.none { it.index == row }) scope.launch { list.animateScrollToItem(row) }
        vm.fresh = null
    }
    LaunchedEffect(vm.deleted) {
        val gone = vm.deleted
        if (gone.isEmpty()) return@LaunchedEffect
        val text = gone.singleOrNull()?.let { t("Deleted “%s”", it.title) } ?: t("Deleted %d shortcuts", gone.size)
        if (messages.showSnackbar(text, t("Undo"), duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) {
            LateTaps.ignore() // there is a row below, with its switch
            vm.undoDelete()
        } else vm.deleted = emptyList()
    }

    Scaffold(
        Modifier.nestedScroll(scroll.nestedScrollConnection).semantics { paneTitle = "Cuelet" },
        topBar = {
            var menu by remember { mutableStateOf(false) }
            fun close() { LateTaps.ignore(); menu = false }
            val just = key(menu) { justOpened(500) } // the second of two quick taps comes down beside it, which would close it
            Capped {
                LargeTopAppBar(
                    { Text("Cuelet", Modifier.semantics { heading() }) },
                    actions = {
                        if (Voice.on) IconButton({ vm.open(Screen.VOICE) }) { Icon(Icons.Filled.Mic, t("New Shortcut by Voice")) }
                        IconButton({ vm.open(Screen.SETTINGS) }) { Icon(Icons.Filled.Settings, t("Settings")) }
                        IconButton({ vm.show(LOG) }) { Icon(Icons.Filled.History, t("Run Log")) }
                        IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, t("More")) }
                        DropdownMenu(menu, { if (!just(SystemClock.uptimeMillis())) close() }) {
                            DropdownMenuItem({ Text(t("Gallery")) }, { close(); vm.show(GALLERY) })
                            DropdownMenuItem({ Text(t("Export to a file…")) }, { close(); events.onExport() })
                            DropdownMenuItem({ Text(t("Import from a file…")) }, { close(); events.onImport() })
                        }
                    },
                    windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top), scrollBehavior = scroll,
                )
            }
        },
        bottomBar = { MessageBar(messages) },
        floatingActionButton = {
            // A screen reader hears the symbol's name, not the text next to it.
            ExtendedFloatingActionButton(
                { Text(t("New Automation")) }, { Icon(Icons.Filled.Add, t("New Automation")) }, onNew,
                containerColor = MaterialTheme.colorScheme.tertiary, contentColor = MaterialTheme.colorScheme.onTertiary,
            )
        },
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding), list, PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (heldBack) item { BatteryCard(events.onUnblock) }
            if (all.isEmpty()) item { EmptyList { vm.show(GALLERY) } }
            items(all, key = { it.id }) { a -> AutomationCard(a, needs[a.id].orEmpty(), vm, onRun) }
        }
    }
}

/** Android may keep the triggers waiting to save battery. This asks to be left out of that. */
@Composable
private fun BatteryCard(onAllow: () -> Unit) = Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.tertiaryContainer)) {
    Beside(
        300.dp, Modifier.padding(16.dp),
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Bolt, null)
                Column(Modifier.padding(horizontal = 12.dp)) {
                    Text(t("Let automations run in the background"), style = MaterialTheme.typography.titleSmall)
                    Small(t("Android may delay triggers while battery optimisation is on for this app."))
                }
            }
        },
    ) { OutlinedButton(onAllow) { Text(t("Allow")) } }
}

/** An automation with its switch, or one without a trigger with a button to run it. */
@Composable
private fun AutomationCard(a: Automation, missing: List<String>, vm: AppViewModel, onRun: (Automation) -> Unit) = Card(
    { vm.edit(a) }, Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer),
) {
    val colors = MaterialTheme.colorScheme
    val byHand = a.trigger == Trigger.Manual
    Beside(
        220.dp, Modifier.padding(14.dp),
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tile(symbolOf(a.trigger), colorOf(Kind.of(a.trigger)), 44.dp)
                Column(Modifier.padding(horizontal = 14.dp)) {
                    Text(
                        apart(a.title), color = if (a.enabled || byHand) colors.onSurface else colors.onSurfaceVariant, fontWeight = FontWeight.SemiBold,
                        overflow = TextOverflow.Ellipsis, maxLines = 2, style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        a.actions.joinToString { it.label() }.ifEmpty { t("No actions") }, color = colors.onSurfaceVariant,
                        overflow = TextOverflow.Ellipsis, maxLines = 1, style = MaterialTheme.typography.bodyMedium,
                    )
                    if (missing.isNotEmpty()) Row(
                        Modifier.padding(top = 6.dp).background(colors.errorContainer, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.ErrorOutline, null, Modifier.size(14.dp), tint = colors.error)
                        Text(
                            t("Needs setup: %s", missing.joinToString { Permissions.describe(it) }), Modifier.padding(start = 4.dp),
                            color = colors.onErrorContainer, style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        },
    ) {
        if (byHand) IconButton({ onRun(a) }) {
            if (vm.runs[a.id] == RunState.RUNNING) Icon(Icons.Filled.Stop, t("Stop %s", a.title)) else Icon(Icons.Filled.PlayArrow, t("Run “%s”", a.title))
        } else Switch(a.enabled, { vm.save(a.copy(enabled = it)) }, Modifier.semantics { contentDescription = a.title })
    }
}

@Composable
private fun EmptyList(onGallery: () -> Unit) = Column(Modifier.fillMaxWidth().padding(top = 72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Tile(Icons.Filled.Bolt, MaterialTheme.colorScheme.primaryContainer, 84.dp, MaterialTheme.colorScheme.primary)
    Text(
        t("No Automations"), Modifier.padding(top = 20.dp), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge,
    )
    Text(
        t("Have your phone react to changes in conditions."), Modifier.padding(start = 32.dp, end = 32.dp, top = 8.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
    )
    TextButton(onGallery, Modifier.padding(top = 8.dp)) { Text(t("Gallery")) }
}
