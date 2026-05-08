package com.example.firstcc.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.firstcc.data.local.entity.DiaryEntryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DiaryEntryDao {

    @Query("SELECT * FROM diary_entries ORDER BY date DESC")
    fun getAllEntries(): Flow<List<DiaryEntryEntity>>

    @Query("SELECT * FROM diary_entries WHERE date = :date LIMIT 1")
    suspend fun getEntryByDate(date: String): DiaryEntryEntity?

    @Query("SELECT * FROM diary_entries WHERE id = :id LIMIT 1")
    fun getEntryById(id: Long): Flow<DiaryEntryEntity?>

    @Query("""
        SELECT * FROM diary_entries
        WHERE content LIKE '%' || :query || '%'
           OR rawCallSummary LIKE '%' || :query || '%'
           OR rawNotesSummary LIKE '%' || :query || '%'
           OR rawCalendarSummary LIKE '%' || :query || '%'
        ORDER BY date DESC
    """)
    fun searchEntries(query: String): Flow<List<DiaryEntryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntry(entry: DiaryEntryEntity): Long

    @Update
    suspend fun updateEntry(entry: DiaryEntryEntity)

    @Query("DELETE FROM diary_entries WHERE id = :id")
    suspend fun deleteEntry(id: Long)

    @Query("SELECT date FROM diary_entries ORDER BY date DESC LIMIT 1")
    suspend fun getLatestDate(): String?
}
