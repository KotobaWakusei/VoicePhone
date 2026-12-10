package dev.ygkali.voicephone.asr

import android.content.Context
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Local whole-utterance ASR backed by a sherpa-onnx SenseVoice package
 * (single model.int8.onnx / model.onnx + tokens.txt). Non-streaming: audio is
 * buffered while listening, then decoded in one shot on stop/finalize.
 * SenseVoice is multilingual (zh/ja/en/ko/yue) via its language token.
 */
class SenseVoiceAsrEngine(
    private val context: Context,
    private val modelDir: File,
    private val tokensFile: File,
    private val callback: AsrEngine.Callback,
) : AsrEngine {
    private val running = AtomicBoolean(false)
    private var pump: AudioPump? = null
    private var recognizer: OfflineRecognizer? = null
    private val buffer = ArrayDeque<FloatArray>()
    @Volatile private var buffered = 0

    override val isRunning: Boolean get() = running.get()

    override fun start() {
        if (running.get()) return
        val engine = createRecognizer()
        if (engine == null) {
            callback.onError("SenseVoice model files missing under ${modelDir.path}")
            return
        }
        recognizer = engine
        buffer.clear()
        buffered = 0
        val audio = AudioPump(context, ::onChunk)
        pump = audio
        if (!audio.start(callback::onError)) {
            close()
            return
        }
        running.set(true)
    }

    override fun stop() {
        if (!running.getAndSet(false)) return
        decodeBuffered()
        pump?.stop()
        close()
    }

    override fun close() {
        pump?.close()
        pump = null
        recognizer?.release()
        recognizer = null
        buffer.clear()
        buffered = 0
    }

    private fun createRecognizer(): OfflineRecognizer? {
        val model = modelDir.listFiles()?.firstOrNull {
            it.name == "model.int8.onnx" || it.name == "model.onnx"
        } ?: return null
        return try {
            OfflineRecognizer(
                assetManager = null,
                config = OfflineRecognizerConfig(
                    featConfig = FeatureConfig(),
                    modelConfig = OfflineModelConfig(
                        senseVoice = OfflineSenseVoiceModelConfig(
                            model = model.absolutePath,
                            language = "",
                            useInverseTextNormalization = true,
                        ),
                        tokens = tokensFile.absolutePath,
                    ),
                ),
            )
        } catch (error: Exception) {
            callback.onError(error.message ?: "SenseVoice init failed")
            null
        }
    }

    private fun onChunk(chunk: FloatArray) {
        if (!running.get()) return
        buffer.addLast(chunk)
        buffered += chunk.size
        if (buffered > MAX_BUFFER_SAMPLES) {
            // ~MAX_BUFFER_SECONDS cap: drop the oldest tail to bound memory.
            val overflow = buffered - MAX_BUFFER_SAMPLES
            var dropped = 0
            while (dropped < overflow && buffer.isNotEmpty()) {
                dropped += buffer.removeFirst().size
            }
            buffered -= dropped
        }
    }

    private fun decodeBuffered() {
        val engine = recognizer ?: return
        if (buffered <= 0) return
        val samples = FloatArray(buffered)
        var offset = 0
        for (chunk in buffer) {
            chunk.copyInto(samples, offset)
            offset += chunk.size
        }
        buffer.clear()
        buffered = 0
        try {
            val stream = engine.createStream()
            stream.acceptWaveform(samples, AudioPump.SAMPLE_RATE)
            engine.decode(stream)
            val text = engine.getResult(stream).text.trim()
            stream.release()
            if (text.isNotBlank()) callback.onResult(text)
        } catch (error: Exception) {
            callback.onError(error.message ?: "SenseVoice decode failed")
        }
    }

    companion object {
        private const val MAX_BUFFER_SECONDS = 30
        private const val MAX_BUFFER_SAMPLES = AudioPump.SAMPLE_RATE * MAX_BUFFER_SECONDS

        fun fromSettings(context: Context, modelDirPath: String, tokensPath: String,
            callback: AsrEngine.Callback): SenseVoiceAsrEngine? {
            val files = LocalAsrModelFiles.resolve(modelDirPath, tokensPath) ?: return null
            return SenseVoiceAsrEngine(context, files.modelDir, files.tokensFile, callback)
        }
    }
}
