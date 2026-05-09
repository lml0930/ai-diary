package com.example.firstcc.domain.usecase

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.time.LocalDate
import javax.inject.Inject

data class SyncProgress(
    val currentDate: LocalDate,
    val processed: Int,
    val total: Int,
    val error: String? = null
)

class SyncHistoricalDataUseCase @Inject constructor(
    private val processDayUseCase: ProcessDayUseCase
) {
    operator fun invoke(startDate: LocalDate, endDate: LocalDate, onLog: (String) -> Unit = {}): Flow<SyncProgress> = flow {
        val dates = generateSequence(startDate) { it.plusDays(1) }
            .takeWhile { !it.isAfter(endDate) }
            .toList()

        dates.forEachIndexed { index, date ->
            val result = processDayUseCase(date, onLog)
            emit(
                SyncProgress(
                    currentDate = date,
                    processed = index + 1,
                    total = dates.size,
                    error = result.exceptionOrNull()?.message
                )
            )
        }
    }
}
