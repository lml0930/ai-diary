package com.example.firstcc.data.speech

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "VoskAsr"
private const val MODEL_NAME = "vosk-model-small-cn-0.22"
private const val MODEL_URL = "https://alphacephei.com/vosk/models/$MODEL_NAME.zip"
private const val TARGET_SAMPLE_RATE = 16000

@Singleton
class VoskAsrService @Inject constructor(
    @ApplicationContext private val context: Context
) {
    @Volatile private var model: Model? = null
    @Volatile private var isLoading = false

    suspend fun ensureModel(onLog: (String) -> Unit = {}): Boolean {
        if (model != null) return true
        if (isLoading) {
            onLog("模型加载中，请稍候...")
            return false
        }
        val modelDir = File(context.filesDir, MODEL_NAME)
        if (!modelDir.exists()) {
            onLog("中文模型未下载，请在「我的」页面点击「下载中文语音模型」")
            return false
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                isLoading = true
                onLog("正在加载 Vosk 中文模型...")
                model = Model(modelDir.absolutePath)
                onLog("模型加载完成")
                true
            }.onFailure {
                Log.e(TAG, "模型加载失败: ${it.message}", it)
                onLog("模型加载失败: ${it.message}")
            }.also {
                isLoading = false
            }.getOrDefault(false)
        }
    }

    suspend fun transcribeFile(filePath: String, onLog: (String) -> Unit = {}): String? {
        val m = model ?: run {
            if (!ensureModel(onLog)) return null
            model ?: return null
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                onLog("    解码音频: ${filePath.substringAfterLast("/")}")
                val pcmFile = decodeToPcm(filePath)
                if (pcmFile == null) {
                    onLog("    音频解码失败")
                    return@runCatching null
                }
                try {
                    onLog("    开始识别...")
                    val result = recognizePcm(m, pcmFile)
                    onLog("    识别完成 (${result?.length ?: 0} 字)")
                    result
                } finally {
                    pcmFile.delete()
                }
            }.onFailure {
                Log.e(TAG, "转写失败: ${it.message}", it)
                onLog("    转写异常: ${it.message}")
            }.getOrNull()
        }
    }

    // 用 MediaExtractor + MediaCodec 把 mp3/aac/m4a 解码为 16kHz 单声道 PCM
    private fun decodeToPcm(inputPath: String): File? {
        val extractor = MediaExtractor()
        return runCatching {
            extractor.setDataSource(inputPath)

            val trackIndex = (0 until extractor.trackCount).firstOrNull { i ->
                extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)
                    ?.startsWith("audio/") == true
            } ?: return null

            extractor.selectTrack(trackIndex)
            val format = extractor.getTrackFormat(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val srcSampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val srcChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            val codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val outFile = File(context.cacheDir, "vosk_pcm_${System.currentTimeMillis()}.raw")
            val fos = FileOutputStream(outFile)
            val bufferInfo = MediaCodec.BufferInfo()
            var sawEOS = false
            var inputDone = false

            while (!sawEOS) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(buf, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize,
                                extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                if (outIdx >= 0) {
                    val buf = codec.getOutputBuffer(outIdx)!!
                    val pcmData = ByteArray(bufferInfo.size)
                    buf.get(pcmData)
                    codec.releaseOutputBuffer(outIdx, false)
                    fos.write(convertPcm(pcmData, srcSampleRate, srcChannels))
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        sawEOS = true
                    }
                }
            }

            fos.close()
            codec.stop()
            codec.release()
            outFile
        }.onFailure {
            Log.e(TAG, "解码失败: ${it.message}", it)
        }.also {
            extractor.release()
        }.getOrNull()
    }

    // 多声道混音为单声道 + 线性插值重采样到 16kHz
    private fun convertPcm(src: ByteArray, srcRate: Int, srcChannels: Int): ByteArray {
        val srcBuf = ByteBuffer.wrap(src).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val monoSamples = src.size / 2 / srcChannels
        val mono = ShortArray(monoSamples) { i ->
            var sum = 0L
            for (ch in 0 until srcChannels) sum += srcBuf.get(i * srcChannels + ch)
            (sum / srcChannels).toShort()
        }
        if (srcRate == TARGET_SAMPLE_RATE) {
            val out = ByteArray(mono.size * 2)
            ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(mono)
            return out
        }
        val ratio = srcRate.toDouble() / TARGET_SAMPLE_RATE
        val outLen = (monoSamples / ratio).toInt()
        val out = ByteArray(outLen * 2)
        val outBuf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        for (i in 0 until outLen) {
            val srcPos = i * ratio
            val idx = srcPos.toInt().coerceIn(0, monoSamples - 2)
            val frac = srcPos - idx
            val sample = (mono[idx] * (1 - frac) + mono[idx + 1] * frac).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            outBuf.put(sample)
        }
        return out
    }

    private fun recognizePcm(m: Model, pcmFile: File): String? {
        val rec = Recognizer(m, TARGET_SAMPLE_RATE.toFloat())
        val buf = ByteArray(8192)
        pcmFile.inputStream().use { stream ->
            while (true) {
                val n = stream.read(buf)
                if (n < 0) break
                rec.acceptWaveForm(buf, n)
            }
        }
        val resultJson = rec.finalResult  // {"text": "识别结果"}
        rec.close()
        return Regex(""""text"\s*:\s*"([^"]*)"""")
            .find(resultJson)?.groupValues?.get(1)
            ?.trim()?.takeIf { it.isNotBlank() }
    }

    // 从 alphacephei 下载模型 zip 并解压到 filesDir
    suspend fun downloadModel(onProgress: (String) -> Unit): Boolean {
        val modelDir = File(context.filesDir, MODEL_NAME)
        if (modelDir.exists()) {
            onProgress("模型已存在，无需重新下载")
            // 重置已加载的模型，强制下次重新加载
            model?.close()
            model = null
            return true
        }
        return withContext(Dispatchers.IO) {
            val zipFile = File(context.cacheDir, "$MODEL_NAME.zip")
            runCatching {
                // 下载
                onProgress("正在下载中文模型（约 42MB）...")
                val conn = URL(MODEL_URL).openConnection() as HttpURLConnection
                conn.connectTimeout = 30_000
                conn.readTimeout = 120_000
                conn.inputStream.use { input ->
                    FileOutputStream(zipFile).use { output ->
                        val buf = ByteArray(8192)
                        var downloaded = 0L
                        var n: Int
                        while (input.read(buf).also { n = it } >= 0) {
                            output.write(buf, 0, n)
                            downloaded += n
                            if (downloaded % (1024 * 1024) < 8192) {
                                onProgress("下载中... ${downloaded / 1024 / 1024} MB")
                            }
                        }
                    }
                }
                onProgress("下载完成，正在解压...")

                // 解压
                modelDir.mkdirs()
                ZipInputStream(zipFile.inputStream()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        // zip 内路径形如 vosk-model-small-cn-0.22/am/final.mdl
                        // 去掉第一级目录前缀，解压到 modelDir
                        val relativePath = entry.name
                            .substringAfter("/")  // 去掉顶层目录名
                        if (relativePath.isNotEmpty()) {
                            val outFile = File(modelDir, relativePath)
                            if (entry.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { zis.copyTo(it) }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
                onProgress("模型安装完成，下次转写时自动加载")
                true
            }.onFailure {
                Log.e(TAG, "下载模型失败: ${it.message}", it)
                modelDir.deleteRecursively()
                onProgress("下载失败: ${it.message}")
            }.also {
                zipFile.delete()
            }.getOrDefault(false)
        }
    }
}
