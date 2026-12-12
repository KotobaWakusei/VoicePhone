package dev.ygkali.vocalchat.chat

import dev.ygkali.vocalchat.llm.LlmClient
import dev.ygkali.vocalchat.llm.LlmRuntime

/**
 * M5 记忆提炼实现（任务 B）：用 LLM 从最近一段对话里提炼
 * 「关于用户的稳定事实」（偏好/背景/重要经历），供长期记忆注入。
 *
 * 本地模型就绪时优先走 [LlmRuntime.chat]（单条 system+user），
 * 否则走云端 OpenAI 兼容接口 [LlmClient.chat]。
 * 本类不做 try-catch 兜底——异常统一抛出，由调用方（ChatViewModel）静默处理。
 */
class LlmMemoryExtractor(
    /** 返回 (llmUrl, llmKey, llmModel)，每次调用时取最新配置。 */
    private val chatConfig: () -> Triple<String, String, String>,
) : MemoryExtractor {

    override suspend fun extract(
        persona: CharacterPersona,
        recentMessages: List<ChatMessage>,
    ): List<String> {
        val dialog = buildDialogText(recentMessages)
        if (dialog.isBlank()) return emptyList()

        val raw: String = if (LlmRuntime.isModelReady()) {
            // 本地优先：单 system + 单 user
            LlmRuntime.chat(PROMPT, dialog) ?: throw IllegalStateException("本地推理返回空")
        } else {
            val (url, key, model) = chatConfig()
            LlmClient(url, key, model).chat(listOf("system" to PROMPT, "user" to dialog))
        }

        return parseFacts(raw)
    }

    /** 把最近消息拼成对话文本：[角色名/用户] 内容；语音条（无文本）跳过。 */
    private fun buildDialogText(messages: List<ChatMessage>): String =
        messages.filter { !it.text.isNullOrBlank() }
            .joinToString("\n") { m ->
                val who = if (m.isMine) "用户" else m.senderId
                "[$who] ${m.text!!.trim()}"
            }

    /** 按行拆分提炼结果，去空去重，最多 [MAX_FACTS] 条。 */
    private fun parseFacts(raw: String): List<String> =
        raw.lines()
            .map { it.trim()
                .removePrefix("-").removePrefix("·").removePrefix("*")
                .removePrefix("•").trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_FACTS)

    companion object {
        private const val MAX_FACTS = 3

        private val PROMPT = """
            你是对话记忆提炼器。请从用户与角色的对话中，提炼 0~3 条值得长期记住的「用户的稳定事实」：
            只记偏好、背景、重要经历（如“用户在准备考研”“用户养了一只叫小花的猫”“用户喜欢夜跑”）。
            不要记闲聊、情绪波动、一次性的临时安排；不要记角色（AI）自己的话。
            每条一句话，一行一条，不要编号，不要加引号或任何前后缀；没有值得记的就输出空。
        """.trimIndent()
    }
}
