package com.tuvin.pixelautomations.setup

import android.app.Activity
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageInstaller.SessionParams
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tuvin.pixelautomations.BuildConfig
import com.tuvin.pixelautomations.actions.Http
import com.tuvin.pixelautomations.app
import com.tuvin.pixelautomations.engine.Engine
import com.tuvin.pixelautomations.engine.TAG
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.util.Arrays
import java.util.HexFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Asks GitHub for a newer version when it is told to, loads it and hands it to Android, which asks before it installs it.
 * This is kept here and not on the page that shows it: a download goes on when Settings is closed or the phone is turned.
 */
object Updates {
    private const val PAGE = "https://github.com/DogT1/cuelet/releases/latest"

    /** Another one in tests. */
    internal var address = "https://api.github.com/repos/DogT1/cuelet/releases/latest"

    /**
     * What Settings shows: what it [says], what there is [more] to it, and one [button]. The words are made when they are shown,
     * because the app's language can be changed on the same page.
     */
    class Step(val says: () -> String?, val more: () -> String? = { null }, val button: () -> String, internal val tap: (Context) -> Unit)

    private val start = Step({ null }, button = { t("Check for Updates") }, tap = ::check)

    var step by mutableStateOf(start)
        private set

    /** Android's question whether to install it, until [ask] opens it. */
    var question by mutableStateOf<Intent?>(null)

    private var job: Job? = null

    /** What Android was given last, with the number it goes by there. */
    @Volatile private var given: Pair<Int, Release>? = null

    private class Release(val version: String, val news: List<String>, val url: String, val size: Long, val sum: String?) {
        /** A million bytes each, as Android counts them. */
        val megabytes = ((size + 500_000) / 1_000_000).toInt()
    }

    private fun file(ctx: Context) = File(ctx.cacheDir, "update.apk")

    /** Throws away what is left of a download if Android ended the app meanwhile. */
    fun clean(ctx: Context) { file(ctx).delete() }

    fun tap(ctx: Context) = step.tap(ctx.applicationContext)

    /** Settings is closed. The next time, what GitHub said may no longer be true. What is running goes on, and what was loaded stays. */
    fun leave(ctx: Context) { if (job?.isActive != true && !file(ctx).exists()) step = start }

    /** Shows [meanwhile] until [work] is done, and then what came of it. */
    private fun go(meanwhile: Step, work: suspend () -> Step) {
        val before = job
        step = meanwhile
        job = Engine.scope.launch(Dispatchers.Main.immediate) {
            before?.cancelAndJoin() // it may still be writing the same file
            val next = work()
            ensureActive() // a line that was cut on purpose looks like a failure
            step = next
        }
    }

    private fun stop(back: Step) {
        job?.cancel()
        step = back
    }

    // ---- What GitHub says ----

    private fun check(ctx: Context): Unit = go(Step({ t("Checking for updates…") }, button = { t("Cancel") }) { stop(start) }) {
        try { newest() } catch (e: Exception) { failed(ctx, e, ::check) { t("GitHub can't be reached right now. Try again later.") } }
    }

    @Serializable private class Answer(
        @SerialName("tag_name") val tag: String, val prerelease: Boolean = false, val body: String? = null, val assets: List<Asset> = emptyList(),
    )

    @Serializable private class Asset(
        val name: String, val state: String, val size: Long, val digest: String? = null, @SerialName("browser_download_url") val url: String,
    )

    private val json = Json { ignoreUnknownKeys = true }

    private suspend fun newest(): Step = Http.open(address) { line ->
        line.introduce()
        line.setRequestProperty("Accept", "application/vnd.github+json")
        val code = line.responseCode
        val again = if (code == 403 || code == 429) line.answersAgain() else null
        if (again != null) return@open retry({ t("Too many checks from this network. Try again after %s.", Clock.text(again)) }, ::check)
        if (code != 200) throw IOException("HTTP $code")
        val answer = json.decodeFromString<Answer>(line.inputStream.reader().readText())
        val version = answer.tag.removePrefix("v")
        // The release workflow names it like this. Any other .apk may be the watch app, which would take this one's place.
        val apk = answer.assets.firstOrNull { it.name == "cuelet-${answer.tag}.apk" && it.state == "uploaded" }
        when {
            answer.prerelease || !isNewer(version, BuildConfig.VERSION_NAME) ->
                Step({ t("You have the newest version (%s).", BuildConfig.VERSION_NAME) }, button = start.button, tap = start.tap)
            apk == null -> retry({ t("Version %s is out, but its file isn't there yet. Try again later.", version) }, ::check)
            else -> found(Release(version, news(answer.body.orEmpty()), apk.url, apk.size, apk.digest?.substringAfter("sha256:", "")?.ifEmpty { null }))
        }
    }

