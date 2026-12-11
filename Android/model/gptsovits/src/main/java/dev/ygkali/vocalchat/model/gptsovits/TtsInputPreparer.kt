package dev.ygkali.vocalchat.model.gptsovits

import dev.ygkali.vocalchat.bridge.GenerationRequest

interface TtsInputPreparer {
    fun prepare(request: GenerationRequest): TtsPreparedInput
}
