package com.example.firstcc.util

import java.time.LocalDate
import java.time.ZoneId

fun LocalDate.toDateRangeMillis(): Pair<Long, Long> {
    val zone = ZoneId.systemDefault()
    val start = atStartOfDay(zone).toInstant().toEpochMilli()
    val end = plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    return start to end
}
