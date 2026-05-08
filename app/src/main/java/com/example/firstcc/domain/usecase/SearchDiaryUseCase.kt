package com.example.firstcc.domain.usecase

import com.example.firstcc.data.repository.DiaryRepository
import com.example.firstcc.domain.model.DiaryEntry
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class SearchDiaryUseCase @Inject constructor(
    private val diaryRepo: DiaryRepository
) {
    operator fun invoke(query: String): Flow<List<DiaryEntry>> =
        if (query.isBlank()) diaryRepo.getAllEntries()
        else diaryRepo.searchEntries(query)
}
