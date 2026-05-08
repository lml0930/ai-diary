package com.example.firstcc.domain.usecase

import com.example.firstcc.data.preferences.UserPreferences
import com.example.firstcc.data.remote.ClaudeApiService
import com.example.firstcc.data.repository.CalendarRepository
import com.example.firstcc.data.repository.CallRecordingRepository
import com.example.firstcc.data.repository.DiaryRepository
import com.example.firstcc.data.repository.NotesRepository
import com.example.firstcc.domain.model.DiaryEntry
import kotlinx.coroutines.async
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
    private val userPrefs: UserPreferences
) {
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val zone = ZoneId.systemDefault()

    suspend operator fun invoke(date: LocalDate): Result<DiaryEntry> = runCatching {
        val apiKey = userPrefs.apiKey.first()
        if (apiKey.isBlank()) throw IllegalStateException("请先在「我的」页面设置 DeepSeek API Key")

        // 并行读取三个数据源
        val (calls, notes, events) = coroutineScope {
            val c = async { callRepo.getCallsForDate(date) }
            val n = async { notesRepo.getNotesForDate(date) }
            val e = async { calendarRepo.getEventsForDate(date) }
            Triple(c.await(), n.await(), e.await())
        }

        // 格式化为文本描述
        val callDescriptions = calls.map { call ->
            val time = call.timestamp.atZone(zone).format(timeFormatter)
            val name = call.contactName?.takeIf { it.isNotBlank() } ?: call.phoneNumber ?: "未知号码"
            val dur = formatDuration(call.durationSeconds)
            "[$time] 与 $name 通话，时长 $dur"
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

        val rawCallSummary = callDescriptions.joinToString("\n").takeIf { it.isNotBlank() }
        val rawNotesSummary = noteTexts.joinToString("\n---\n").takeIf { it.isNotBlank() }
        val rawCalendarSummary = eventDescriptions.joinToString("\n").takeIf { it.isNotBlank() }

        val claudeService = ClaudeApiService(apiKey)
        val diaryContent = claudeService.generateDiaryEntry(
            date = date,
            callDescriptions = callDescriptions,
            notes = noteTexts,
            calendarEvents = eventDescriptions
        )

        val now = Instant.now()
        val entry = DiaryEntry(
            date = date,
            content = diaryContent,
            rawCallSummary = rawCallSummary,
            rawNotesSummary = rawNotesSummary,
            rawCalendarSummary = rawCalendarSummary,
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
