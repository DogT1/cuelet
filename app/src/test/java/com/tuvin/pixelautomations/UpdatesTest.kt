package com.tuvin.pixelautomations

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.setup.AppLanguage
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.UpdateResult
import com.tuvin.pixelautomations.setup.Updates
import com.tuvin.pixelautomations.ui.ThemeMode
import com.tuvin.pixelautomations.ui.ThemeSettings
import java.io.File
import java.io.IOException
import java.net.ServerSocket
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.util.HexFormat
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

/** What GitHub said on 30 December 2026, shortened. */
private const val ANSWER = """{
  "url": "https://api.github.com/repos/DogT1/cuelet/releases/502774735",
  "html_url": "https://github.com/DogT1/cuelet/releases/tag/v0.4.0",
  "id": 502774735,
  "tag_name": "v0.4.0",
  "target_commitish": "main",
  "name": "Cuelet v0.4.0",
  "draft": false,
  "immutable": false,
  "prerelease": false,
  "published_at": "2026-12-29T17:39:37Z",
  "assets": [
    {
      "name": "cuelet-v0.4.0.apk",
      "label": "",
      "content_type": "application/vnd.android.package-archive",
      "state": "uploaded",
      "size": 48028682,
      "digest": "sha256:9873229f52d692ca6d6f7c2da8d0b36d74a0bf9db8182acfb0c5be1f210e5e81",
      "download_count": 3,
      "browser_download_url": "https://github.com/DogT1/cuelet/releases/download/v0.4.0/cuelet-v0.4.0.apk"
    }
  ],
  "tarball_url": "https://api.github.com/repos/DogT1/cuelet/tarball/v0.4.0",
  "body": "### Added\n- **Insert: what started it, in your own texts.** In a step's text, tap **Insert** and choose a detail. It stands there as\n  a coloured word, and the run fills it in: \"**Sender** wrote: **Message**\".\n- **Reply**, a new step for the Message trigger. It answers in the same chat, through the message's own notification.\n- Both are in the new design and in Classic, in English and Hebrew.\n\n### Changed\n- With **Run**, there is no message. The steps then use the name of the detail, such as \"[Message]\", and Reply sends nothing.\n\n\n---\n**Install:** download the APK below and open it (allow *\"install unknown apps\"* if prompted). Requires\n**Android 14+** — see [device support](https://github.com/DogT1/cuelet/blob/main/COMPATIBILITY.md).\n"
}"""

/** A small web server in GitHub's place. [replies]: what comes back for which path. */
private class GitHub : AutoCloseable {
    /** With [head] alone, or [body] after it. With [half], only half of it comes until the test lets it [go] on, or breaks the line. */
    class Reply(val head: String, val body: ByteArray = ByteArray(0), val half: Boolean = false)

    private val server = ServerSocket(0)
    private val over = CountDownLatch(1)
    val go = CountDownLatch(1)
    val address = "http://127.0.0.1:${server.localPort}"
    val replies = mutableMapOf<String, Reply>()

    /** Each thing that was asked, line by line. */
    val asked = CopyOnWriteArrayList<List<String>>()