    /** Android's own name for the app has the phone's model in it, which is nobody's business. */
    private fun HttpURLConnection.introduce() = setRequestProperty("User-Agent", "Cuelet/${BuildConfig.VERSION_NAME}")

    /** GitHub answers only so often in an hour, counted for everybody in the same network. The minute of the day when it does again. */
    private fun HttpURLConnection.answersAgain(): Int? {
        fun header(name: String) = getHeaderField(name)?.toLongOrNull()
        val second = header("Retry-After")?.let { Instant.now().epochSecond + it }
            ?: header("X-RateLimit-Reset")?.takeIf { header("X-RateLimit-Remaining") == 0L } ?: return null
        return Instant.ofEpochSecond(second + 59).atZone(ZoneId.systemDefault()).run { hour * 60 + minute }
    }

    private val numbered = Regex("v?(\\d{1,9}(?:\\.\\d{1,9})*)")

    /** Whether the version [tag] comes after [mine], number by number: 0.10 after 0.9. One with more to its name, like 0.6.0-beta, doesn't count. */
    internal fun isNewer(tag: String, mine: String): Boolean {
        fun numbers(of: String) = numbered.matchEntire(of)?.run { groupValues[1].split('.').map(String::toInt).dropLastWhile { it == 0 }.toIntArray() }
        return Arrays.compare(numbers(tag) ?: return false, numbers(mine) ?: return false) > 0
    }

    private val entry = Regex("^[-*] (.+(?:\\n[ \\t]+\\S.*)*)", RegexOption.MULTILINE)
    private val sentenceEnd = Regex("(?<=[.!?][”\")]{0,2}) (?!\\p{Ll})")

    /** The first sentences of the first entries in [body], a release's text, without its marks for bold and links. How to install it comes below a line there. */
    internal fun news(body: String): List<String> =
        entry.findAll(body.replace("\r", "").substringBefore("\n---")).take(5).map { found ->
            val plain = found.groupValues[1].replace(Regex("\\s+"), " ").replace(Regex("\\[([^\\]]*)\\]\\([^)]*\\)"), "$1").replace(Regex("[*`]"), "")
            plain.split(sentenceEnd, 2).first()
        }.toList()

    private fun found(release: Release): Step = Step(
        { t("Version %s is available.", release.version) }, { release.news.joinToString("\n") { "• ${apart(it)}" }.ifEmpty { null } },
        { t("Download (%d MB)", release.megabytes) },
    ) { download(it, release) }

    // ---- The file ----

    private fun download(ctx: Context, release: Release) {
        val done = mutableIntStateOf(0) // its own, or one that was just stopped could still count here
        val again = { app: Context -> download(app, release) }
        go(
            Step({ t("Downloading version %s…", release.version) }, { t("%d of %d MB", done.intValue, release.megabytes) }, { t("Cancel") }) { stop(found(release)) },
        ) {
            try {
                when {
                    ctx.cacheDir.usableSpace < release.size * 3 -> noSpace(release, again)
                    load(release, file(ctx), done) -> handOver(ctx, release)
                    else -> retry({ t("The downloaded file is damaged. Try again.") }, again)
                }
            } catch (e: Exception) { failed(ctx, e, again) { t("The download stopped. Try again.") } }
        }
    }

    /** Whether what came is what GitHub has. Otherwise nothing of it stays. [done] counts the megabytes. */
    private suspend fun load(release: Release, file: File, done: MutableIntState): Boolean = Http.open(release.url) { line ->
        var right = false
        try {
            line.introduce()
            if (line.responseCode != 200) throw IOException("HTTP ${line.responseCode}")
            val sum = MessageDigest.getInstance("SHA-256")
            var size = 0L
            val part = ByteArray(1 shl 16)
            line.inputStream.use { from ->
                file.outputStream().use { to ->
                    while (true) {
                        val count = from.read(part)
                        if (count < 0) break
                        to.write(part, 0, count)
                        sum.update(part, 0, count)
                        size += count
                        done.intValue = (size / 1_000_000).toInt()
                    }
                }
            }
            if (size < release.size) throw IOException("$size of ${release.size} bytes")
            right = size == release.size && (release.sum == null || HexFormat.of().formatHex(sum.digest()).equals(release.sum, ignoreCase = true))
        } finally { if (!right) file.delete() }
        right
    }

    // ---- Android installs it ----

    private fun ready(release: Release) = Step(
        { t("Version %s is downloaded. Android asks you to confirm the update. Then Cuelet closes, and you can open it again.", release.version) },
        button = { t("Install") },
    ) { install(it, release) }

