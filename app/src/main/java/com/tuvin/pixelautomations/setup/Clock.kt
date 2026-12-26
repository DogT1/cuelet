package com.tuvin.pixelautomations.setup

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Times as the phone shows them: 19:30 or 7:30 PM, whichever is picked in Android's settings. */
object Clock {
    var is24Hour by mutableStateOf(true)
        private set

    fun load(ctx: Context) {
        is24Hour = DateFormat.is24HourFormat(ctx)
    }

    /** For tests: pick the format without Android. */
    fun useForTest(hours24: Boolean) {
        is24Hour = hours24
    }

    fun text(hour: Int, minute: Int): String =
        if (is24Hour) "%02d:%02d".format(hour, minute)
        else apart(DateTimeFormatter.ofPattern("h:mm a", I18n.locale).format(LocalTime.MIN.plusMinutes(hour * 60L + minute))) // 24:00 is midnight, too

    fun text(minuteOfDay: Int): String = text(minuteOfDay / 60, minuteOfDay % 60)
}