    init {
        thread(isDaemon = true) {
            while (true) {
                val line = try { server.accept() } catch (_: IOException) { break }
                thread(isDaemon = true) {
                    runCatching {
                        line.use {
                            val lines = it.getInputStream().bufferedReader().lineSequence().takeWhile(String::isNotEmpty).toList()
                            asked += lines
                            val reply = replies[lines.first().split(' ')[1]] ?: Reply("404 Not Found")
                            val to = it.getOutputStream()
                            to.write("HTTP/1.1 ${reply.head}\r\nContent-Length: ${reply.body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                            val now = if (reply.half) reply.body.size / 2 else reply.body.size
                            to.write(reply.body, 0, now)
                            to.flush()
                            while (now < reply.body.size && over.count > 0) if (go.count == 0L) { to.write(reply.body, now, reply.body.size - now); break } else Thread.sleep(5)
                        }
                    }
                }
            }
        }
        Updates.address = "$address/latest"
    }

    override fun close() {
        over.countDown()
        server.close()
    }

    // ---- A newer version ----

    val apk = ByteArray(2_600_000) { (it * 7 % 251).toByte() }

    /** GitHub has version 99, and [apk] is its file. What GitHub says about the file can be something else. */
    fun offer(size: Long = apk.size.toLong(), digest: String = "\"sha256:${HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(apk))}\"", half: Boolean = false) {
        val said = ANSWER.replace("v0.4.0", "v99.0.0").replace("48028682", "$size").replace(Regex("\"sha256:\\w+\""), digest)
            .replace("https://github.com/DogT1/cuelet/releases/download/v99.0.0", address)
        replies["/latest"] = Reply("200 OK", said.toByteArray())
        // The real one also sends you on to another address.
        replies["/cuelet-v99.0.0.apk"] = Reply("302 Found\r\nLocation: $address/elsewhere")
        replies["/elsewhere"] = Reply("200 OK", apk, half)
    }
}

/** Sees to it that nothing of a test is left for the next one: what is known of an update lives as long as the app. */
private fun GitHub.forget(app: Context) {
    close()
    endRuns()
    file(app).delete()
    Updates.leave(app)
    Updates.question = null
}

private fun file(ctx: Context) = File(ctx.cacheDir, "update.apk")

/** Android tells what became of the update it was given. */
private fun answer(app: Context, status: Int, why: String = "", page: Intent? = null, session: Int = app.packageManager.packageInstaller.mySessions.single().sessionId) {
    app.sendBroadcast(
        Intent(app, UpdateResult::class.java).putExtra(PackageInstaller.EXTRA_SESSION_ID, session).putExtra(PackageInstaller.EXTRA_STATUS, status)
            .putExtra(PackageInstaller.EXTRA_STATUS_MESSAGE, why).putExtra(Intent.EXTRA_INTENT, page),
    )
    shadowOf(Looper.getMainLooper()).idle()
}

/** Looking for a newer version, loading it and handing it to Android, without the pages that show it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = App::class)
class UpdatesTest {
    private val app: App = ApplicationProvider.getApplicationContext()
    private val gitHub = GitHub()
    private val sessions get() = app.packageManager.packageInstaller.mySessions

    @Before fun online() = internet(true)
    @After fun forget() = gitHub.forget(app)

    private fun internet(there: Boolean) {
        val manager = app.getSystemService(ConnectivityManager::class.java)
        val now = ShadowNetworkCapabilities.newInstance().also { if (there) shadowOf(it).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) }
        shadowOf(manager).setNetworkCapabilities(manager.activeNetwork, now)
    }

    private val says get() = Updates.step.says()
    private val button get() = Updates.step.button()

    private fun tap(button: String) {
        assertEquals(button, this.button, "it says “$says”")
        Updates.tap(app)
    }

    private fun until(what: String, check: () -> Boolean) {
        repeat(1_000) {
            shadowOf(Looper.getMainLooper()).idle()
            if (check()) return
            Thread.sleep(5)
        }
        throw AssertionError("never: $what. It says “$says”")
    }

    private fun ask() {
        tap("Check for Updates")
        assertEquals("Checking for updates…" to "Cancel", says to button)
        until("an answer") { button != "Cancel" }
    }

    /** Asks, and loads what there is. */
    private fun load() {
        ask()
        tap(button)
        assertEquals("Downloading version 99.0.0…" to "Cancel", says to button)
        until("it is over") { button != "Cancel" }
    }

    // ---- What GitHub says ----

