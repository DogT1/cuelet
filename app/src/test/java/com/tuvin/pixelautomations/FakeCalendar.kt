package com.tuvin.pixelautomations

import android.Manifest
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/** The calendars of a phone, with invented events in them. It answers as Android's own storage does. */
class FakeCalendar : ContentProvider() {
    companion object {
        const val WORK = 1L
        const val FAMILY = 2L
        const val HOLIDAYS = 3L
        const val HIDDEN = 4L

        private val calendars = mutableListOf<Map<String, Any?>>()
        val events = mutableListOf<Map<String, Any?>>()

        /** The storage isn't ready, as right after a start of the phone. */
        @Volatile var broken = false
        private val app: App get() = ApplicationProvider.getApplicationContext()

        fun install(allowed: Boolean = true) {
            broken = false
            calendars.clear()
            events.clear()
            calendar(WORK, "Work")
            calendar(FAMILY, "Family", access = Calendars.CAL_ACCESS_EDITOR)
            calendar(HOLIDAYS, "Holidays", access = Calendars.CAL_ACCESS_READ)
            calendar(HIDDEN, "Old", shown = 0)
            Robolectric.buildContentProvider(FakeCalendar::class.java).create("com.android.calendar")
            allow(allowed)
        }

        fun allow(it: Boolean) = shadowOf(app).run { if (it) grantPermissions(Manifest.permission.READ_CALENDAR) else denyPermissions(Manifest.permission.READ_CALENDAR) }

        fun calendar(id: Long, name: String, access: Int = Calendars.CAL_ACCESS_OWNER, shown: Int = 1, account: String = "me@example.com") {
            calendars += mapOf(
                Calendars._ID to id, Calendars.CALENDAR_DISPLAY_NAME to name, Calendars.CALENDAR_ACCESS_LEVEL to access, Calendars.VISIBLE to shown, Calendars.SYNC_EVENTS to 1,
                Calendars.ACCOUNT_NAME to account,
            )
            changed()
        }

        /** A phone on which nobody uses a calendar. */
        fun none() = calendars.clear()

        /** Android's own storage tells it to those who listen, whatever it was. */
        private fun changed() = app.contentResolver.notifyChange(CalendarContract.CONTENT_URI, null)

        /** Most events have no status, and those of one's own calendar no answer. [series]: this is one time of an event that repeats. */
        fun event(
            id: Long, title: String?, from: Long, to: Long, place: String? = null, calendar: Long = WORK, allDay: Boolean = false, free: Boolean = false,
            declined: Boolean = false, cancelled: Boolean = false, series: Boolean = false, originalId: Long? = null, originalFrom: Long? = null,
        ) {
            events += mapOf(
                Instances.EVENT_ID to id, Instances.TITLE to title, Instances.BEGIN to from, Instances.END to to, Instances.EVENT_LOCATION to place, Instances.CALENDAR_ID to calendar,
                Instances.ALL_DAY to if (allDay) 1 else 0, Instances.AVAILABILITY to if (free) Events.AVAILABILITY_FREE else Events.AVAILABILITY_BUSY,
                Instances.STATUS to if (cancelled) Events.STATUS_CANCELED else null,
                Instances.SELF_ATTENDEE_STATUS to if (declined) Attendees.ATTENDEE_STATUS_DECLINED else Attendees.ATTENDEE_STATUS_NONE,
                Instances.RRULE to if (series) "FREQ=DAILY" else null, Instances.ORIGINAL_ID to originalId, Instances.ORIGINAL_INSTANCE_TIME to originalFrom,
            )
            changed()
        }
    }

    override fun onCreate() = true

    override fun query(uri: Uri, columns: Array<String>?, where: String?, values: Array<String>?, order: String?): Cursor {
        check(!broken) { "the storage isn't ready" }
        val rows = when (uri.pathSegments[0]) {
            "calendars" -> calendars
            else -> uri.pathSegments.takeLast(2).map(String::toLong).let { (from, to) -> events.filter { it[Instances.BEGIN] as Long <= to && it[Instances.END] as Long >= from } }
        }
        return MatrixCursor(columns!!).apply { rows.toList().forEach { row -> addRow(columns.map { row[it] }) } }
    }

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = error("Cuelet changes nothing there")
    override fun delete(uri: Uri, where: String?, values: Array<String>?): Int = error("Cuelet changes nothing there")
    override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<String>?): Int = error("Cuelet changes nothing there")
}
