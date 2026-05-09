package com.example.firstcc.data.repository

import com.example.firstcc.data.local.dao.DiaryEntryDao
import com.example.firstcc.data.local.entity.DiaryEntryEntity
import com.example.firstcc.domain.model.DiaryEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DiaryRepository @Inject constructor(
    private val dao: DiaryEntryDao
) {
    fun getAllEntries(): Flow<List<DiaryEntry>> =
        dao.getAllEntries().map { list -> list.map { it.toDomain() } }

    fun searchEntries(query: String): Flow<List<DiaryEntry>> =
        dao.searchEntries(query).map { list -> list.map { it.toDomain() } }

    suspend fun getEntryByDate(date: LocalDate): DiaryEntry? =
        dao.getEntryByDate(date.toString())?.toDomain()

    fun getEntryById(id: Long): Flow<DiaryEntry?> =
        dao.getEntryById(id).map { it?.toDomain() }

    suspend fun saveEntry(entry: DiaryEntry): Long {
        val entity = entry.toEntity()
        return dao.insertEntry(entity)
    }

    suspend fun updateEntry(entry: DiaryEntry) {
        dao.updateEntry(entry.toEntity())
    }

    suspend fun deleteEntry(id: Long) {
        dao.deleteEntry(id)
    }

    suspend fun getLatestDate(): LocalDate? =
        dao.getLatestDate()?.let { LocalDate.parse(it) }

    private fun DiaryEntryEntity.toDomain() = DiaryEntry(
        id = id,
        date = LocalDate.parse(date),
        content = content,
        rawCallSummary = rawCallSummary,
        rawNotesSummary = rawNotesSummary,
        rawCalendarSummary = rawCalendarSummary,
        createdAt = Instant.ofEpochMilli(createdAt),
        updatedAt = Instant.ofEpochMilli(updatedAt)
    )

    private fun DiaryEntry.toEntity() = DiaryEntryEntity(
        id = id,
        date = date.toString(),
        content = content,
        rawCallSummary = rawCallSummary,
        rawNotesSummary = rawNotesSummary,
        rawCalendarSummary = rawCalendarSummary,
        createdAt = createdAt.toEpochMilli(),
        updatedAt = updatedAt.toEpochMilli()
    )
}
