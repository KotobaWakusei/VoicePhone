package dev.ygkali.vocalchat.model.gptsovits

data class PromptEmbeddings(
    val globalEmbedding: FloatTensorData,
    val advancedGlobalEmbedding: FloatTensorData,
)
