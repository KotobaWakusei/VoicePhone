package dev.ygkali.voicephone.asr

/** Streaming ASR contract shared by the local (sherpa-onnx) and cloud engines. */
interface AsrEngine : AutoCloseable {
    /** Begin capturing the microphone and emitting partial/final results. */
    fun start()

    /** Stop capture. Any pending utterance is finalized through [Callback.onResult] first. */
    fun stop()

    val isRunning: Boolean

    interface Callback {
        /** Called repeatedly while an utterance is being spoken; may be empty. */
        fun onPartial(text: String) {}

        /** Called once per finalized utterance (endpoint or [AsrEngine.stop]). */
        fun onResult(text: String)

        fun onError(message: String)
    }
}
