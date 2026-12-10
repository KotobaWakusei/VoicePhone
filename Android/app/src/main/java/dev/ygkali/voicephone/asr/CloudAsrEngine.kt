package dev.ygkali.voicephone.asr

import android.content.Context
import android.os.Handler
import android.os.Looper
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Cloud ASR using any OpenAI-compatible /v1/audio/transcriptions endpoint
 * (multipart file + model). The mic is segmented into rolling windows; each
 * window is sent as one request and its transcript is emitted as a final
 * result. whisper-1 and most self-hosted equivalents are multilingual
 * (zh/ja/en included), so no language pinning is needed here.
 */
class CloudAsrEngine(
    private val context: Context,
    private val baseUrl: String,
    private val apiKey: String,
    private val model: String,
    private val callback: AsrEngine.Callback,
) : AsrEngine {
    private val running = AtomicBoolean(false)
    private var pump: AudioPump? = null
    private var worker: Thread? = null
    private val window = AtomicReference<FloatArray>(FloatArray(0))
    private val main = Handler(Looper.getMainLooper())
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    override val isRunning: Boolean get() = running.get()

    override fun start() {
        if (running.get()) return
        val audio = AudioPump(context, ::onChunk)
        pump = audio
        if (!audio.start(callback::onError)) return
        running.set(true)
        worker = Thread(::windowLoop, "VoicePhone-CloudAsr").also { it.start() }
    }

    override fun stop() {
        if (!running.getAndSet(false)) return
        pump?.stop()
        worker?.interrupt()
        worker?.join(2_000)
        worker = null
        window.set(EMPTY)
    }

    override fun close() = stop()

    private fun onChunk(chunk: FloatArray) {
        if (!running.get()) return
        window.updateAndGet { current ->
            val merged = current + chunk
            if (merged.size >= WINDOW_FRAMES) {
                submitWindow(merged)
                EMPTY
            } else merged
        }
    }

    private fun windowLoop() {
        // Drain windows that never reached full size when speech pauses briefly.
        var lastSubmit = 0L
        while (running.get()) {
            Thread.sleep(500)
            val current = window.get()
            val idleMs = System.currentTimeMillis() - lastSubmit
            if (current.size >= MIN_WINDOW_FRAMES && idleMs >= IDLE_FINALIZE_MS) {
                window.updateAndGet { existing -> if (existing === current) EMPTY else existing }
                submitWindow(current)
                lastSubmit = System.currentTimeMillis()
            }
        }
    }

    private fun submitWindow(samples: FloatArray) {
        try {
            val text = transcribe(samples) ?: return
            if (text.isNotBlank()) main.post { callback.onResult(text.trim()) }
        } catch (error: Exception) {
            main.post { callback.onError(error.message ?: "ASR request failed") }
        }
    }

    /** Blocking call; runs on the pump thread. Returns null when the window is too short. */
    private fun transcribe(samples: FloatArray): String? {
        if (samples.size < MIN_WINDOW_FRAMES) return null
        val pcm = ByteArray(samples.size * 2)
        for (index in samples.indices) {
            val value = (samples[index].coerceIn(-1f, 1f) * 32767f).toInt()
            pcm[index * 2] = (value and 0xff).toByte()
            pcm[index * 2 + 1] = ((value shr 8) and 0xff).toByte()
        }
        val wav = WavPcm16Writer.write(pcm)
        try {
            val fileBody = wav.asRequestBody("audio/wav".toMediaType())
            val body = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("file", "window.wav", fileBody)
                .addFormDataPart("model", model)
                .build()
            val request = Request.Builder()
                .url(transcriptionsUrl())
                .header("Authorization", "Bearer $apiKey")
                .post(body)
                .build()
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) error("ASR HTTP ${response.code}: ${text.take(200)}")
                return JSONObject(text).optString("text").orEmpty().trim()
            }
        } finally {
            wav.delete()
        }
    }

    private fun transcriptionsUrl(): String {
        val base = baseUrl.trimEnd('/')
        return if (base.endsWith("/v1")) "$base/audio/transcriptions" else "$base/v1/audio/transcriptions"
    }

    companion object {
        private const val WINDOW_FRAMES = AudioPump.SAMPLE_RATE * 8 // 8 s rolling window
        private const val MIN_WINDOW_FRAMES = AudioPump.SAMPLE_RATE / 2 // >=0.5 s
        private const val IDLE_FINALIZE_MS = 900L
        private val EMPTY = FloatArray(0)

        /** One-shot connectivity check used by the settings page test button. */
        fun testEndpoint(baseUrl: String, apiKey: String, model: String): String {
            val samples = FloatArray(AudioPump.SAMPLE_RATE / 2) // 0.5 s silence
            val engine = CloudAsrEngine(
                context = VoicePhoneContextHolder.context,
                baseUrl = baseUrl, apiKey = apiKey, model = model,
                callback = NoopCallback,
            )
            val text = engine.transcribe(samples)
            return text ?: ""
        }

        private val NoopCallback = object : AsrEngine.Callback {
            override fun onResult(text: String) {}
            override fun onError(message: String) {}
        }
    }
}

/** Minimal context holder so static helpers can reach application resources. */
object VoicePhoneContextHolder {
    @Volatile lateinit var context: Context

    fun init(appContext: Context) {
        if (!::context.isInitialized) context = appContext.applicationContext
    }
}

/** One-shot temp wav files for multipart upload. */
internal object WavPcm16Writer {
    fun write(pcm: ByteArray): File {
        val file = File.createTempFile("vp-asr-", ".wav")
        val sampleRate = AudioPump.SAMPLE_RATE
        val dataSize = pcm.size
        file.outputStream().use { output ->
            output.write("RIFF".toByteArray())
            output.writeLe(36 + dataSize)
            output.write("WAVE".toByteArray())
            output.write("fmt ".toByteArray())
            output.writeLe(16)
            output.writeShort(1) // PCM
            output.writeShort(1) // mono
            output.writeLe(sampleRate)
            output.writeLe(sampleRate * 2)
            output.writeShort(2)
            output.writeShort(16)
            output.write("data".toByteArray())
            output.writeLe(dataSize)
            output.write(pcm)
        }
        return file
    }

    private fun java.io.OutputStream.writeLe(value: Int) {
        write(value and 0xff); write((value shr 8) and 0xff)
        write((value shr 16) and 0xff); write((value shr 24) and 0xff)
    }

    private fun java.io.OutputStream.writeShort(value: Int) {
        write(value and 0xff); write((value shr 8) and 0xff)
    }
}
