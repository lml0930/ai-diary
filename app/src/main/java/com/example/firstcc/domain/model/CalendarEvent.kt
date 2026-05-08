package com.example.firstcc.domain.model

import java.time.Instant

data class CalendarEvent(
    val id: Long,
    val title: String,
    val description: String?,
    val startTime: Instant,
    val endTime: Instant,
    val location: String?
)