    private fun install(ctx: Context, release: Release) {
        if (job?.isActive == true) return // Android is just getting it
        if (file(ctx).exists()) go(ready(release)) { handOver(ctx, release) } else download(ctx, release) // Android may empty the cache
    }

    private suspend fun handOver(ctx: Context, release: Release): Step {
        step = ready(release)
        return try {
            withContext(Dispatchers.IO) { give(ctx, release) }
            step // Android may have answered already
        } catch (e: IOException) {
            Log.w(TAG, "update", e)
            noSpace(release) { install(it, release) }
        } catch (e: RuntimeException) { // not allowed on this phone
            Log.w(TAG, "update", e)
            refused(ctx)
        }
    }

    private fun give(ctx: Context, release: Release) {
        val file = file(ctx)
        val installer = ctx.packageManager.packageInstaller
        given = null // an unfinished one tells that it is given up
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val id = installer.createSession(SessionParams(SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(ctx.packageName); setSize(file.length()) })
        installer.openSession(id).use { session ->
            session.openWrite("cuelet", 0, file.length()).use { to ->
                file.inputStream().use { it.copyTo(to) }
                session.fsync(to)
            }
            given = id to release
            // Android writes what became of it into the intent.
            val answer = PendingIntent.getBroadcast(ctx, id, Intent(ctx, UpdateResult::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            session.commit(answer.intentSender)
        }
    }

    /** Android's [answer]: a question to the person first, and later why it wasn't installed. If it was, this app has ended. */
    fun heard(ctx: Context, answer: Intent) {
        val release = given?.takeIf { it.first == answer.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) }?.second ?: return
        // There may be a second question, and from Android 17 on a page that says why it was refused. From the background none of them may open.
        val page = answer.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        if (page != null && ctx.app.inFront) question = page
        val why = answer.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        val again = { app: Context -> install(app, release) }
        Log.i(TAG, "update: $why")
        step = when (answer.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION, PackageInstaller.STATUS_SUCCESS -> return
            PackageInstaller.STATUS_FAILURE_STORAGE -> noSpace(release, again)
            PackageInstaller.STATUS_FAILURE_CONFLICT -> giveUp(ctx) {
                t("Android can't update this copy of Cuelet, because it was signed with another key. Export your shortcuts, uninstall Cuelet and install the new version from the download page.")
            }
            PackageInstaller.STATUS_FAILURE_ABORTED, PackageInstaller.STATUS_FAILURE_BLOCKED ->
                if ("VERIFICATION" in why) giveUp(ctx) { t("Google Play Protect or another protection of the phone stopped the update. You can also get it from the download page.") }
                else retry({ t("The update wasn't installed. You can try again at any time.") + blocker() }, again)
            else -> refused(ctx)
        }
    }

    /** Samsung's own protection looks just like a no from the person. */
    private fun blocker() = if (!Build.MANUFACTURER.equals("samsung", ignoreCase = true)) ""
    else " " + t("If “Auto Blocker” is on, it stops updates. It's in the phone's settings, under “Security and privacy”.")

    /** Opens Android's question from [activity], which is in front. Some phones hang if it is opened from elsewhere. */
    fun ask(activity: Activity) {
        val page = question ?: return
        question = null
        try { activity.startActivity(page) } catch (_: ActivityNotFoundException) { step = refused(activity) }
    }

    // ---- What can go wrong ----

    private fun retry(why: () -> String, again: (Context) -> Unit) = Step(why, button = { t("Try Again") }, tap = again)

    /** Android would say the same again, so the file goes. */
    private fun giveUp(ctx: Context, why: () -> String): Step {
        file(ctx).delete()
        return Step(why, button = { t("Open Download Page") }) {
            runCatching { it.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PAGE)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    private fun refused(ctx: Context) = giveUp(ctx) { t("Android couldn't install the update. You can also get it from the download page.") }

    /** The download, Android's copy of it, and the new version while the old one is still there. */
    private fun noSpace(release: Release, again: (Context) -> Unit) =
        retry({ t("There isn't enough space on the phone. Free up %d MB and try again.", release.megabytes * 3) }, again)

    /** The line broke, or what came can't be read. Without internet that's the reason, and otherwise [why]. */
    private fun failed(ctx: Context, e: Exception, again: (Context) -> Unit, why: () -> String): Step {
        Log.w(TAG, "update", e)
        val internet = ctx.getSystemService(ConnectivityManager::class.java).let { it.getNetworkCapabilities(it.activeNetwork) }
        val there = internet?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        return retry(if (there) why else { { t("There's no internet connection. Connect the phone and try again.") } }, again)
    }
}

/** Android tells here what became of the update it was given. */
class UpdateResult : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) = Updates.heard(ctx, intent)
}
