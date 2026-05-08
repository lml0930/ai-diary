package com.example.firstcc.ui.notebook

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.firstcc.data.repository.DiaryRepository
import com.example.firstcc.domain.model.DiaryEntry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class DiaryDetailViewModel @Inject constructor(
    private val diaryRepository: DiaryRepository
) : ViewModel() {

    private var _entry: StateFlow<DiaryEntry?>? = null

    fun getEntry(id: Long): StateFlow<DiaryEntry?> {
        return _entry ?: diaryRepository.getEntryById(id)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
            .also { _entry = it }
    }
}
