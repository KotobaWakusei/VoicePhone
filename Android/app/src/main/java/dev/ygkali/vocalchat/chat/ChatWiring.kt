package dev.ygkali.vocalchat.chat


import java.io.File

/**
 * M3 接线层：把 StudioViewModel 里已有的 LLM 配置喂给 ChatViewModel，
 * 并提供录音/播放实例。
 */
object ChatWiring {
    /** 每次 ChatViewModel 创建时调用一次，注入共享配置与录音组件。 */
    fun bind(chat: ChatViewModel, studio: dev.ygkali.vocalchat.studio.StudioViewModel) {
        chat.llmUrl = studio.llmApiUrl
        chat.llmKey = studio.llmApiKey
        chat.llmModel = studio.llmModel
        val app = chat.getApplication<android.app.Application>()
        chat.voiceRecorder = ChatVoiceRecorder { File(app.filesDir, "chat_voices") }
        chat.voicePlayer = ChatVoicePlayer()
    }
}
