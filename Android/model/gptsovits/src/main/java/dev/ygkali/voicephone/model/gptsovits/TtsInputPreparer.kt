package dev.ygkali.voicephone.model.gptsovits

import dev.ygkali.voicephone.bridge.GenerationRequest

interface TtsInputPreparer {
    fun prepare(request: GenerationRequest): TtsPreparedInput
}
