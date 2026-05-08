package com.example.firstcc.domain.model

import java.time.Instant

data class CallRecording(
    val id: Long,
    val filePath: String,
    val contactName: String?,
    val phoneNumber: String?,
    val durationSeconds: Long,
    val timestamp: Instant
)
