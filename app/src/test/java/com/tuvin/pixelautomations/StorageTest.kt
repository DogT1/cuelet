package com.tuvin.pixelautomations

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.AppDb
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.AutomationJson
import com.tuvin.pixelautomations.model.AutomationRepository
import com.tuvin.pixelautomations.model.AutomationRow
import com.tuvin.pixelautomations.model.Trigger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class StorageTest {
    private lateinit var db: AppDb
    private lateinit var repo: AutomationRepository

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDb::class.java)
            .allowMainThreadQueries().build()
        repo = AutomationRepository(db)
    }

    @After fun tearDown() = db.close()

    @Test fun saveUpdateDelete() = runTest {
        val id = repo.save(Automation(trigger = Trigger.Charger(true), actions = listOf(Action.ShowNotification("Plugged in"))))
        assertEquals(Trigger.Charger(true), repo.get(id)?.trigger)

        repo.save(repo.get(id)!!.copy(enabled = false, name = "Charging"))
        val updated = repo.automations.first().single()
        assertEquals(id, updated.id)
        assertEquals(false, updated.enabled)
        assertEquals("Charging", updated.name)

        repo.delete(id)
        assertNull(repo.get(id))
    }

    /** The engine and an open page may both want to change something about it. */
    @Test fun whatIsChangedIsWhatIsSavedNow() = runTest {
        val id = repo.save(Automation(name = "New", trigger = Trigger.Manual, actions = emptyList()))
        assertEquals(true, repo.change(id) { it.copy(enabled = false) })
        assertEquals(true, repo.change(id) { it.copy(name = "Newer") })
        assertEquals("Newer" to false, repo.get(id)!!.run { name to enabled })
        assertEquals(false, repo.change(id) { null }, "nothing to do")
        repo.delete(id)
        assertEquals(false, repo.change(id) { it.copy(name = "Newest") })
        assertEquals(emptyList(), repo.all(), "it is gone")
    }

    /** Undo can come for one that is back already. */
    @Test fun whatIsStillThereIsNotRestored() = runTest {
        val id = repo.save(Automation(name = "New", trigger = Trigger.Manual, actions = emptyList()))
        repo.restore(repo.get(id)!!.copy(name = "Old"))
        assertEquals(listOf("New"), repo.all().map { it.name })
        repo.delete(id)
        repo.restore(Automation(id, "Old", trigger = Trigger.Manual, actions = emptyList()))
        assertEquals(listOf(id to "Old"), repo.all().map { it.id to it.name })
    }

    /** A keyboard can leave half an emoji behind. In the database it would swallow the quotation mark after it. */
    @Test fun halfAnEmojiDoesNoHarm() = runTest {
        suspend fun saved(name: String) = repo.get(repo.save(Automation(name = name, trigger = Trigger.Manual, actions = emptyList())))?.name
        assertEquals("Sun ?", saved("Sun \uD83D"))
        assertEquals("Sun ?", saved("Sun \uDF1E"))
        assertEquals("Sun \uD83C\uDF1E", saved("Sun \uD83C\uDF1E"))
        assertEquals(3, repo.all().size)
    }

    /** Versions before 0.2.0 stored it as it was, and after that the app closed at every start. */
    @Test fun halfAnEmojiFromAnOlderVersionCanBeRead() = runTest {
        suspend fun stored(name: String) {
            val json = AutomationJson.encode(Automation(name = "NAME", trigger = Trigger.Manual, actions = listOf(Action.Vibrate())))
            db.automations().insert(AutomationRow(json = json.replace("NAME", name)))
        }
        for (name in listOf("Sun \uD83D", "Sun \uDF1E", "Turtle \uD83D\uDC22")) stored(name)
        assertEquals(listOf("Sun", "Sun", "Turtle"), repo.all().map { it.name.substringBefore(' ') })
        assertEquals("Turtle \uD83D\uDC22", repo.all().last().name, "a whole one stays")
        repo.all().forEach { repo.save(it) }
        assertEquals("Sun ?", repo.all().first().name)
    }
}
