package dev.ygkali.voicephone.call

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.media.MediaPlayer
import android.os.IBinder
import androidx.core.content.ContextCompat
import dev.ygkali.voicephone.VoiceBoxBackendService
import dev.ygkali.voicephone.api.InferResult
import dev.ygkali.voicephone.asr.AsrEngine
import dev.ygkali.voicephone.asr.CloudAsrEngine
import dev.ygkali.voicephone.asr.SherpaAsrEngine
import dev.ygkali.voicephone.bridge.ExecutionBackend
import dev.ygkali.voicephone.bridge.GenerationRequest
import dev.ygkali.voicephone.llm.LlmClient
import java.io.File
import java.util.concurrent.Executors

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

        enum class State { IDLE, LISTENING, THINKING, SPEAKING }
    }

    private var engine: AsrEngine? = null
    private val worker = Executors.newSingleThreadExecutor()
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    @Volatile var state = Listeners.State.IDLE
        private set
    private var player: MediaPlayer? = null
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
                LocalType.SENSEVOICE -> dev.ygkali.voicephone.asr.SenseVoiceAsrEngine.fromSettings(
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

    fun stopPlayback() {
        player?.let { if (it.isPlaying) it.stop(); it.release() }
        player = null
    }

    private fun onUtterance(text: String) {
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
        mainHandler.post { listeners.onTtsStart() }
        try {
            val generation = ttsRequestFactory(reply)
            val result = request(generation)
            when (result) {
                is InferResult.Success -> mainHandler.post { play(result.outputFile) }
                is InferResult.Error -> {
                    mainHandler.post { listeners.onError(result.message) }
                    mainHandler.post { listeners.onTtsDone(false) }
                }
                else -> {
                    mainHandler.post { listeners.onError("TTS unavailable") }
                    mainHandler.post { listeners.onTtsDone(false) }
                }
            }
        } catch (error: Exception) {
            mainHandler.post { listeners.onError(error.message ?: "TTS failed") }
            mainHandler.post { listeners.onTtsDone(false) }
        }
    }

    private fun play(file: File) {
        stopPlayback()
        val created = MediaPlayer()
        try {
            created.setDataSource(file.absolutePath)
            created.prepare()
            created.setOnCompletionListener {
                it.release()
                player = null
                mainHandler.post { listeners.onTtsDone(true) }
            }
            created.start()
            player = created
        } catch (error: Exception) {
            created.release()
            player = null
            listeners.onError(error.message ?: "playback failed")
            listeners.onTtsDone(false)
        }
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
