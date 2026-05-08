package com.example.firstcc.domain.model

import java.time.LocalDate
import java.time.Instant

data class DiaryEntry(
    val id: Long = 0,
    val date: LocalDate,
    val content: String,
    val rawCallSummary: String? = null,
    val rawNotesSummary: String? = null,
    val rawCalendarSummary: String? = null,
    val createdAt: Instant = Instant.now(),
    val updatedAt: Instant = Instant.now()
)
