package com.tuvin.pixelautomations.voice

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import android.util.Log
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.SavedStateHandle
import com.tuvin.pixelautomations.model.label
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.t
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** So many letters are more than one shortcut needs. */
private const val LONGEST = 500

/** Whether a shortcut can be made by saying what should happen, as chosen in Settings, and in which language the microphone listens. */
object Voice {
    private const val PREFS = "settings"
    private const val ON = "voice"
    private const val HEBREW = "voice_hebrew"

    var on by mutableStateOf(false)
        private set

    private var chosen by mutableStateOf<Boolean?>(null)

    /** Hebrew or English. Until it is chosen it goes with the language of the app. */
    val hebrew: Boolean get() = chosen ?: I18n.hebrew
    val languages = listOf("English" to false, "עברית" to true)

    fun load(ctx: Context) {
        val settings = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        on = settings.getBoolean(ON, false)
        chosen = if (settings.contains(HEBREW)) settings.getBoolean(HEBREW, false) else null
    }

    fun set(ctx: Context, value: Boolean) {
        on = value
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(ON, value).apply()
    }

    fun listenIn(ctx: Context, hebrew: Boolean) {
        chosen = hebrew
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(HEBREW, hebrew).apply()
    }
}

/**
 * A shortcut that is being told: what was said or typed so far, and what is wrong with it. [known]: what the phone has. [onMade] gets
 * what became of it.
 */
@Stable
class Telling(private val saved: SavedStateHandle, private val scope: CoroutineScope, private val known: suspend () -> Known, private val onMade: (Understood) -> Unit) {
    /** It outlasts the app, which Android may end while the speech service listens. */
    var text by mutableStateOf(saved["told"] ?: "")
        private set

    /** Why nothing has come of it yet, or what is still to be said. */
    var answer by mutableStateOf<String?>(null)
        private set

    /** There is no speech service on this phone. */
    var deaf by mutableStateOf(false)
        private set

    private var phone: Deferred<Known>? = null

    /** The text that was made into a shortcut last. What is said next doesn't belong to it. */
    private var made = ""

    /** Looks at the phone, and gets the rules ready, which also takes a moment the first time. */
    fun begin(): Deferred<Known> = scope.async(Dispatchers.Default) {
        // Without knowing the phone most of it still works.
        val known = runCatching { known() }.onFailure { Log.w("PixelAutomations", "nothing known about the phone", it) }.getOrDefault(Known())
        known.also { understand(if (Voice.hebrew) "כשכן אם כן כן" else "when yes if yes yes", it) }
    }.also { phone = it }

    fun type(to: String) {
        text = to.take(LONGEST)
        saved["told"] = text
        answer = null
    }

    /** Makes a shortcut of what stands there. */
    fun make() = read("", listOf(text))

    /** The speech service heard one of these, the likeliest first. */
    fun hear(ways: List<String>) = read(if (text == made) "" else text, ways)

    private fun read(before: String, ways: List<String>) = scope.launch {
        // Only a slow phone gets to show it.
        val moment = launch { delay(400); answer = t("One moment…") }
        val known = (phone ?: begin()).await()
        val best = withContext(Dispatchers.Default) { best(before, ways, known) }
        moment.cancel()
        type(best.said)
        when {
            best.draft.actions.isNotEmpty() -> {
                made = best.said
                onMade(best)
            }
            best.draft.trigger != null && best.missed.isEmpty() -> answer = t("%s. And what should happen then?", best.draft.trigger.label())
            best.draft.trigger != null -> answer = t("I can't do that: “%s”", best.missed.joinToString("”, “"))
            else -> lost()
        }
    }

    private fun lost() { answer = t("I didn't get that. Try again in other words, or type it.") }

    /** What the phone's window for speaking came back with. */
    fun heard(code: Int, data: Intent?) {
        val ways = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).orEmpty().filter { it.isNotBlank() }
        when (code) {
            Activity.RESULT_CANCELED -> {}
            Activity.RESULT_OK, RecognizerIntent.RESULT_NO_MATCH -> if (ways.isEmpty()) lost() else hear(ways)
            RecognizerIntent.RESULT_NETWORK_ERROR, RecognizerIntent.RESULT_SERVER_ERROR -> answer = t("Speech needs the internet. You can type instead.")
            else -> answer = t("The phone's speech service doesn't work right now. You can type instead.")
        }
    }

    fun nobodyListens() {
        deaf = true
        answer = t("This phone has no speech service. Type it, or use the microphone on your keyboard.")
    }

    /** It is kept now. */
    fun done() {
        type("")
        made = ""
    }
}

/**
 * The best that can be made of what the speech service may have heard. It stops listening after a short pause, so what was there
 * [before] may be the beginning of the same sentence.
 */
internal fun best(before: String, ways: List<String>, known: Known): Understood {
    val read = mutableListOf<Understood>()
    return ((if (before.isBlank()) emptyList() else ways.map { "$before $it" }) + ways).asSequence().map { understand(it, known) }.onEach { read += it }
        .firstOrNull { it.draft.actions.isNotEmpty() && it.missed.isEmpty() } ?: read.minWith(compareBy({ it.draft.actions.isEmpty() }, { it.missed.size }))
}

/** Things to say, in the language of the microphone. */
val examples: List<String> get() = (if (Voice.hebrew) Hebrew else English).examples

/**
 * Opens the phone's own window for speaking, usually Google's, which is why the app needs no access to the microphone. It opens by
 * itself with the page: someone tapped a microphone to get there. Not with a screen reader, since it would hear that one.
 */
@Composable
fun rememberListening(telling: Telling): () -> Unit {
    val ctx = LocalContext.current
    val window = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { telling.heard(it.resultCode, it.data) }
    val listen = {
        try {
            window.launch(speech())
        } catch (_: ActivityNotFoundException) {
            telling.nobodyListens()
        } catch (_: SecurityException) { // there is one, but only for the maker's own apps
            telling.nobodyListens()
        }
    }
    var asked by rememberSaveable { mutableStateOf(telling.text.isNotEmpty()) }
    LaunchedEffect(Unit) {
        telling.begin()
        if (asked || ctx.getSystemService(AccessibilityManager::class.java).isTouchExplorationEnabled) return@LaunchedEffect
        delay(450) // the page is still coming in
        asked = true
        listen()
    }
    return listen
}

/** Google's service knows the English of these countries. */
private val english = setOf("US", "GB", "AU", "CA", "IN", "IE", "NZ", "ZA", "SG", "PH", "NG", "KE", "GH", "TZ", "PK", "HK")

private fun speech(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (Voice.hebrew) "he-IL" else "en-" + (Locale.getDefault().country.takeIf { it in english } ?: "US"))
    .putExtra(RecognizerIntent.EXTRA_PROMPT, t("What should happen, and when?"))
    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
    // It stops at the first short pause otherwise. Google reads these only as whole numbers of this kind, not as Long.
    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2_500)
    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2_500)

/** Where to get Google's speech service, for phones that came without it. Null without a store. */
fun speechApp(ctx: Context): Intent? = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.tts")).takeIf { it.resolveActivity(ctx.packageManager) != null }
