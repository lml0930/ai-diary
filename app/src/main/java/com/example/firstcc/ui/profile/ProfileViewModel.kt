package com.example.firstcc.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.firstcc.data.preferences.UserPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProfileUiState(
    val isSaved: Boolean = false,
    val message: String = ""
)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val userPrefs: UserPreferences
) : ViewModel() {

    val apiKey: StateFlow<String> = userPrefs.apiKey
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val userEmail: StateFlow<String> = userPrefs.userEmail
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    private val _uiState = MutableStateFlow(ProfileUiState())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    fun saveApiKey(key: String) {
        viewModelScope.launch {
            userPrefs.saveApiKey(key.trim())
            _uiState.value = ProfileUiState(isSaved = true, message = "DeepSeek API Key 已保存")
        }
    }

    fun saveEmail(email: String) {
        viewModelScope.launch {
            userPrefs.saveUserEmail(email.trim())
        }
    }

    fun clearMessage() {
        _uiState.value = _uiState.value.copy(message = "")
    }
}
