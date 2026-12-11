package dev.ygkali.vocalchat.call

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.IBinder
import androidx.core.content.ContextCompat
import dev.ygkali.vocalchat.VoiceBoxBackendService
import dev.ygkali.vocalchat.api.InferResult
import dev.ygkali.vocalchat.asr.AsrEngine
import dev.ygkali.vocalchat.asr.CloudAsrEngine
import dev.ygkali.vocalchat.asr.SherpaAsrEngine
import dev.ygkali.vocalchat.bridge.ExecutionBackend
import dev.ygkali.vocalchat.bridge.GenerationRequest
import dev.ygkali.vocalchat.llm.LlmClient
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * M1 call loop: user speech -> ASR text -> LLM reply -> existing TTS engine ->
 * MediaPlayer playback of the generated wav. Runs entirely inside the app
 * process; the TTS side is driven through the existing foreground service
 * binder (VoiceBoxBackendService.inferBlocking).
 */
class CallSession(
    private val context: Context,
    private val llmUrl: String,
    private val llmKey: String,
    private val llmModel: String,
    private val asrProvider: Provider,
    private val asrLocalType: LocalType,
    private val asrLocalModelDir: String,
    private val asrLocalTokensPath: String,
    private val asrCloudUrl: String,
    private val asrCloudKey: String,
    private val asrCloudModel: String,
    private val request: (GenerationRequest) -> InferResult,
    private val ttsRequestFactory: (String) -> GenerationRequest,
    private val listeners: Listeners,
) : AutoCloseable {
    enum class Provider { LOCAL, CLOUD }

    /** Under LOCAL: streaming zipformer vs whole-utterance SenseVoice. */
    enum class LocalType { STREAMING, SENSEVOICE }

    interface Listeners {
        fun onAsrPartial(text: String) {}
        fun onAsrFinal(text: String)
        fun onLlmReply(text: String)
        fun onTtsStart() {}
        fun onTtsDone(success: Boolean)
        fun onError(message: String)
        fun onStateChanged(state: State) {}
        fun onEnergy(level: Float) {}
        fun onUserBargeIn() {}

        enum class State { IDLE, LISTENING, THINKING, SPEAKING }
    }

    private var engine: AsrEngine? = null
    private val worker = Executors.newSingleThreadExecutor()
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    @Volatile var state = Listeners.State.IDLE
        private set
    @Volatile private var player: MediaPlayer? = null
    @Volatile private var muted = false
    @Volatile private var bargeInActive = false
    @Volatile private var bargeInRecord: AudioRecord? = null
    private val bargeInStopped = AtomicBoolean(true)
    private var bound: Boolean = false
    private var backendService: VoiceBoxBackendService? = null

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            backendService = (binder as VoiceBoxBackendService.LocalBinder).getService()
            bound = true
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            backendService = null
            bound = false
        }
    }

    fun start() {
        if (engine != null) return
        val callback = object : AsrEngine.Callback {
            override fun onPartial(text: String) {
                mainHandler.post { listeners.onAsrPartial(text) }
            }

            override fun onResult(text: String) {
                mainHandler.post { onUtterance(text) }
            }

            override fun onError(message: String) {
                mainHandler.post { listeners.onError(message) }
            }
        }
        val created: AsrEngine? = when (asrProvider) {
            Provider.LOCAL -> when (asrLocalType) {
                LocalType.SENSEVOICE -> dev.ygkali.vocalchat.asr.SenseVoiceAsrEngine.fromSettings(
                    context, asrLocalModelDir, asrLocalTokensPath, callback,
                )
                else -> SherpaAsrEngine.fromSettings(
                    context, asrLocalModelDir, asrLocalTokensPath, callback,
                )
            } ?: run {
                listeners.onError("Local ASR model not configured: $asrLocalModelDir")
                null
            }
            Provider.CLOUD -> CloudAsrEngine(
                context, asrCloudUrl, asrCloudKey, asrCloudModel, callback,
            )
        }
        engine = created ?: return
        setState(Listeners.State.LISTENING)
        created.start()
    }

    /** Stop listening without tearing the session down. */
    fun pauseListening() {
        engine?.stop()
        setState(Listeners.State.IDLE)
    }

    fun resumeListening() {
        engine?.let { engine = null; it.close() }
        start()
    }

    fun setMuted(value: Boolean) {
        muted = value
    }

    fun stopPlayback() {
        stopBargeInDetection()
        releasePlayer()
    }

    private fun releasePlayer() {
        player?.let {
            try {
                if (it.isPlaying) it.stop()
                it.release()
            } catch (_: Exception) {}
        }
        player = null
    }

    private fun onUtterance(text: String) {
        if (muted) return
        if (text.isBlank()) return
        listeners.onAsrFinal(text)
        setState(Listeners.State.THINKING)
        worker.execute {
            try {
                val reply = LlmClient(llmUrl, llmKey, llmModel)
                    .chat(listOf("system" to SYSTEM_PROMPT, "user" to text))
                mainHandler.post { listeners.onLlmReply(reply) }
                speak(reply)
            } catch (error: Exception) {
                mainHandler.post { listeners.onError(error.message ?: "LLM failed") }
                mainHandler.post { listeners.onTtsDone(false) }
            }
        }
    }

    private fun speak(reply: String) {
        val service = backendService
        if (service == null) {
            mainHandler.post { listeners.onError("TTS service not connected") }
            mainHandler.post { listeners.onTtsDone(false) }
            return
        }
        setState(Listeners.State.SPEAKING)
        try { engine?.stop() } catch (_: Exception) {}
        startBargeInDetection()
        mainHandler.post { listeners.onTtsStart() }
        try {
            val generation = ttsRequestFactory(reply)
            val result = request(generation)
            when (result) {
                is InferResult.Success -> mainHandler.post { play(result.outputFile) }
                is InferResult.Error -> {
                    mainHandler.post { listeners.onError(result.message) }
                    mainHandler.post { listeners.onTtsDone(false) }
                    onSpeakAborted()
                }
                else -> {
                    mainHandler.post { listeners.onError("TTS unavailable") }
                    mainHandler.post { listeners.onTtsDone(false) }
                    onSpeakAborted()
                }
            }
        } catch (error: Exception) {
            mainHandler.post { listeners.onError(error.message ?: "TTS failed") }
            mainHandler.post { listeners.onTtsDone(false) }
            onSpeakAborted()
        }
    }

    private fun play(file: File) {
        releasePlayer()
        val created = MediaPlayer()
        try {
            created.setDataSource(file.absolutePath)
            created.prepare()
            created.setOnCompletionListener {
                try { it.release() } catch (_: Exception) {}
                player = null
                mainHandler.post { listeners.onTtsDone(true) }
                stopBargeInDetection()
                resumeAfterPlayback()
            }
            created.start()
            player = created
        } catch (error: Exception) {
            try { created.release() } catch (_: Exception) {}
            player = null
            listeners.onError(error.message ?: "playback failed")
            listeners.onTtsDone(false)
            onSpeakAborted()
        }
    }

    private fun startBargeInDetection() {
        if (bargeInActive) return
        val record = try {
            val minBytes = AudioRecord.getMinBufferSize(
                BARGE_IN_SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
            )
            if (minBytes <= 0) return
            AudioRecord(
                MediaRecorder.AudioSource.MIC, BARGE_IN_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBytes, BARGE_IN_FRAME_SAMPLES * 2),
            )
        } catch (_: Exception) {
            return
        }
        try {
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                try { record.release() } catch (_: Exception) {}
                return
            }
            record.startRecording()
        } catch (_: Exception) {
            try { record.release() } catch (_: Exception) {}
            return
        }
        bargeInRecord = record
        bargeInStopped.set(false)
        bargeInActive = true
        Thread({ runBargeInLoop(record) }, "VocalChat-BargeIn").start()
    }

    private fun stopBargeInDetection() {
        bargeInActive = false
        if (!bargeInStopped.compareAndSet(false, true)) return
        val record = bargeInRecord
        bargeInRecord = null
        if (record != null) {
            try { record.stop() } catch (_: Exception) {}
            try { record.release() } catch (_: Exception) {}
        }
    }

    private fun runBargeInLoop(record: AudioRecord) {
        val samples = ShortArray(BARGE_IN_FRAME_SAMPLES)
        var loudFrames = 0
        var barged = false
        try {
            while (bargeInActive) {
                val count = try {
                    record.read(samples, 0, samples.size)
                } catch (_: Exception) {
                    break
                }
                if (count <= 0) continue
                var sum = 0.0
                for (index in 0 until count) {
                    val value = samples[index] / 32768f
                    sum += (value * value).toDouble()
                }
                val rms = Math.sqrt(sum / count.toDouble()).toFloat()
                mainHandler.post { listeners.onEnergy(rms) }

                if (!muted && rms > BARGE_IN_RMS_THRESHOLD) {
                    if (++loudFrames >= BARGE_IN_LOUD_FRAMES) {
                        barged = true
                        bargeInActive = false
                        break
                    }
                } else {
                    loudFrames = 0
                }
            }
        } finally {
            stopBargeInDetection()
        }
        if (barged) handleBargeIn()
    }

    private fun handleBargeIn() {
        stopPlayback()
        setState(Listeners.State.LISTENING)
        resumeListening()
        mainHandler.post { listeners.onUserBargeIn() }
    }

    private fun resumeAfterPlayback() {
        try {
            worker.execute {
                setState(Listeners.State.LISTENING)
                resumeListening()
            }
        } catch (_: Exception) {}
    }

    private fun onSpeakAborted() {
        stopBargeInDetection()
        resumeAfterPlayback()
    }

    private fun setState(next: Listeners.State) {
        state = next
        mainHandler.post { listeners.onStateChanged(next) }
    }

    override fun close() {
        engine?.close()
        engine = null
        stopPlayback()
        worker.shutdownNow()
        if (bound) {
            runCatching { context.unbindService(serviceConnection) }
            bound = false
        }
    }

    companion object {
        const val SYSTEM_PROMPT =
            "你是通话中的语音助手。用简短、口语化的中文回答，通常不超过两句话。"

        private const val BARGE_IN_SAMPLE_RATE = 16_000
        private const val BARGE_IN_FRAME_SAMPLES = 1_600
        private const val BARGE_IN_RMS_THRESHOLD = 0.08f
        private const val BARGE_IN_LOUD_FRAMES = 3

        /** Bind the foreground TTS service so [request] can run. Idempotent. */
        fun bindTtsService(context: Context, onReady: () -> Unit = {}): ServiceConnection {
            val connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                    onReady()
                }

                override fun onServiceDisconnected(name: ComponentName?) {}
            }
            ContextCompat.startForegroundService(
                context, VoiceBoxBackendService.serviceIntent(context),
            )
            context.bindService(
                VoiceBoxBackendService.serviceIntent(context), connection,
                Context.BIND_AUTO_CREATE,
            )
            return connection
        }
    }
}