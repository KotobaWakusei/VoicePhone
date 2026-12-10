package dev.ygkali.voicephone.asr

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import dev.ygkali.voicephone.R
import dev.ygkali.voicephone.core.i18n.UiText
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Shared microphone pump for [AsrEngine] implementations. Captures 16 kHz mono PCM
 * on a worker thread and hands fixed-size float chunks to [onChunk]. Requires the
 * RECORD_AUDIO permission to be granted before [start].
 */
class AudioPump(private val context: Context, private val onChunk: (FloatArray) -> Unit) : AutoCloseable {
    private val running = AtomicBoolean(false)
    private var record: AudioRecord? = null
    private var thread: Thread? = null
    private val main = Handler(Looper.getMainLooper())

    companion object {
        const val SAMPLE_RATE = 16_000
        private const val CHUNK_FRAMES = 1_600 // 100 ms

        fun permissionMissing(context: Context): UiText =
            UiText(R.string.call_error_permission)

        fun hasPermission(context: Context): Boolean =
            context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun start(onError: (String) -> Unit): Boolean {
        if (running.get()) return true
        if (!hasPermission(context)) {
            onError(permissionMissing(context).resolve(context.resources))
            return false
        }
        val minBytes = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBytes <= 0) {
            onError("AudioRecord unavailable")
            return false
        }
        val audio = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC, SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBytes, CHUNK_FRAMES * 4),
            )
        } catch (error: Exception) {
            onError(error.message ?: "AudioRecord failed")
            return false
        }
        if (audio.state != AudioRecord.STATE_INITIALIZED) {
            audio.release()
            onError("AudioRecord not initialized")
            return false
        }
        record = audio
        running.set(true)
        audio.startRecording()
        thread = Thread({
            val pcm = ShortArray(CHUNK_FRAMES)
            val floats = FloatArray(CHUNK_FRAMES)
            try {
                while (running.get()) {
                    val count = audio.read(pcm, 0, pcm.size)
                    if (count <= 0) continue
                    for (index in 0 until count) floats[index] = pcm[index] / 32768f
                    onChunk(floats.copyOf(count))
                }
            } catch (error: Exception) {
                main.post { onError(error.message ?: "capture failed") }
            }
        }, "VoicePhone-AsrPump").also { it.start() }
        return true
    }

    fun stop() {
        if (!running.getAndSet(false)) return
        try { record?.stop() } catch (_: Exception) {}
        thread?.join(1_000)
        thread = null
        record?.release()
        record = null
    }

    override fun close() = stop()
}

/** Model layout shared by local engine settings. */
data class LocalAsrModelFiles(val modelDir: File, val tokensFile: File) {
    companion object {
        /** Resolve a user-provided model directory; tokens may live beside it or be set separately. */
        fun resolve(modelDirPath: String, tokensPath: String): LocalAsrModelFiles? {
            val dir = File(modelDirPath)
            if (!dir.isDirectory) return null
            val tokens = tokensPath.takeIf { it.isNotBlank() }?.let(::File)
                ?: dir.listFiles()?.firstOrNull { it.name == "tokens.txt" } ?: return null
            if (!tokens.isFile) return null
            return LocalAsrModelFiles(dir, tokens)
        }
    }
}
