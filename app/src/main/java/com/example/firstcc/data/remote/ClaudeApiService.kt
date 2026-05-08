package com.example.firstcc.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.logging.HttpLoggingInterceptor
import java.time.LocalDate
import java.util.concurrent.TimeUnit

class ClaudeApiService(private val apiKey: String) {

    private val json = Json { ignoreUnknownKeys = true }

    private val client = OkHttpClient.Builder()
        .addInterceptor(HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        })
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    @Serializable
    private data class MessageRequest(
        val model: String,
        val max_tokens: Int,
        val messages: List<Message>,
        val system: String? = null
    )

    @Serializable
    private data class Message(val role: String, val content: String)

    @Serializable
    private data class MessageResponse(val content: List<ContentBlock>)

    @Serializable
    private data class ContentBlock(val type: String, val text: String = "")

    suspend fun generateDiaryEntry(
        date: LocalDate,
        callDescriptions: List<String>,
        notes: List<String>,
        calendarEvents: List<String>
    ): String = withContext(Dispatchers.IO) {
        val userPrompt = buildPrompt(date, callDescriptions, notes, calendarEvents)

        val requestBody = json.encodeToString(
            MessageRequest(
                model = "claude-sonnet-4-6",
                max_tokens = 1024,
                system = "你是一个帮助用户整理个人日记的助手。根据用户提供的当天信息，用第一人称写一篇自然流畅的日记。语言简洁真实，2-4段，不要加标题。",
                messages = listOf(Message(role = "user", content = userPrompt))
            )
        )

        val request = Request.Builder()
            .url("https://api.anthropic.com/v1/messages")
            .addHeader("x-api-key", apiKey)
            .addHeader("anthropic-version", "2023-06-01")
            .addHeader("content-type", "application/json")
            .post(requestBody.toRequestBody("application/json".toMediaType()))
            .build()

        val response = client.newCall(request).execute()
        if (!response.isSuccessful) {
            throw Exception("Claude API 请求失败: ${response.code} ${response.body?.string()}")
        }

        val responseBody = response.body?.string()
            ?: throw Exception("Claude API 返回空响应")

        val parsed = json.decodeFromString<MessageResponse>(responseBody)
        parsed.content.firstOrNull { it.type == "text" }?.text
            ?: throw Exception("Claude API 响应中没有文本内容")
    }

    private fun buildPrompt(
        date: LocalDate,
        callDescriptions: List<String>,
        notes: List<String>,
        calendarEvents: List<String>
    ): String {
        val sb = StringBuilder()
        sb.appendLine("日期：$date")
        sb.appendLine()

        if (callDescriptions.isNotEmpty()) {
            sb.appendLine("【通话记录】")
            callDescriptions.forEach { sb.appendLine("- $it") }
            sb.appendLine()
        }

        if (calendarEvents.isNotEmpty()) {
            sb.appendLine("【日历事件】")
            calendarEvents.forEach { sb.appendLine("- $it") }
            sb.appendLine()
        }

        if (notes.isNotEmpty()) {
            sb.appendLine("【笔记内容】")
            notes.forEach { sb.appendLine(it) }
            sb.appendLine()
        }

        if (callDescriptions.isEmpty() && calendarEvents.isEmpty() && notes.isEmpty()) {
            sb.appendLine("今天没有记录任何通话、日历事件或笔记。")
        }

        sb.appendLine("请根据以上信息，帮我写一篇当天的日记。")
        return sb.toString()
    }
}
