package com.example.firstcc.domain.usecase

import com.example.firstcc.data.preferences.UserPreferences
import com.example.firstcc.data.remote.ClaudeApiService
import com.example.firstcc.data.repository.CalendarRepository
import com.example.firstcc.data.repository.CallRecordingRepository
import com.example.firstcc.data.repository.DiaryRepository
import com.example.firstcc.data.repository.NotesRepository
import com.example.firstcc.data.speech.WhisperAsrService
import com.example.firstcc.domain.model.DiaryEntry
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject

class ProcessDayUseCase @Inject constructor(
    private val callRepo: CallRecordingRepository,
    private val notesRepo: NotesRepository,
    private val calendarRepo: CalendarRepository,
    private val diaryRepo: DiaryRepository,
    private val userPrefs: UserPreferences,
    private val speechService: WhisperAsrService
) {
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val zone = ZoneId.systemDefault()

    suspend operator fun invoke(date: LocalDate, onLog: (String) -> Unit = {}): Result<DiaryEntry> = runCatching {
        val apiKey = userPrefs.apiKey.first()
        if (apiKey.isBlank()) throw IllegalStateException("请先在「我的」页面设置 DeepSeek API Key")

        // 并行读取三个数据源
        val (calls, notes, events) = coroutineScope {
            val c = async { callRepo.getCallsForDate(date, onLog) }
            val n = async { notesRepo.getNotesForDate(date) }
            val e = async { calendarRepo.getEventsForDate(date) }
            Triple(c.await(), n.await(), e.await())
        }

        val callsWithFile = calls.filter { it.filePath.isNotBlank() }
        onLog("通话 ${calls.size} 条，有录音 ${callsWithFile.size} 条，笔记 ${notes.size}，日历 ${events.size}")

        // 确保 Vosk 模型已加载，再串行转写（模型推理不适合并行，会 OOM）
        val transcriptions: Map<Long, String> = if (callsWithFile.isNotEmpty()) {
            val modelReady = speechService.ensureModel(onLog)
            if (modelReady) {
                onLog("开始本地语音转写 ${callsWithFile.size} 个录音...")
                val result = mutableMapOf<Long, String>()
                for (call in callsWithFile) {
                    val name = call.contactName?.takeIf { it.isNotBlank() } ?: call.phoneNumber ?: "未知"
                    onLog("  转写: $name")
                    val text = speechService.transcribeFile(call.filePath, onLog)
                    if (!text.isNullOrBlank()) {
                        onLog("  完成: $name (${text.length} 字)")
                        result[call.id] = text
                    } else {
                        onLog("  无结果: $name")
                    }
                }
                result
            } else {
                emptyMap()
            }
        } else {
            emptyMap()
        }

        // 格式化通话描述，id < 0 表示微信通话（无时长）
        val callDescriptions = calls.map { call ->
            val time = call.timestamp.atZone(zone).format(timeFormatter)
            val name = call.contactName?.takeIf { it.isNotBlank() } ?: call.phoneNumber ?: "未知号码"
            val base = if (call.id < 0) {
                "[$time] 与 $name 微信通话"
            } else {
                "[$time] 与 $name 通话，时长 ${formatDuration(call.durationSeconds)}"
            }
            val transcript = transcriptions[call.id]
            if (!transcript.isNullOrBlank()) "$base\n  录音内容：$transcript" else base
        }

        val noteTexts = notes.map { note ->
            val title = note.title?.takeIf { it.isNotBlank() }?.let { "《$it》\n" } ?: ""
            "$title${note.content}"
        }

        val eventDescriptions = events.map { event ->
            val start = event.startTime.atZone(zone).format(timeFormatter)
            val end = event.endTime.atZone(zone).format(timeFormatter)
            val loc = event.location?.takeIf { it.isNotBlank() }?.let { "（$it）" } ?: ""
            "[$start-$end] ${event.title}$loc${event.description?.let { "：$it" } ?: ""}"
        }

        onLog("调用 DeepSeek 生成日记...")
        val claudeService = ClaudeApiService(apiKey)
        val diaryContent = claudeService.generateDiaryEntry(
            date = date,
            callDescriptions = callDescriptions,
            notes = noteTexts,
            calendarEvents = eventDescriptions
        )
        onLog("日记生成完成（${diaryContent.length} 字）")

        val now = Instant.now()
        val entry = DiaryEntry(
            date = date,
            content = diaryContent,
            rawCallSummary = callDescriptions.joinToString("\n").takeIf { it.isNotBlank() },
            rawNotesSummary = noteTexts.joinToString("\n---\n").takeIf { it.isNotBlank() },
            rawCalendarSummary = eventDescriptions.joinToString("\n").takeIf { it.isNotBlank() },
            createdAt = now,
            updatedAt = now
        )
        diaryRepo.saveEntry(entry)
        entry
    }

    private fun formatDuration(seconds: Long): String {
        val m = seconds / 60
        val s = seconds % 60
        return if (m > 0) "${m}分${s}秒" else "${s}秒"
    }
}
