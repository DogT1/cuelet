package com.tuvin.pixelautomations.classic

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.setup.apart
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.voice.Telling
import com.tuvin.pixelautomations.voice.Voice
import com.tuvin.pixelautomations.voice.VoiceWords
import com.tuvin.pixelautomations.voice.askAi
import com.tuvin.pixelautomations.voice.examples
import com.tuvin.pixelautomations.voice.pasteAnswer
import com.tuvin.pixelautomations.voice.rememberListening
import com.tuvin.pixelautomations.voice.speechApp

/** The page where a shortcut is said or typed. */
@Composable
fun VoiceScreen(telling: Telling, onBack: () -> Unit) = CardPage(t("New Shortcut by Voice"), start = { TextButton(onBack) { Text(t("Back")) } }) {
    val ctx = LocalContext.current
    val listen = rememberListening(telling)
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Section(t("What should happen, and when?")) {
        Button(listen, Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Mic, null)
            Text(t("Speak"), Modifier.padding(start = 8.dp))
        }
        Field(t("What you said"), telling.text, hint = t("Say it or type it here"), oneLine = false, onChange = telling::type)
        telling.answer?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        val store = if (telling.deaf) speechApp(ctx) else null
        if (store != null) OutlinedButton({ runCatching { ctx.startActivity(store) } }, Modifier.fillMaxWidth()) { Text(t("Get Google's Speech App")) }
        if (telling.text.isNotBlank()) Button({ telling.make() }, Modifier.fillMaxWidth()) { Text(t("Make the Shortcut")) }
        Small(VoiceWords.service, color = quiet)
    }
    Section(t("The microphone listens in")) { Choices(Voice.languages, Voice.hebrew) { Voice.listenIn(ctx, it) } }
    Section(t("For Example")) { examples.forEach { TextButton({ telling.type(it) }) { Text(apart(it)) } } }
    Section(t("Something Harder?")) {
        Small(VoiceWords.askAi, color = quiet)
        OutlinedButton({ askAi(ctx, telling.text) }, Modifier.fillMaxWidth(), enabled = telling.text.isNotBlank()) { Text(t("Ask an AI App")) }
        OutlinedButton({ pasteAnswer(ctx, telling) }, Modifier.fillMaxWidth()) { Text(t("Paste Its Answer")) }
    }
}
