package com.example.firstcc.data.speech

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "XfyunAsr"

@Singleton
class XfyunAsrService @Inject constructor() {

    private val json = Json { ignoreUnknownKeys = true }

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    private val uploadUrl = "https://raasr.xfyun.cn/v2/api/upload"
    private val queryUrl  = "https://raasr.xfyun.cn/v2/api/getResult"

    suspend fun transcribeFile(
        filePath: String,
        appId: String,
        secretKey: String,
        onLog: (String) -> Unit = {}
    ): String? {
        if (filePath.isBlank() || appId.isBlank() || secretKey.isBlank()) return null
        val file = File(filePath)
        if (!file.exists()) {
            val msg = "录音文件不存在: $filePath"
            Log.w(TAG, msg)
            onLog("    错误: $msg")
            return null
        }

        onLog("    文件大小: ${file.length() / 1024} KB")

        return withContext(Dispatchers.IO) {
            runCatching {
                val orderId = uploadFile(file, appId, secretKey, onLog)
                if (orderId == null) {
                    return@runCatching null
                }
                onLog("    上传成功 orderId=$orderId，开始轮询...")
                pollResult(orderId, appId, secretKey, onLog)
            }.onFailure {
                val msg = "转写异常: ${it.message}"
                Log.e(TAG, msg, it)
                onLog("    异常: $msg")
            }.getOrNull()
        }
    }

    private fun buildSigna(appId: String, secretKey: String, ts: String): String {
        val md5Hex = MessageDigest.getInstance("MD5")
            .digest((appId + ts).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

        val hmac = javax.crypto.Mac.getInstance("HmacSHA1")
        hmac.init(javax.crypto.spec.SecretKeySpec(secretKey.toByteArray(Charsets.UTF_8), "HmacSHA1"))
        val hmacBytes = hmac.doFinal(md5Hex.toByteArray(Charsets.UTF_8))
        return android.util.Base64.encodeToString(hmacBytes, android.util.Base64.NO_WRAP)
    }

    private fun uploadFile(file: File, appId: String, secretKey: String, onLog: (String) -> Unit): String? {
        val ts    = (System.currentTimeMillis() / 1000).toString()
        val signa = buildSigna(appId, secretKey, ts)

        val url = buildString {
            append(uploadUrl)
            append("?appId=").append(appId)
            append("&ts=").append(ts)
            append("&signa=").append(URLEncoder.encode(signa, "UTF-8"))
            append("&fileName=").append(URLEncoder.encode(file.name, "UTF-8"))
            append("&fileSize=").append(file.length())
            append("&duration=200")
        }

        val request = Request.Builder()
            .url(url)
            .addHeader("Content-Type", "application/octet-stream")
            .post(file.readBytes().toRequestBody("application/octet-stream".toMediaType()))
            .build()

        val responseBody = client.newCall(request).execute().body?.string() ?: run {
            val msg = "upload 响应体为空"
            Log.e(TAG, msg)
            onLog("    错误: $msg")
            return null
        }
        Log.d(TAG, "upload 响应: $responseBody")
        onLog("    upload 响应: $responseBody")

        val root = json.parseToJsonElement(responseBody).jsonObject
        val code = root["code"]?.jsonPrimitive?.content
        if (code != "000000") {
            val desc = root["descInfo"]?.jsonPrimitive?.content ?: root["desc"]?.jsonPrimitive?.content ?: "无描述"
            val msg = "upload 失败 code=$code desc=$desc"
            Log.e(TAG, msg)
            onLog("    错误: $msg")
            return null
        }
        return root["content"]?.jsonObject?.get("orderId")?.jsonPrimitive?.content
    }

    private fun queryResult(orderId: String, appId: String, secretKey: String): Pair<String?, String> {
        val ts    = (System.currentTimeMillis() / 1000).toString()
        val signa = buildSigna(appId, secretKey, ts)

        val url = buildString {
            append(queryUrl)
            append("?appId=").append(appId)
            append("&ts=").append(ts)
            append("&signa=").append(URLEncoder.encode(signa, "UTF-8"))
            append("&orderId=").append(orderId)
            append("&resultType=transfer")
        }

        val request = Request.Builder().url(url).get().build()
        val responseBody = client.newCall(request).execute().body?.string()
            ?: return Pair(null, "响应体为空")
        Log.d(TAG, "getResult 响应: $responseBody")

        val root = json.parseToJsonElement(responseBody).jsonObject
        val code = root["code"]?.jsonPrimitive?.content
        if (code != "000000") {
            val desc = root["descInfo"]?.jsonPrimitive?.content ?: root["desc"]?.jsonPrimitive?.content ?: "无描述"
            return Pair(null, "getResult 失败 code=$code desc=$desc")
        }

        val content = root["content"]?.jsonObject
            ?: return Pair(null, "content 字段缺失")

        val status = content["orderInfo"]?.jsonObject?.get("status")?.jsonPrimitive?.content
        if (status == "-1") {
            val failType = content["orderInfo"]?.jsonObject?.get("failType")?.jsonPrimitive?.content
            return Pair("", "转写失败 failType=$failType")
        }
        if (status != "4") return Pair(null, "处理中 status=$status")  // null 表示继续轮询

        val orderResultStr = content["orderResult"]?.jsonPrimitive?.content
            ?: return Pair("", "orderResult 字段缺失")
        val text = parseOrderResult(orderResultStr)
        return Pair(text ?: "", "解析完成")
    }

    private fun parseOrderResult(orderResultStr: String): String? {
        return runCatching {
            val lattice = json.parseToJsonElement(orderResultStr)
                .jsonObject["lattice"]?.jsonArray ?: return null

            lattice.joinToString("") { segment ->
                segment.jsonObject["json_1best"]?.jsonPrimitive?.content
                    ?.let { parseOneBest(it) } ?: ""
            }.trim().takeIf { it.isNotBlank() }
        }.onFailure {
            Log.e(TAG, "解析 orderResult 失败: ${it.message}")
        }.getOrNull()
    }

    private fun parseOneBest(json1best: String): String {
        return runCatching {
            val st = json.parseToJsonElement(json1best).jsonObject["st"]?.jsonObject ?: return ""
            val rt = st["rt"]?.jsonArray ?: return ""
            rt.joinToString("") { rtItem ->
                rtItem.jsonObject["ws"]?.jsonArray?.joinToString("") { ws ->
                    ws.jsonObject["cw"]?.jsonArray
                        ?.firstOrNull()?.jsonObject?.get("w")?.jsonPrimitive?.content ?: ""
                } ?: ""
            }
        }.getOrDefault("")
    }

    private suspend fun pollResult(
        orderId: String,
        appId: String,
        secretKey: String,
        onLog: (String) -> Unit
    ): String? {
        repeat(60) { attempt ->
            delay(5000)
            val (result, msg) = queryResult(orderId, appId, secretKey)
            when {
                result == null -> Log.d(TAG, "轮询第 ${attempt + 1} 次：$msg")
                result.isEmpty() -> {
                    onLog("    转写失败: $msg")
                    return null
                }
                else -> return result
            }
        }
        val msg = "轮询超时 orderId=$orderId"
        Log.e(TAG, msg)
        onLog("    错误: $msg")
        return null
    }
}
