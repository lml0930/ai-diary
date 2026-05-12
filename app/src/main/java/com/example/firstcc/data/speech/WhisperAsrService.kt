package com.example.firstcc.data.speech

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "WhisperAsr"
private const val MODEL_DIR_NAME = "whisper-medium"
private const val TARGET_SAMPLE_RATE = 16000

// 模型文件从 hf-mirror.com 下载（国内可访问的 HuggingFace 镜像）
private const val MODEL_BASE_URL =
    "https://hf-mirror.com/csukuangfj/sherpa-onnx-whisper-medium/resolve/main"
private val MODEL_FILES = listOf(
    "medium-encoder.int8.onnx",
    "medium-decoder.int8.onnx",
    "medium-tokens.txt"
)

@Singleton
class WhisperAsrService @Inject constructor(
    @ApplicationContext private val context: Context
) {
    @Volatile private var recognizer: OfflineRecognizer? = null
    @Volatile private var isLoading = false

    private val modelDir get() = File(context.filesDir, MODEL_DIR_NAME)

    suspend fun ensureModel(onLog: (String) -> Unit = {}): Boolean {
        if (recognizer != null) return true
        if (isLoading) {
            onLog("模型加载中，请稍候...")
            return false
        }
        if (!modelDir.exists() || MODEL_FILES.any { !File(modelDir, it).exists() }) {
            onLog("Whisper 模型未下载，请在「我的」页面点击「下载语音模型」")
            return false
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                isLoading = true
                onLog("正在加载 Whisper medium 模型...")
                recognizer = buildRecognizer()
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

    private fun buildRecognizer(): OfflineRecognizer {
        val dir = modelDir.absolutePath
        val config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = TARGET_SAMPLE_RATE, featureDim = 80),
            modelConfig = OfflineModelConfig(
                whisper = OfflineWhisperModelConfig(
                    encoder = "$dir/medium-encoder.int8.onnx",
                    decoder = "$dir/medium-decoder.int8.onnx",
                    language = "zh",
                    task = "transcribe"
                ),
                tokens = "$dir/medium-tokens.txt",
                numThreads = 2,
                debug = false
            )
        )
        return OfflineRecognizer(config)
    }

    suspend fun transcribeFile(filePath: String, onLog: (String) -> Unit = {}): String? {
        val rec = recognizer ?: run {
            if (!ensureModel(onLog)) return null
            recognizer ?: return null
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                onLog("    解码音频: ${filePath.substringAfterLast("/")}")
                val samples = decodeToFloatSamples(filePath)
                if (samples == null) {
                    onLog("    音频解码失败")
                    return@runCatching null
                }
                onLog("    开始识别（${samples.size / TARGET_SAMPLE_RATE} 秒音频）...")
                val stream = rec.createStream()
                stream.acceptWaveform(samples, TARGET_SAMPLE_RATE)
                rec.decode(stream)
                val text = rec.getResult(stream).text.trim()
                stream.release()
                onLog("    识别完成 (${text.length} 字)")
                text.takeIf { it.isNotBlank() }
            }.onFailure {
                Log.e(TAG, "转写失败: ${it.message}", it)
                onLog("    转写异常: ${it.message}")
            }.getOrNull()
        }
    }

    // 用 MediaExtractor + MediaCodec 解码音频为 16kHz 单声道 FloatArray
    private fun decodeToFloatSamples(inputPath: String): FloatArray? {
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

            val pcmChunks = mutableListOf<ByteArray>()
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
                    val chunk = ByteArray(bufferInfo.size)
                    buf.get(chunk)
                    codec.releaseOutputBuffer(outIdx, false)
                    pcmChunks.add(chunk)
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        sawEOS = true
                    }
                }
            }
            codec.stop()
            codec.release()

            // 合并所有 PCM 块，转换为 16kHz 单声道 FloatArray
            val allPcm = ByteArray(pcmChunks.sumOf { it.size })
            var offset = 0
            for (chunk in pcmChunks) {
                chunk.copyInto(allPcm, offset)
                offset += chunk.size
            }
            convertToFloatSamples(allPcm, srcSampleRate, srcChannels)
        }.onFailure {
            Log.e(TAG, "解码失败: ${it.message}", it)
        }.also {
            extractor.release()
        }.getOrNull()
    }

    // 16-bit PCM → 单声道混音 → 重采样到 16kHz → FloatArray（归一化到 [-1, 1]）
    private fun convertToFloatSamples(src: ByteArray, srcRate: Int, srcChannels: Int): FloatArray {
        val srcBuf = ByteBuffer.wrap(src).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val monoLen = src.size / 2 / srcChannels
        val mono = FloatArray(monoLen) { i ->
            var sum = 0L
            for (ch in 0 until srcChannels) sum += srcBuf.get(i * srcChannels + ch)
            (sum / srcChannels).toFloat() / 32768f
        }
        if (srcRate == TARGET_SAMPLE_RATE) return mono

        val ratio = srcRate.toDouble() / TARGET_SAMPLE_RATE
        val outLen = (monoLen / ratio).toInt()
        return FloatArray(outLen) { i ->
            val srcPos = i * ratio
            val idx = srcPos.toInt().coerceIn(0, monoLen - 2)
            val frac = (srcPos - idx).toFloat()
            mono[idx] * (1f - frac) + mono[idx + 1] * frac
        }
    }

    // 从 hf-mirror.com 下载模型文件
    suspend fun downloadModel(onProgress: (String) -> Unit): Boolean {
        if (MODEL_FILES.all { File(modelDir, it).exists() }) {
            onProgress("模型已存在，无需重新下载")
            recognizer?.let { it.release(); recognizer = null }
            return true
        }
        return withContext(Dispatchers.IO) {
            modelDir.mkdirs()
            runCatching {
                MODEL_FILES.forEachIndexed { idx, fileName ->
                    val outFile = File(modelDir, fileName)
                    if (outFile.exists()) {
                        onProgress("[${ idx + 1}/${MODEL_FILES.size}] $fileName 已存在，跳过")
                        return@forEachIndexed
                    }
                    onProgress("[${idx + 1}/${MODEL_FILES.size}] 下载 $fileName...")
                    val conn = URL("$MODEL_BASE_URL/$fileName").openConnection() as HttpURLConnection
                    conn.connectTimeout = 30_000
                    conn.readTimeout = 300_000
                    val total = conn.contentLengthLong
                    conn.inputStream.use { input ->
                        FileOutputStream(outFile).use { output ->
                            val buf = ByteArray(65536)
                            var downloaded = 0L
                            var n: Int
                            while (input.read(buf).also { n = it } >= 0) {
                                output.write(buf, 0, n)
                                downloaded += n
                                if (total > 0 && downloaded % (10 * 1024 * 1024) < 65536) {
                                    val pct = downloaded * 100 / total
                                    onProgress("[${idx + 1}/${MODEL_FILES.size}] $fileName $pct%")
                                }
                            }
                        }
                    }
                    onProgress("[${idx + 1}/${MODEL_FILES.size}] $fileName 下载完成")
                }
                onProgress("所有模型文件下载完成，下次转写时自动加载")
                true
            }.onFailure {
                Log.e(TAG, "下载失败: ${it.message}", it)
                onProgress("下载失败: ${it.message}")
                // 清理不完整的文件
                MODEL_FILES.forEach { File(modelDir, it).takeIf { f -> f.length() == 0L }?.delete() }
            }.getOrDefault(false)
        }
    }
}
