package com.tuvin.pixelautomations.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.RemoveCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.model.RunLogRow
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.apart
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.CardRow
import com.tuvin.pixelautomations.ui.GroupTitle
import com.tuvin.pixelautomations.ui.Page
import com.tuvin.pixelautomations.ui.reachable
import com.tuvin.pixelautomations.ui.signals
import com.tuvin.pixelautomations.ui.withText
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** How a run ended, as far as its line in the log says. */
enum class Outcome { RAN, FAILED, ASKED, SKIPPED }

/** A result is stored in the language the app had then, so its first words are looked up in all of them. */
fun outcomeOf(result: String): Outcome {
    fun says(vararg texts: String) = texts.any { text -> I18n.startsOf(text).any(result::startsWith) }
    return when {
        says("Failed: %s", "Not put back: %s") -> Outcome.FAILED
        says("Asked to run", "Waiting for a choice in “%s”") -> Outcome.ASKED
        says(
            "Skipped: not at %s", "Stopped after 1 action", "Stopped after %d actions", "Not run: it already started %d times within a minute",
            "Not run: what started it was forgotten, because Android closed Cuelet meanwhile", "Left as it is, because it was changed meanwhile: %s",
            "Left as it is, because the sound plays on another device now: %s", "Not put back without Shizuku: %s",
        ) -> Outcome.SKIPPED
        else -> Outcome.RAN
    }
}

internal fun RunLogRow.time(): ZonedDateTime = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())

/** “Today”, “Yesterday”, or the date. */
fun dayTitle(day: LocalDate, today: LocalDate): String = when (day) {
    today -> t("Today")
    today.minusDays(1) -> t("Yesterday")
    else -> day.format(DateTimeFormatter.ofPattern(t(if (day.year == today.year) "EEEE, d MMMM" else "d MMMM yyyy"), I18n.locale))
}

/** What ran, day by day, the latest first. [rows]: null until they are read. */
@Composable
fun LogPage(rows: List<RunLogRow>?, today: LocalDate) = Page(t("Run Log"), overTabs = true) {
    if (rows != null && rows.isEmpty()) {
        item("empty") { Empty(Icons.AutoMirrored.Rounded.Assignment, t("Nothing has run yet"), t("When an automation runs, you'll see it here.")) }
    }
    rows.orEmpty().groupBy { it.time().toLocalDate() }.forEach { (day, runs) ->
        item("day $day") { GroupTitle(dayTitle(day, today)) }
        itemsIndexed(runs, { _, run -> run.id }) { i, run ->
            CardRow(i == 0, i == runs.lastIndex, Modifier.animateItem(), inset = 52.dp) { LogRow(run) }
        }
    }
}

@Composable
internal fun LogRow(run: RunLogRow) = Row(
    Modifier.fillMaxWidth().reachable().semantics(mergeDescendants = true) {}.padding(start = 16.dp, end = 16.dp, top = 11.dp, bottom = 11.dp), Arrangement.spacedBy(12.dp),
) {
    val colors = MaterialTheme.colorScheme
    val outcome = remember(run.result) { outcomeOf(run.result) }
    val (icon, color) = look(outcome)
    Icon(icon, null, Modifier.size(24.dp.withText()), tint = color)
    Column(Modifier.weight(1f)) {
        val name = @Composable { at: Modifier -> Text(apart(run.name), at, style = MaterialTheme.typography.titleMedium) }
        val time = @Composable { at: Modifier ->
            val then = run.time()
            Text(Clock.text(then.hour, then.minute), at, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        if (LocalDensity.current.fontScale > 1.4f) {
            name(Modifier)
            time(Modifier)
        } else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            name(Modifier.weight(1f).alignByBaseline())
            time(Modifier.alignByBaseline())
        }
        Text(run.result, style = MaterialTheme.typography.bodyMedium, color = if (outcome == Outcome.FAILED) colors.error else colors.onSurface)
        // Someone who tapped it doesn't need to read why it ran.
        if (run.trigger !in I18n.inAllLanguages("Run Now")) Text(run.trigger, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun look(outcome: Outcome): Pair<ImageVector, Color> = when (outcome) {
    Outcome.RAN -> Icons.Rounded.CheckCircle to MaterialTheme.signals.good
    Outcome.FAILED -> Icons.Rounded.Error to MaterialTheme.colorScheme.error
    Outcome.ASKED -> Icons.Rounded.NotificationsActive to MaterialTheme.colorScheme.tertiary
    Outcome.SKIPPED -> Icons.Rounded.RemoveCircle to MaterialTheme.colorScheme.onSurfaceVariant
}
