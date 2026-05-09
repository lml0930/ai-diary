package com.example.firstcc.ui.notebook

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.firstcc.data.repository.DiaryRepository
import com.example.firstcc.domain.model.DiaryEntry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject

data class DiaryDetailUiState(
    val isEditing: Boolean = false,
    val isSaving: Boolean = false,
    val deleted: Boolean = false,
    val showDeleteConfirm: Boolean = false
)

@HiltViewModel
class DiaryDetailViewModel @Inject constructor(
    private val diaryRepository: DiaryRepository
) : ViewModel() {

    private var _entry: StateFlow<DiaryEntry?>? = null
    private val _uiState = MutableStateFlow(DiaryDetailUiState())
    val uiState: StateFlow<DiaryDetailUiState> = _uiState.asStateFlow()

    fun getEntry(id: Long): StateFlow<DiaryEntry?> {
        return _entry ?: diaryRepository.getEntryById(id)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
            .also { _entry = it }
    }

    fun startEditing() {
        _uiState.value = _uiState.value.copy(isEditing = true)
    }

    fun cancelEditing() {
        _uiState.value = _uiState.value.copy(isEditing = false)
    }

    fun saveEdit(entry: DiaryEntry, newContent: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSaving = true)
            diaryRepository.updateEntry(entry.copy(content = newContent, updatedAt = Instant.now()))
            _uiState.value = _uiState.value.copy(isSaving = false, isEditing = false)
        }
    }

    fun requestDelete() {
        _uiState.value = _uiState.value.copy(showDeleteConfirm = true)
    }

    fun cancelDelete() {
        _uiState.value = _uiState.value.copy(showDeleteConfirm = false)
    }

    fun confirmDelete(id: Long) {
        viewModelScope.launch {
            diaryRepository.deleteEntry(id)
            _uiState.value = _uiState.value.copy(deleted = true, showDeleteConfirm = false)
        }
    }
}
