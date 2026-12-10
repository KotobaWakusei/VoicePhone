package dev.ygkali.voicephone.model.gptsovits

data class PromptEmbeddings(
    val globalEmbedding: FloatTensorData,
    val advancedGlobalEmbedding: FloatTensorData,
)
