package com.example.firstcc.domain.model

import java.time.Instant

data class Note(
    val id: Long,
    val title: String?,
    val content: String,
    val createdAt: Instant
)
