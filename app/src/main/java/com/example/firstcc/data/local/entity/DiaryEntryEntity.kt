package com.example.firstcc.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "diary_entries")
data class DiaryEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,           // ISO-8601 "2025-05-08"
    val content: String,        // AI 生成的日记正文
    val rawCallSummary: String?,
    val rawNotesSummary: String?,
    val rawCalendarSummary: String?,
    val createdAt: Long,        // epoch millis
    val updatedAt: Long
)