    @Test fun versionsAreComparedNumberByNumber() {
        for ((new, old) in listOf("v0.10.0" to "0.9.5", "0.5.2" to "0.5.1", "v1" to "0.99.99", "v0.5.1.1" to "0.5.1", "v0.6" to "0.5.1")) {
            assertTrue(Updates.isNewer(new, old), "$new after $old")
            assertFalse(Updates.isNewer(old, new), "$old after $new")
        }
        for (same in listOf("v0.5.1", "0.5.1", "v0.5.1.0")) assertFalse(Updates.isNewer(same, "0.5.1"), same)
        for (none in listOf("v0.6.0-beta", "v0.6.0-rc.1", "nightly", "", "v", "v1.", "v99999999999.0", "release 2")) assertFalse(Updates.isNewer(none, "0.5.1"), none)
    }

    @Test fun aNewerVersionIsOffered() {
        gitHub.offer(size = 48_028_682)
        ask()
        assertEquals("Version 99.0.0 is available.", says)
        val news = listOf(
            "• Insert: what started it, in your own texts.", "• Reply, a new step for the Message trigger.",
            "• Both are in the new design and in Classic, in English and Hebrew.", "• With Run, there is no message.",
        )
        assertEquals(news.joinToString("\n"), Updates.step.more())
        assertEquals("Download (48 MB)", button)
        val asked = gitHub.asked.single()
        assertEquals("GET /latest HTTP/1.1", asked.first())
        // Android would put the phone's model in it.
        assertEquals(listOf("User-Agent: Cuelet/${BuildConfig.VERSION_NAME}"), asked.filter { it.startsWith("User-Agent") })
    }

    @Test fun whatIsNewIsShort() {
        assertEquals(emptyList(), Updates.news("**Cuelet v0.6.0**\n\n---\n- **Install:** open it."))
        val body = "- One\r\n- Two e.g. here\r\n  and [there](https://a.b/c), too! Or not.\r\n* `Three` (“3.”) Yes.\n- Four\n- Five\n- Six\n"
        assertEquals(listOf("One", "Two e.g. here and there, too!", "Three (“3.”)", "Four", "Five"), Updates.news(body))
    }

    @Test fun anOlderOneOrOneToTryOutIsNone() {
        val newer = ANSWER.replace("v0.4.0", "v99.0.0")
        for (said in listOf(ANSWER, newer.replace("v99.0.0", "v${BuildConfig.VERSION_NAME}"), newer.replace("\"prerelease\": false", "\"prerelease\": true"), newer.replace("v99.0.0", "v99.0.0-beta"))) {
            gitHub.replies["/latest"] = GitHub.Reply("200 OK", said.toByteArray())
            ask()
            assertEquals("You have the newest version (${BuildConfig.VERSION_NAME}).", says)
        }
    }

    @Test fun aVersionWithoutItsFileIsNotOffered() {
        gitHub.offer()
        val said = gitHub.replies["/latest"]!!.body.decodeToString()
        val withouts = listOf(
            said.replace("\"cuelet-", "\"cuelet-wear-"), // the watch app, which would take the place of this one
            said.replace("\"uploaded\"", "\"starter\""), said.replace(Regex("\"assets\": \\[[^]]*]"), "\"assets\": []"),
        )
        for (without in withouts) {
            gitHub.replies["/latest"] = GitHub.Reply("200 OK", without.toByteArray())
            tap(button)
            until("an answer") { button != "Cancel" }
            assertEquals("Version 99.0.0 is out, but its file isn't there yet. Try again later." to "Try Again", says to button)
        }
    }

    @Test fun gitHubCanNotBeReached() {
        val replies = listOf(
            GitHub.Reply("500 Oh no"), GitHub.Reply("404 Not Found"), GitHub.Reply("403 Forbidden"), GitHub.Reply("200 OK", "<html>Welcome to the hotel</html>".toByteArray()),
            GitHub.Reply("200 OK", "{}".toByteArray()), GitHub.Reply("200 OK"),
        )
        for (reply in replies) {
            gitHub.replies["/latest"] = reply
            tap(button)
            until("an answer") { button != "Cancel" }
            assertEquals("GitHub can't be reached right now. Try again later." to "Try Again", says to button, reply.head)
        }
        gitHub.close() // nobody is there
        tap("Try Again")
        until("an answer") { button != "Cancel" }
        assertEquals("GitHub can't be reached right now. Try again later.", says)
        internet(false)
        tap("Try Again")
        until("an answer") { button != "Cancel" }
        assertEquals("There's no internet connection. Connect the phone and try again." to "Try Again", says to button)
    }

