package dev.ygkali.voicephone.asr

import android.content.Context
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Local streaming ASR backed by a sherpa-onnx streaming zipformer transducer
 * package (zh/en bilingual or any multilingual variant). Model directory and
 * tokens.txt both come from settings, so switching to a ja-capable package is a
 * settings change, not a code change.
 */
class SherpaAsrEngine(
    private val context: Context,
    private val modelDir: File,
    private val tokensFile: File,
    private val callback: AsrEngine.Callback,
) : AsrEngine {
    private val running = AtomicBoolean(false)
    private var pump: AudioPump? = null
    private var recognizer: OnlineRecognizer? = null
    private var stream: OnlineStream? = null
    private var tailPaddingChunks = 0

    override val isRunning: Boolean get() = running.get()

    override fun start() {
        if (running.get()) return
        val engine = createRecognizer()
        if (engine == null) {
            callback.onError("ASR model files missing under ${modelDir.path}")
            return
        }
        recognizer = engine
        stream = engine.createStream()
        tailPaddingChunks = 0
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
        flushFinal()
        pump?.stop()
        close()
    }

    override fun close() {
        pump?.close()
        pump = null
        stream?.release()
        stream = null
        recognizer?.release()
        recognizer = null
    }

    private fun createRecognizer(): OnlineRecognizer? {
        fun firstFile(vararg names: String): String =
            modelDir.listFiles()?.firstOrNull { it.name in names }?.absolutePath.orEmpty()
        val encoder = firstFile("encoder-epoch-99-avg-1.onnx", "encoder-epoch-12-avg-2.onnx", "encoder.onnx")
        val decoder = firstFile("decoder-epoch-99-avg-1.onnx", "decoder-epoch-12-avg-2.onnx", "decoder.onnx")
        val joiner = firstFile("joiner-epoch-99-avg-1.onnx", "joiner-epoch-12-avg-2.onnx", "joiner.onnx")
        if (encoder.isEmpty() || decoder.isEmpty() || joiner.isEmpty()) return null
        return try {
            OnlineRecognizer(
                assetManager = null,
                config = OnlineRecognizerConfig(
                    featConfig = FeatureConfig(),
                    modelConfig = OnlineModelConfig(
                        transducer = OnlineTransducerModelConfig(encoder, decoder, joiner),
                        tokens = tokensFile.absolutePath,
                    ),
                    enableEndpoint = true,
                ),
            )
        } catch (error: Exception) {
            callback.onError(error.message ?: "ASR init failed")
            null
        }
    }

    private fun onChunk(chunk: FloatArray) {
        val engine = recognizer ?: return
        val active = stream ?: return
        if (!running.get()) return
        if (!engine.isReady(active)) {
            // Keep a bounded tail of silence so the model can drain between decodes.
            if (tailPaddingChunks > 0) {
                engine.decode(active)
                tailPaddingChunks--
            }
            return
        }
        tailPaddingChunks = TAIL_CHUNKS
        active.acceptWaveform(chunk, AudioPump.SAMPLE_RATE)
        engine.decode(active)
        val text = engine.getResult(active).text
        if (text.isNotBlank()) callback.onPartial(text)
        if (engine.isEndpoint(active)) {
            flushFinal()
            engine.reset(active)
            tailPaddingChunks = 0
        }
    }

    private fun flushFinal() {
        val engine = recognizer ?: return
        val active = stream ?: return
        val silence = FloatArray(AudioPump.SAMPLE_RATE / 10) // 100 ms tail
        repeat(TAIL_CHUNKS) {
            active.acceptWaveform(silence, AudioPump.SAMPLE_RATE)
            if (engine.isReady(active)) engine.decode(active)
        }
        val text = engine.getResult(active).text.trim()
        if (text.isNotBlank()) callback.onResult(text)
    }

    companion object {
        private const val TAIL_CHUNKS = 3 // ~300 ms of trailing frames

        fun fromSettings(context: Context, modelDirPath: String, tokensPath: String,
            callback: AsrEngine.Callback): SherpaAsrEngine? {
            val files = LocalAsrModelFiles.resolve(modelDirPath, tokensPath) ?: return null
            return SherpaAsrEngine(context, files.modelDir, files.tokensFile, callback)
        }
    }
}
