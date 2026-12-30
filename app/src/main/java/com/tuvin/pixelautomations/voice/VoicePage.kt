package com.tuvin.pixelautomations.voice

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.setup.apart
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.ActionRow
import com.tuvin.pixelautomations.ui.BackButton
import com.tuvin.pixelautomations.ui.BarButton
import com.tuvin.pixelautomations.ui.Choices
import com.tuvin.pixelautomations.ui.Group
import com.tuvin.pixelautomations.ui.Note
import com.tuvin.pixelautomations.ui.Page
import com.tuvin.pixelautomations.ui.PlainField
import com.tuvin.pixelautomations.ui.SmallX
import com.tuvin.pixelautomations.ui.SymbolButton
import com.tuvin.pixelautomations.ui.WideButton
import com.tuvin.pixelautomations.ui.card
import com.tuvin.pixelautomations.ui.signals
import com.tuvin.pixelautomations.ui.withText

object VoiceWords {
    val about get() = t("A microphone appears next to the plus. Say or type what should happen and when, in English or Hebrew. Cuelet puts the shortcut together, and you check it before it is saved. It works by fixed rules on this phone, so it doesn't understand everything yet.")
    val service get() = t("The phone's speech service hears you, usually Google's. This app only gets the text.")
    val askAi get() = t("An AI app such as Gemini or ChatGPT can put your wish into words that work here, also from other languages. Send it there, copy the answer, and paste it here. The app you choose gets only what you typed.")
}

/** Keyboards with several languages can go to that of the microphone, and their own microphone with them. */
fun spokenKeyboard(enter: ImeAction) =
    KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = enter, hintLocales = LocaleList(if (Voice.hebrew) "he-IL" else "en-US"))

/** The page where a shortcut is said or typed. */
@Composable
fun VoicePage(telling: Telling, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val listen = rememberListening(telling)
    Page(t("What should happen, and when?"), start = { BackButton(t("Back"), onBack) }) {
        item { SayOrType(telling, listen) }
        telling.answer?.let {
            item { Note(it, Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, MaterialTheme.colorScheme.onSurface) }
        }
        val store = if (telling.deaf) speechApp(ctx) else null
        if (store != null) item { Group(Modifier.padding(top = 10.dp)) { ActionRow(t("Get Google's Speech App")) { runCatching { ctx.startActivity(store) } } } }
        if (telling.text.isNotBlank()) item { WideButton(t("Make the Shortcut"), Modifier.padding(top = 16.dp).fillMaxWidth()) { telling.make() } }
        item { Group(title = t("For Example")) { examples.forEach { ActionRow(it) { telling.type(it) } } } }
        item {
            Group(title = t("Something Harder?"), note = VoiceWords.askAi, inset = 28.dp + 22.dp.withText()) {
                ActionRow(t("Ask an AI App"), Icons.Rounded.AutoAwesome, enabled = telling.text.isNotBlank()) { askAi(ctx, telling.text) }
                ActionRow(t("Paste Its Answer"), Icons.Rounded.ContentPaste) { pasteAnswer(ctx, telling) }
            }
        }
        item { Note(VoiceWords.service, Modifier.padding(top = 22.dp)) }
    }
}

/** The field, and below it the language of the microphone and the microphone itself. */
@Composable
private fun SayOrType(telling: Telling, onListen: () -> Unit) = Column(Modifier.fillMaxWidth().card()) {
    val ctx = LocalContext.current
    val colors = MaterialTheme.colorScheme
    PlainField(
        telling.text, telling::type, Modifier.fillMaxWidth().semantics { contentDescription = t("What should happen, and when?") },
        MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface), spokenKeyboard(ImeAction.Default), KeyboardActions.Default, oneLine = false,
    ) { field ->
        Row(Modifier.padding(start = 16.dp)) {
            Box(Modifier.weight(1f).heightIn(min = 76.dp).padding(top = 13.dp, bottom = 8.dp)) {
                if (telling.text.isEmpty()) Text(t("Say it or type it here"), color = colors.onSurfaceVariant)
                field()
            }
            if (telling.text.isEmpty()) Spacer(Modifier.size(16.dp)) else SymbolButton(Icons.Rounded.Cancel, t("Clear"), size = 20.dp) { telling.type("") }
        }
    }
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 10.dp, bottom = 10.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        var open by remember { mutableStateOf(false) }
        val language = Voice.languages.first { it.second == Voice.hebrew }.first
        Box {
            BarButton(language, Modifier.semantics { contentDescription = t("The microphone listens in %s", language) }) { open = true }
            Choices(open, Voice.languages, Voice.hebrew, onClose = { open = false }) { Voice.listenIn(ctx, it) }
        }
        Box(
            Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.signals.fill).clickable(role = Role.Button, onClick = onListen)
                .semantics { contentDescription = t("Speak") },
            Alignment.Center,
        ) { Icon(Icons.Rounded.Mic, null, Modifier.size(28.dp), tint = Color.White) }
    }
}

/** What was [heard] on that page, above the steps that came of it: what is missing in them, and what was filled in. */
@Composable
fun HeardCard(heard: Understood, onClose: () -> Unit, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth().card().padding(start = 16.dp)) {
    Column(Modifier.weight(1f).padding(vertical = 13.dp).widthIn(max = 640.dp), Arrangement.spacedBy(6.dp)) {
        Text(apart("“${heard.said}”"))
        heard.remarks.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    SmallX(t("Hide This Hint"), onClick = onClose)
}

val Understood.remarks: List<String>
    get() = listOfNotNull(
        missed.takeIf { it.isNotEmpty() }?.let { t("Not in it, because I can't do that: “%s”", it.joinToString("”, “")) },
        second?.let { t("Not in it, because it needs a shortcut of its own: “%s”. Make that one next.", it) },
    ) + notes