    @Test fun afterTooManyQuestionsItSaysWhenToTryAgain() {
        val again = Instant.now().epochSecond + 1_200
        val time = Instant.ofEpochSecond(again + 59).atZone(ZoneId.systemDefault()).let { Clock.text(it.hour, it.minute) }
        for (head in listOf("403 rate limit exceeded\r\nX-RateLimit-Remaining: 0\r\nX-RateLimit-Reset: $again", "429 Too Many Requests\r\nRetry-After: 1200")) {
            gitHub.replies["/latest"] = GitHub.Reply(head, "{\"message\": \"API rate limit exceeded\"}".toByteArray())
            tap(button)
            until("an answer") { button != "Cancel" }
            assertEquals("Too many checks from this network. Try again after $time." to "Try Again", says to button, head)
        }
    }

    @Test fun aCheckCanBeStopped() {
        gitHub.offer()
        gitHub.replies["/latest"] = GitHub.Reply("200 OK", ANSWER.toByteArray(), half = true)
        tap("Check for Updates")
        until("it is asked") { gitHub.asked.isNotEmpty() }
        tap("Cancel")
        assertEquals(null to "Check for Updates", says to button)
        gitHub.go.countDown()
        endRuns()
        assertNull(says, "what comes too late doesn't count")
    }

    // ---- The file ----

