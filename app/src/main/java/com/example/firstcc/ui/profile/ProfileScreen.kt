package com.example.firstcc.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(viewModel: ProfileViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsState()
    val savedApiKey by viewModel.apiKey.collectAsState()
    val savedEmail by viewModel.userEmail.collectAsState()

    var apiKeyInput by rememberSaveable(savedApiKey) { mutableStateOf(savedApiKey) }
    var emailInput by rememberSaveable(savedEmail) { mutableStateOf(savedEmail) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.message) {
        if (uiState.message.isNotEmpty()) {
            snackbarHostState.showSnackbar(uiState.message)
            viewModel.clearMessage()
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("我的") }) },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("账号信息", style = MaterialTheme.typography.titleMedium)

            OutlinedTextField(
                value = emailInput,
                onValueChange = { emailInput = it },
                label = { Text("邮箱") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            Button(
                onClick = { viewModel.saveEmail(emailInput) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("保存邮箱")
            }

            HorizontalDivider()

            Text("DeepSeek API 设置", style = MaterialTheme.typography.titleMedium)
            Text(
                "在 platform.deepseek.com 获取 API Key",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = apiKeyInput,
                onValueChange = { apiKeyInput = it },
                label = { Text("DeepSeek API Key") },
                modifier = Modifier.fillMaxWidth(),
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                placeholder = { Text("sk-...") }
            )

            Button(
                onClick = { viewModel.saveApiKey(apiKeyInput) },
                enabled = apiKeyInput.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("保存 API Key")
            }

            HorizontalDivider()

            Text("本地语音识别（Whisper）", style = MaterialTheme.typography.titleMedium)
            Text(
                "使用 Whisper medium 模型在本地识别录音，无需联网。首次使用需下载模型文件（约 600MB，建议 WiFi 环境）。识别速度约为录音时长的 1-3 倍。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Button(
                onClick = { viewModel.downloadWhisperModel() },
                enabled = !uiState.isDownloadingModel,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (uiState.isDownloadingModel) {
                    CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp))
                }
                Text(if (uiState.isDownloadingModel) "下载中..." else "下载 Whisper 语音模型")
            }
        }
    }
}
