package dev.ygkali.vocalchat.chat

import android.content.Context
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import dev.ygkali.vocalchat.asr.AudioPump
import java.io.File

/**
 * M4 语音条转文字：把录音文件（M4A/AAC）解码成 16k PCM，喂给 sherpa-onnx SenseVoice 一次性解码。
 * 与通话页不同——这里输入是文件不是麦克风流，直接走 OfflineRecognizer。
 */
object VoiceTranscriber {

    /** 阻塞解码；失败抛异常或返回空串，由调用方决定降级。 */
    fun decodeM4aToText(context: Context, path: String, modelDirPath: String, tokensPath: String): String? {
        val dir = File(modelDirPath)
        val model = dir.listFiles()?.firstOrNull {
            it.name == "model.int8.onnx" || it.name == "model.onnx"
        } ?: return null
        val tokens = tokensPath.takeIf { it.isNotBlank() }?.let(::File)
            ?: dir.listFiles()?.firstOrNull { it.name == "tokens.txt" } ?: return null

        val samples = decodeToPcm16k(path) ?: return null
        val recognizer = OfflineRecognizer(
            assetManager = null,
            config = OfflineRecognizerConfig(
                featConfig = FeatureConfig(),
                modelConfig = OfflineModelConfig(
                    senseVoice = OfflineSenseVoiceModelConfig(
                        model = model.absolutePath,
                        language = "",
                        useInverseTextNormalization = true,
                    ),
                    tokens = tokens.absolutePath,
                ),
            ),
        )
        try {
            val stream = recognizer.createStream()
            stream.acceptWaveform(samples, AudioPump.SAMPLE_RATE)
            recognizer.decode(stream)
            val text = recognizer.getResult(stream).text.trim()
            stream.release()
            return text.ifBlank { null }
        } finally {
            recognizer.release()
        }
    }

    /** M4A/AAC → FloatArray(16k mono)，MediaExtractor+MediaCodec 硬解。失败返回 null。 */
    private fun decodeToPcm16k(path: String): FloatArray? = try {
        dev.ygkali.vocalchat.asr.AudioFileDecoder.decodeTo16kMono(path)
    } catch (t: Throwable) {
        null
    }
}