    @Test fun theFileIsLoadedAndHandedToAndroid() {
        file(app).writeText("an old one, and longer than this one is at the beginning")
        app.packageManager.packageInstaller.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL))
        val old = sessions.single().sessionId
        gitHub.offer()
        load()
        assertEquals("Version 99.0.0 is downloaded. Android asks you to confirm the update. Then Cuelet closes, and you can open it again." to "Install", says to button)
        assertContentEquals(gitHub.apk, file(app).readBytes())
        endRuns()
        assertNotEquals(old, sessions.single().sessionId, "the unfinished one is gone")
        assertEquals(app.packageName, sessions.single().appPackageName, "Android takes no other app")
        assertEquals(listOf("/latest", "/cuelet-v99.0.0.apk", "/elsewhere"), gitHub.asked.map { it.first().split(' ')[1] })
        assertEquals(3, gitHub.asked.count { "User-Agent: Cuelet/${BuildConfig.VERSION_NAME}" in it })
    }

    @Test fun aFileWithoutADigestIsMeasured() {
        gitHub.offer(digest = "null")
        load()
        assertEquals("Install", button)
    }

    @Test fun aFileThatIsNotTheRightOneIsThrownAway() {
        for (wrong in listOf<GitHub.() -> Unit>({ offer(size = 2_599_999) }, { offer(digest = "\"sha256:${"0".repeat(64)}\"") })) {
            gitHub.wrong()
            load()
            assertEquals("The downloaded file is damaged. Try again." to "Try Again", says to button)
            assertFalse(file(app).exists())
            Updates.leave(app)
        }
        gitHub.offer()
        load()
        assertEquals("Install", button)
    }

    @Test fun aDownloadMayBreakOff() {
        gitHub.offer(half = true)
        ask()
        tap("Download (3 MB)")
        until("half of it is there") { Updates.step.more() == "1 of 3 MB" }
        gitHub.close()
        until("it is over") { button != "Cancel" }
        assertEquals("The download stopped. Try again." to "Try Again", says to button)
        assertFalse(file(app).exists())
        internet(false)
        tap("Try Again")
        until("it is over") { button != "Cancel" }
        assertEquals("There's no internet connection. Connect the phone and try again.", says)
    }

    @Test fun aDownloadCanBeStopped() {
        gitHub.offer(half = true)
        ask()
        tap("Download (3 MB)")
        until("half of it is there") { Updates.step.more() == "1 of 3 MB" }
        tap("Cancel")
        assertEquals("Version 99.0.0 is available." to "Download (3 MB)", says to button)
        gitHub.go.countDown()
        endRuns()
        assertEquals("Download (3 MB)", button)
        assertFalse(file(app).exists())
        assertEquals(emptyList(), sessions)
        gitHub.offer()
        tap("Download (3 MB)")
        until("it is there") { button == "Install" }
    }

    @Test fun thereMustBeRoomForIt() {
        gitHub.offer(size = 100_000_000_000_000)
        ask()
        tap("Download (100000000 MB)")
        assertEquals("There isn't enough space on the phone. Free up 300000000 MB and try again." to "Try Again", says to button)
        assertEquals(1, gitHub.asked.size, "nothing was loaded")
    }

    /** The app may have ended in the middle of it. */
    @Test fun whatIsLeftOfAnOldOneIsThrownAway() {
        file(app).writeText("half of it")
        app.onCreate()
        assertFalse(file(app).exists())
    }

    // ---- What Android says ----

    private val question = Intent("android.content.pm.action.CONFIRM_INSTALL").setPackage("com.android.packageinstaller")

    @Test fun androidsQuestionOpensOnlyInFront() {
        gitHub.offer()
        load()
        endRuns()
        answer(app, PackageInstaller.STATUS_PENDING_USER_ACTION, page = question)
        assertNull(Updates.question, "nothing opens from the background")
        val first = sessions.single().sessionId
        app.inFront = true
        tap("Install")
        endRuns()
        assertNotEquals(first, sessions.single().sessionId)
        answer(app, PackageInstaller.STATUS_PENDING_USER_ACTION, page = question, session = first)
        assertNull(Updates.question, "that was the one before")
        answer(app, PackageInstaller.STATUS_PENDING_USER_ACTION, page = question)
        assertEquals(question.action, Updates.question?.action)
        assertEquals("Install", button, "in case it is closed without an answer")
    }

    @Test fun aNoLeavesTheFileThere() {
        gitHub.offer()
        load()
        endRuns()
        answer(app, PackageInstaller.STATUS_FAILURE_ABORTED, "INSTALL_FAILED_ABORTED: User rejected permissions")
        assertEquals("The update wasn't installed. You can try again at any time." to "Try Again", says to button)
        Updates.leave(app)
        assertEquals("Try Again", button)
        tap("Try Again")
        assertEquals("Install", button)
        endRuns()
        assertEquals(3, gitHub.asked.size, "it isn't loaded again")
        file(app).delete() // Android empties the cache when it needs the space
        tap("Install")
        assertEquals("Downloading version 99.0.0…", says)
        until("it is there again") { button == "Install" }
    }

    @Test fun androidMayRefuseIt() {
        val said = mapOf(
            (PackageInstaller.STATUS_FAILURE_CONFLICT to "INSTALL_FAILED_UPDATE_INCOMPATIBLE: Existing package com.tuvin.pixelautomations signatures do not match newer version; ignoring!") to
                "Android can't update this copy of Cuelet, because it was signed with another key. Export your shortcuts, uninstall Cuelet and install the new version from the download page.",
            (PackageInstaller.STATUS_FAILURE_ABORTED to "INSTALL_FAILED_VERIFICATION_FAILURE: Install not allowed") to
                "Google Play Protect or another protection of the phone stopped the update. You can also get it from the download page.",
            (PackageInstaller.STATUS_FAILURE_INVALID to "INSTALL_PARSE_FAILED_NOT_APK") to "Android couldn't install the update. You can also get it from the download page.",
        )
        gitHub.offer()
        for ((what, words) in said) {
            load()
            endRuns()
            answer(app, what.first, what.second)
            assertEquals(words, says)
            assertFalse(file(app).exists())
            tap("Open Download Page")
            assertEquals("https://github.com/DogT1/cuelet/releases/latest", shadowOf(app).nextStartedActivity?.dataString)
            assertEquals(words, says, "to be read again")
            Updates.leave(app)
        }
        load()
        endRuns()
        answer(app, PackageInstaller.STATUS_FAILURE_STORAGE, "INSTALL_FAILED_INSUFFICIENT_STORAGE")
        assertEquals("There isn't enough space on the phone. Free up 9 MB and try again." to "Try Again", says to button)
        assertTrue(file(app).exists())
    }
}

