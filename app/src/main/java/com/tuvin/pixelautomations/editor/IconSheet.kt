package com.tuvin.pixelautomations.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.ActionRow
import com.tuvin.pixelautomations.ui.Emblem
import com.tuvin.pixelautomations.ui.Group
import com.tuvin.pixelautomations.ui.GroupTitle
import com.tuvin.pixelautomations.ui.Hue
import com.tuvin.pixelautomations.ui.LateTaps
import com.tuvin.pixelautomations.ui.Note
import com.tuvin.pixelautomations.ui.SearchField
import com.tuvin.pixelautomations.ui.Sheet
import com.tuvin.pixelautomations.ui.Symbols
import com.tuvin.pixelautomations.ui.brush
import com.tuvin.pixelautomations.ui.card
import com.tuvin.pixelautomations.ui.signals

private const val IN_ROW = 6

/** The colour and the symbol of an automation. A tap takes effect at once and shows in the big icon on top. */
@Composable
fun IconSheet(draft: Draft, onClose: () -> Unit, onChange: (Draft) -> Unit) {
    var query by remember { mutableStateOf("") }
    val symbols = Symbols.all.filter { t(it.label).contains(query.trim(), ignoreCase = true) }
    Sheet(t("Icon"), onClose) { _ ->
        val look = draft.look
        item { Box(Modifier.fillMaxWidth().padding(top = 6.dp), Alignment.Center) { Emblem(look.hue, look.icon, 64.dp) } }
        item { GroupTitle(t("Colour")) }
        item {
            Rows(Hue.entries) { hue ->
                val on = hue == look.hue
                Choice(t(hue.label), on, { onChange(draft.copy(color = hue.name)) }) {
                    Box(Modifier.size(46.dp).border(3.dp, if (on) MaterialTheme.signals.fill else Color.Transparent, CircleShape), Alignment.Center) {
                        Box(Modifier.size(36.dp).background(hue.brush(), CircleShape))
                    }
                }
            }
        }
        item { GroupTitle(t("Symbol")) }
        item {
            SearchField(query, { query = it }, t("Search Symbols"), Modifier.padding(bottom = 6.dp))
        }
        item {
            if (symbols.isEmpty()) Note(t("No match for “%s”.", query.trim()), Modifier.padding(vertical = 24.dp))
            else Rows(symbols) { symbol ->
                val on = symbol.icon == look.icon
                Choice(t(symbol.label), on, { onChange(draft.copy(symbol = symbol.name)) }) {
                    Box(
                        Modifier.size(46.dp).clip(MaterialTheme.shapes.small).background(if (on) MaterialTheme.colorScheme.primaryContainer else Color.Transparent),
                        Alignment.Center,
                    ) { Icon(symbol.icon, null, Modifier.size(28.dp), tint = if (on) MaterialTheme.signals.fill else MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
        if (draft.symbol != null) {
            item {
                Group(Modifier.padding(top = 20.dp)) {
                    ActionRow(t("Use the Trigger's Symbol")) {
                        LateTaps.ignore() // the symbols come down under the finger
                        onChange(draft.copy(symbol = null))
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> Rows(all: List<T>, cell: @Composable (T) -> Unit) =
    Column(Modifier.fillMaxWidth().card().padding(horizontal = 8.dp, vertical = 10.dp).selectableGroup(), Arrangement.spacedBy(2.dp)) {
        all.chunked(IN_ROW).forEach { row ->
            Row {
                row.forEach { Box(Modifier.weight(1f), Alignment.Center) { cell(it) } }
                repeat(IN_ROW - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }

@Composable
private fun Choice(name: String, chosen: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) = Box(
    Modifier.widthIn(max = 52.dp).fillMaxWidth().height(50.dp).clip(MaterialTheme.shapes.small)
        .selectable(chosen, role = Role.RadioButton, onClick = onClick).semantics { contentDescription = name },
    Alignment.Center,
) { content() }
