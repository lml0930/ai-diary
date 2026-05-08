package com.example.firstcc.data.repository

import android.content.Context
import android.provider.CalendarContract
import com.example.firstcc.domain.model.CalendarEvent
import com.example.firstcc.util.mapToList
import com.example.firstcc.util.toDateRangeMillis
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CalendarRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun getEventsForDate(date: LocalDate): List<CalendarEvent> {
        val (startMillis, endMillis) = date.toDateRangeMillis()

        val projection = arrayOf(
            CalendarContract.Events._ID,
            CalendarContract.Events.TITLE,
            CalendarContract.Events.DESCRIPTION,
            CalendarContract.Events.DTSTART,
            CalendarContract.Events.DTEND,
            CalendarContract.Events.EVENT_LOCATION
        )
        val selection = "${CalendarContract.Events.DTSTART} >= ? AND ${CalendarContract.Events.DTSTART} < ?"
        val selectionArgs = arrayOf(startMillis.toString(), endMillis.toString())

        return context.contentResolver.query(
            CalendarContract.Events.CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            "${CalendarContract.Events.DTSTART} ASC"
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(CalendarContract.Events._ID)
            val titleIdx = cursor.getColumnIndexOrThrow(CalendarContract.Events.TITLE)
            val descIdx = cursor.getColumnIndexOrThrow(CalendarContract.Events.DESCRIPTION)
            val startIdx = cursor.getColumnIndexOrThrow(CalendarContract.Events.DTSTART)
            val endIdx = cursor.getColumnIndexOrThrow(CalendarContract.Events.DTEND)
            val locIdx = cursor.getColumnIndexOrThrow(CalendarContract.Events.EVENT_LOCATION)

            cursor.mapToList {
                CalendarEvent(
                    id = getLong(idIdx),
                    title = getString(titleIdx) ?: "",
                    description = getString(descIdx),
                    startTime = Instant.ofEpochMilli(getLong(startIdx)),
                    endTime = Instant.ofEpochMilli(getLong(endIdx)),
                    location = getString(locIdx)
                )
            }
        } ?: emptyList()
    }
}
