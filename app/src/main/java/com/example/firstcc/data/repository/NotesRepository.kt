package com.example.firstcc.data.repository

import android.content.Context
import android.provider.MediaStore
import com.example.firstcc.domain.model.Note
import com.example.firstcc.util.mapToList
import com.example.firstcc.util.toDateRangeMillis
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NotesRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun getNotesForDate(date: LocalDate): List<Note> {
        val (startMillis, endMillis) = date.toDateRangeMillis()

        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.DATA,
            MediaStore.Files.FileColumns.DATE_MODIFIED
        )
        val selection = "(${MediaStore.Files.FileColumns.MIME_TYPE} = 'text/plain' " +
                "OR ${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE '%.txt' " +
                "OR ${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE '%.md') " +
                "AND ${MediaStore.Files.FileColumns.DATE_MODIFIED} >= ? " +
                "AND ${MediaStore.Files.FileColumns.DATE_MODIFIED} < ?"
        val selectionArgs = arrayOf(
            (startMillis / 1000).toString(),
            (endMillis / 1000).toString()
        )

        return context.contentResolver.query(
            MediaStore.Files.getContentUri("external"),
            projection,
            selection,
            selectionArgs,
            "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
            val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
            val dataIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATA)
            val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED)

            cursor.mapToList {
                val path = getString(dataIdx) ?: return@mapToList null
                val content = runCatching { File(path).readText() }.getOrNull()
                    ?.takeIf { it.isNotBlank() } ?: return@mapToList null
                Note(
                    id = getLong(idIdx),
                    title = getString(nameIdx),
                    content = content.take(2000),
                    createdAt = Instant.ofEpochSecond(getLong(dateIdx))
                )
            }.filterNotNull()
        } ?: emptyList()
    }
}
