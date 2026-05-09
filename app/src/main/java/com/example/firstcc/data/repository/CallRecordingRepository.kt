package com.example.firstcc.data.repository

import android.content.Context
import android.provider.CallLog
import android.util.Log
import com.example.firstcc.domain.model.CallRecording
import com.example.firstcc.util.mapToList
import com.example.firstcc.util.toDateRangeMillis
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "CallRecordingRepo"
private val TIMESTAMP_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")

@Singleton
class CallRecordingRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val zone = ZoneId.systemDefault()

    fun getCallsForDate(date: LocalDate, onLog: (String) -> Unit = {}): List<CallRecording> {
        val (startMillis, endMillis) = date.toDateRangeMillis()

        val projection = arrayOf(
            CallLog.Calls._ID,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.NUMBER,
            CallLog.Calls.DURATION,
            CallLog.Calls.DATE
        )
        val selection = "${CallLog.Calls.DATE} >= ? AND ${CallLog.Calls.DATE} < ?"
        val selectionArgs = arrayOf(startMillis.toString(), endMillis.toString())

        val calls = context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            "${CallLog.Calls.DATE} ASC"
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(CallLog.Calls._ID)
            val nameIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.CACHED_NAME)
            val numIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
            val durIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.DURATION)
            val dateIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.DATE)
            cursor.mapToList {
                CallRecording(
                    id = getLong(idIdx),
                    filePath = "",
                    contactName = getString(nameIdx),
                    phoneNumber = getString(numIdx),
                    durationSeconds = getLong(durIdx),
                    timestamp = Instant.ofEpochMilli(getLong(dateIdx))
                )
            }
        } ?: emptyList()

        val phoneRecordings = findPhoneRecordingsForDate(date, onLog)
        onLog("电话录音文件 ${phoneRecordings.size} 个，通话记录 ${calls.size} 条")

        // 文件名有两种格式：
        //   号码(号码)_时间.mp3        → 括号前是号码
        //   联系人名(号码)_时间.mp3    → 括号内是号码
        // 统一取括号内的号码后7位作为匹配 key
        val audioFilesByPhone = phoneRecordings.associateBy { filePath ->
            val fileName = filePath.substringAfterLast("/")
            val key = if (fileName.contains("(") && fileName.contains(")")) {
                // 取括号内的内容（号码）
                fileName.substringAfter("(").substringBefore(")").filter { it.isDigit() }
            } else {
                // 无括号：取下划线前的数字
                fileName.substringBefore("_").filter { it.isDigit() }
            }
            key.takeLast(7)
        }

        val phoneCalls = calls.map { call ->
            val key = call.phoneNumber?.filter { it.isDigit() }?.takeLast(7) ?: ""
            val matchedFile = if (key.length >= 4) audioFilesByPhone[key] ?: "" else ""
            if (matchedFile.isNotEmpty()) {
                Log.d(TAG, "匹配成功: ${call.phoneNumber} -> ${matchedFile.substringAfterLast("/")}")
                onLog("  匹配: ${call.contactName ?: call.phoneNumber} -> ${matchedFile.substringAfterLast("/")}")
            } else {
                Log.d(TAG, "未匹配录音: ${call.phoneNumber} key=$key")
            }
            call.copy(filePath = matchedFile)
        }

        val wechatCalls = findWechatRecordingsForDate(date, onLog)
        onLog("微信录音 ${wechatCalls.size} 条")

        return (phoneCalls + wechatCalls).sortedBy { it.timestamp }
    }

    // 直接扫描文件系统，按文件名中的时间戳过滤当天录音
    // 格式：号码(号码)_yyyyMMddHHmmss.mp3 或 联系人名(号码)_yyyyMMddHHmmss.mp3
    private fun findPhoneRecordingsForDate(date: LocalDate, onLog: (String) -> Unit): List<String> {
        val dir = File("/sdcard/MIUI/sound_recorder/call_rec")
        if (!dir.exists()) {
            onLog("电话录音目录不存在: ${dir.path}")
            return emptyList()
        }

        val dayStart = date.atStartOfDay(zone).toInstant()
        val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant()

        return dir.listFiles()
            ?.filter { file ->
                val tsStr = file.nameWithoutExtension.substringAfterLast("_")
                val ts = runCatching {
                    LocalDateTime.parse(tsStr, TIMESTAMP_FMT).atZone(zone).toInstant()
                }.getOrNull() ?: return@filter false
                ts >= dayStart && ts < dayEnd
            }
            ?.map { it.absolutePath }
            ?: emptyList()
    }

    // 直接扫描 app_rec 目录，按文件名时间戳过滤当天微信通话录音
    // 格式：微信录音 {联系人名}_yyyyMMddHHmmss.aac
    //   或：微信录音 {手机号}{联系人名}_yyyyMMddHHmmss.aac
    private fun findWechatRecordingsForDate(date: LocalDate, onLog: (String) -> Unit): List<CallRecording> {
        val dir = File("/sdcard/MIUI/sound_recorder/app_rec")
        if (!dir.exists()) {
            onLog("微信录音目录不存在: ${dir.path}")
            return emptyList()
        }

        val dayStart = date.atStartOfDay(zone).toInstant()
        val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant()

        val results = mutableListOf<CallRecording>()
        var negativeId = -1L

        dir.listFiles()?.forEach { file ->
            val stem = file.nameWithoutExtension
            if (!stem.startsWith("微信录音")) return@forEach

            val tsStr = stem.substringAfterLast("_")
            val timestamp = runCatching {
                LocalDateTime.parse(tsStr, TIMESTAMP_FMT).atZone(zone).toInstant()
            }.getOrNull() ?: return@forEach

            if (timestamp < dayStart || timestamp >= dayEnd) return@forEach

            // 去掉"微信录音 "前缀和"_时间戳"后缀，剩下联系人名（可能带手机号前缀）
            val body = stem.removePrefix("微信录音").trim().substringBeforeLast("_")
            // 手机号：开头连续的7~15位数字
            val phoneMatch = Regex("""^(\d{7,15})""").find(body)
            val phoneNumber = phoneMatch?.value
            val contactName = body.removePrefix(phoneNumber ?: "").trim().takeIf { it.isNotBlank() }

            Log.d(TAG, "微信录音: $stem phone=$phoneNumber contact=$contactName")

            results += CallRecording(
                id = negativeId--,
                filePath = file.absolutePath,
                contactName = contactName,
                phoneNumber = phoneNumber,
                durationSeconds = 0L,
                timestamp = timestamp
            )
        }

        return results.sortedBy { it.timestamp }
    }
}
