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
        // M8a：注入聊天语音回复合成器；M17：先按 persona.voiceId 查角色绑定音色，
        // 绑定音色存在且能解析到模型则用它合成，否则回退旧的「模型默认参考音频」链路
        chat.replySynth = { personaId, text, speed ->
            val bound = chat.persona(personaId).voiceId
            val boundVoice = bound.takeIf { it.isNotBlank() }
                ?.let { id -> studio.voices.firstOrNull { it.id == id } }
            // 绑定音色先试合成一次；成功即用，失败/未绑定回退旧的「模型默认参考音频」链路
            val viaBound = boundVoice?.let { v -> studio.synthesizeReply(v, text, speed) }
            viaBound ?: studio.models.firstOrNull { it.id == personaId }
                ?.let { studio.synthesizeReply(it, text, speed) }
        }
    }
}