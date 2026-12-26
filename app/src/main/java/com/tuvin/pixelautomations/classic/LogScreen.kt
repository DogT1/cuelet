package com.tuvin.pixelautomations.classic

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.RemoveCircle
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.editor.Outcome
import com.tuvin.pixelautomations.editor.outcomeOf
import com.tuvin.pixelautomations.model.RunLogRow
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.apart
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.reachable
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** What ran, the latest first. [rows]: null until they are read. */
@Composable
fun LogScreen(rows: List<RunLogRow>?, onBack: () -> Unit) = BarPage(t("Run Log"), start = { TextButton(onBack) { Text(t("Back")) } }) { padding ->
    if (rows != null && rows.isEmpty()) EmptyLog(Modifier.padding(padding))
    LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(rows.orEmpty(), key = { it.id }) { LogCard(it) }
    }
}

@Composable
private fun LogCard(run: RunLogRow) = Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer)) {
    val (icon, color) = when (outcomeOf(run.result)) {
        Outcome.RAN -> Icons.Filled.CheckCircle to Tint.Green
        Outcome.FAILED -> Icons.Filled.ErrorOutline to Tint.Red
        Outcome.ASKED -> Icons.Filled.HourglassEmpty to Tint.Amber
        Outcome.SKIPPED -> Icons.Filled.RemoveCircle to Tint.Slate
    }
    Row(Modifier.fillMaxWidth().reachable().semantics(mergeDescendants = true) {}.padding(14.dp)) {
        Tile(icon, color, 36.dp)
        Column(Modifier.padding(start = 12.dp), Arrangement.spacedBy(2.dp)) {
            val time = DateTimeFormatter.ofPattern(if (Clock.is24Hour) "EEE d MMM, HH:mm:ss" else "EEE d MMM, h:mm:ss a", I18n.locale)
            val trigger = if (run.trigger in I18n.inAllLanguages("Run Now")) t("Run Now") else run.trigger
            Text(apart(run.name), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
            Small("${apart(time.format(Instant.ofEpochMilli(run.at).atZone(ZoneId.systemDefault())))} · ${apart(trigger)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(run.result, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun EmptyLog(modifier: Modifier) = Column(modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
    Tile(Icons.Filled.History, MaterialTheme.colorScheme.surfaceContainerHigh, 72.dp, MaterialTheme.colorScheme.primary)
    Text(t("Nothing has run yet"), Modifier.padding(top = 16.dp), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
    Text(
        t("When an automation runs, you'll see it here."), Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
    )
}
