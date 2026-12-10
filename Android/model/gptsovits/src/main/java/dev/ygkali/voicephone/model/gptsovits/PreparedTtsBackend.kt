package dev.ygkali.voicephone.model.gptsovits

interface PreparedTtsBackend {
    fun generatePrepared(input: TtsPreparedInput, maxDecoderSteps: Int = 500,
        options: SynthesisOptions = SynthesisOptions.Default): TtsGenerationResult
}
