package dev.ygkali.vocalchat.chat


import java.io.File

/**
 * M3 接线层：把 StudioViewModel 里已有的 LLM 配置喂给 ChatViewModel，
 * 并提供录音/播放/记忆提炼实例。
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
        // M5 任务 B：注入长期记忆提炼器（本地模型优先，云端兜底），每次调用取最新配置
        chat.memoryExtractor = LlmMemoryExtractor { Triple(chat.llmUrl, chat.llmKey, chat.llmModel) }
        // M8a：注入聊天语音回复合成器（personaId → 已导入的模型 → 默认参考音频 → 合成）；未导入音色返回 null 静默跳过
        chat.replySynth = { personaId, text, speed ->
            val model = studio.models.firstOrNull { it.id == personaId }
            if (model == null) null else studio.synthesizeReply(model, text, speed)
        }
    }
}