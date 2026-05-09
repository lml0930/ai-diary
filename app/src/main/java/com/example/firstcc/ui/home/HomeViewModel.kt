package com.example.firstcc.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.firstcc.domain.usecase.ProcessDayUseCase
import com.example.firstcc.domain.usecase.SyncHistoricalDataUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

private const val MAX_LOGS = 200

data class HomeUiState(
    val isProcessing: Boolean = false,
    val logs: List<String> = emptyList(),
    val syncStartDate: LocalDate = LocalDate.now().minusDays(7),
    val syncEndDate: LocalDate = LocalDate.now()
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val processDayUseCase: ProcessDayUseCase,
    private val syncHistoricalDataUseCase: SyncHistoricalDataUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    fun processToday() {
        startProcessing {
            addLog("开始处理今天的数据...")
            processDayUseCase(LocalDate.now(), ::addLog).fold(
                onSuccess = { addLog("今天的日记已生成完成") },
                onFailure = { addLog("错误：${it.message}") }
            )
        }
    }

    fun syncHistorical() {
        val state = _uiState.value
        startProcessing {
            addLog("开始导入历史数据：${state.syncStartDate} 至 ${state.syncEndDate}")
            syncHistoricalDataUseCase(state.syncStartDate, state.syncEndDate, ::addLog)
                .collect { progress ->
                    val status = if (progress.error != null) "失败：${progress.error}" else "完成"
                    addLog("[${progress.processed}/${progress.total}] ${progress.currentDate} $status")
                }
            addLog("历史数据导入完成")
        }
    }

    fun setSyncStartDate(date: LocalDate) {
        _uiState.value = _uiState.value.copy(syncStartDate = date)
    }

    fun setSyncEndDate(date: LocalDate) {
        _uiState.value = _uiState.value.copy(syncEndDate = date)
    }

    private fun startProcessing(block: suspend () -> Unit) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isProcessing = true, logs = emptyList())
            runCatching { block() }
            _uiState.value = _uiState.value.copy(isProcessing = false)
        }
    }

    private fun addLog(message: String) {
        val current = _uiState.value.logs
        val updated = if (current.size >= MAX_LOGS) current.drop(1) + message else current + message
        _uiState.value = _uiState.value.copy(logs = updated)
    }
}
