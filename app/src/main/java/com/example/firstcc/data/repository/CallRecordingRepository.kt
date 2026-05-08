package com.example.firstcc.data.repository

import android.content.Context
import android.provider.CallLog
import android.provider.MediaStore
import com.example.firstcc.domain.model.CallRecording
import com.example.firstcc.util.mapToList
import com.example.firstcc.util.toDateRangeMillis
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CallRecordingRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun getCallsForDate(date: LocalDate): List<CallRecording> {
        val (startMillis, endMillis) = date.toDateRangeMillis()

        val projection = arrayOf(
            CallLog.Calls._ID,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.NUMBER,
            CallLog.Calls.DURATION,
            CallLog.Calls.DATE
        )
        val selection = "${CallLog.Calls.DATE} >= ? AND ${CallLog.Calls.DATE} < ?"
        val selectionArgs = arrayOf(startMillis.toString(), endMillis.toString())

        val calls = context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            "${CallLog.Calls.DATE} ASC"
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(CallLog.Calls._ID)
            val nameIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.CACHED_NAME)
            val numIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
            val durIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.DURATION)
            val dateIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.DATE)

            cursor.mapToList {
                CallRecording(
                    id = getLong(idIdx),
                    filePath = "",
                    contactName = getString(nameIdx),
                    phoneNumber = getString(numIdx),
                    durationSeconds = getLong(durIdx),
                    timestamp = Instant.ofEpochMilli(getLong(dateIdx))
                )
            }
        } ?: emptyList()

        // Build a map of last-7-digits → file path for O(1) matching
        val audioFilesByPhone = findCallRecordingFiles(date)
            .associateBy { file ->
                file.filter { it.isDigit() }.takeLast(7)
            }

        return calls.map { call ->
            val key = call.phoneNumber?.filter { it.isDigit() }?.takeLast(7) ?: ""
            val matchedFile = if (key.length >= 4) audioFilesByPhone[key] ?: "" else ""
            call.copy(filePath = matchedFile)
        }
    }

    private fun findCallRecordingFiles(date: LocalDate): List<String> {
        val (startMillis, endMillis) = date.toDateRangeMillis()

        val projection = arrayOf(MediaStore.Audio.Media.DATA)
        val selection = "(${MediaStore.Audio.Media.DISPLAY_NAME} LIKE 'call_%' " +
                "OR ${MediaStore.Audio.Media.DISPLAY_NAME} LIKE 'Record_%' " +
                "OR ${MediaStore.Audio.Media.DISPLAY_NAME} LIKE 'CALL_%') " +
                "AND ${MediaStore.Audio.Media.DATE_ADDED} >= ? " +
                "AND ${MediaStore.Audio.Media.DATE_ADDED} < ?"
        val selectionArgs = arrayOf(
            (startMillis / 1000).toString(),
            (endMillis / 1000).toString()
        )

        return context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            null
        )?.use { cursor ->
            val dataIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            cursor.mapToList { getString(dataIdx) ?: "" }.filter { it.isNotEmpty() }
        } ?: emptyList()
    }
}