/** The same in both designs, on the app's own pages. */
class UpdatesPageTest : Touches() {
    private val gitHub = GitHub()

    @After fun forget() {
        gitHub.forget(app)
        I18n.set(app, AppLanguage.SYSTEM)
        ThemeSettings.set(app, ThemeMode.SYSTEM)
    }

    private fun tap(words: String) {
        touch(onScreen(words))
        pass(800)
    }

    private fun lookAndLoad(classic: Boolean) {
        gitHub.offer(half = true)
        ThemeSettings.setClassic(app, classic)
        start(Action.Vibrate(), count = 1)
        tap("Settings")
        assertEquals(emptyList(), gitHub.asked, "it asks nobody before it is told to")
        touch(onScreen("Check for Updates"))
        until("the answer") { find("Version 99.0.0 is available.") != null }
        pass(800)
        assertNotNull(find("Download (3 MB)"))
        // The second one doesn't stop what the first one began.
        twice(onScreen("Download (3 MB)"))
        until("half of it is there") { find("1 of 3 MB") != null }

        back()
        assertNull(find("1 of 3 MB"))
        tap("Settings")
        assertNotNull(find("1 of 3 MB"), "it went on")
        resize(700)
        ThemeSettings.set(app, ThemeMode.DARK)
        I18n.set(app, AppLanguage.HEBREW)
        pass(800)
        assertNotNull(find("הורדת גרסה 99.0.0…"), "${words()}")
        I18n.set(app, AppLanguage.ENGLISH)
        ThemeSettings.setClassic(app, !classic)
        pass(1_600)
        assertNotNull(find("1 of 3 MB"), "in the other design, too")
        assertEquals(3, gitHub.asked.size, "and nothing began anew")

        gitHub.go.countDown()
        until("it is there") { find("Install") != null }
        endRuns()
        while (shadowOf(app).nextStartedActivity != null) continue
        val question = Intent("android.content.pm.action.CONFIRM_INSTALL").setPackage("com.android.packageinstaller")
        answer(app, PackageInstaller.STATUS_PENDING_USER_ACTION, page = question)
        pass(100)
        assertEquals(question.action, shadowOf(app).nextStartedActivity?.action)
        assertNull(shadowOf(app).nextStartedActivity, "only once")
    }

    @Test fun theNewDesignLeadsToTheDownload() = lookAndLoad(classic = false)
    @Test fun theClassicDesignLeadsToTheDownload() = lookAndLoad(classic = true)

    /** The next time it may no longer be true. */
    @Test fun anOldAnswerIsForgotten() {
        gitHub.replies["/latest"] = GitHub.Reply("200 OK", ANSWER.toByteArray())
        ThemeSettings.setClassic(app, true)
        start(Action.Vibrate(), count = 1)
        tap("Settings")
        touch(onScreen("Check for Updates"))
        val newest = "You have the newest version (${BuildConfig.VERSION_NAME})."
        until("the answer") { find(newest) != null }
        back()
        tap("Settings")
        assertNull(find(newest))
        assertNotNull(find("Check for Updates"))
    }
}
