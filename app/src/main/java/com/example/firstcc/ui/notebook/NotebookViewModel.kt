package com.example.firstcc.ui.notebook

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.firstcc.data.repository.DiaryRepository
import com.example.firstcc.domain.model.DiaryEntry
import com.example.firstcc.domain.usecase.SearchDiaryUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class NotebookViewModel @Inject constructor(
    private val searchDiaryUseCase: SearchDiaryUseCase,
    private val diaryRepository: DiaryRepository
) : ViewModel() {

    val searchQuery = MutableStateFlow("")

    val entries: StateFlow<List<DiaryEntry>> = searchQuery
        .debounce(300)
        .flatMapLatest { query -> searchDiaryUseCase(query) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }
}
