package dev.ygkali.vocalchat.chat

/**
 * M3 聊天层数据契约（Lead 定稿，M3 各模块共同依据，勿改动字段名）。
 */

/** 一条聊天消息：text 与 voicePath 二选一（语音消息 voicePath 非空）。 */
data class ChatMessage(
    val id: String,
    val sessionId: String,
    val senderId: String,          // "me" = 用户，否则为角色 id
    val isMine: Boolean,
    val text: String?,             // 文本内容；语音消息可为 null 或转录稿
    val voicePath: String?,        // 本地 wav/amr 路径（语音条）
    val voiceDurationSec: Int,     // 语音条时长
    val timestamp: Long,           // epoch ms
    val emotion: String? = null,   // M5：情感标签（Emotion.raw，如 HAPPY）；null = 无/普通
    val imageUri: String? = null   // M7c：图片消息（云端 VL）本地图片路径；null = 非图片消息
)

/** 角色人设卡（内置三角色 seed：miku / len / rin）。 */
data class CharacterPersona(
    val id: String,
    val name: String,              // 显示名（初音未来 / 镜音连 / 镜音铃）
    val colorHex: Long,            // 主题色 ARGB，如 0xFF26C6DA
    val systemPrompt: String,      // 人设 system prompt（性格/口头禅/称呼）
    val greeting: String,          // 首句问候
    val voiceId: String = ""       // M17：绑定的音色 id（StudioVoice.id，StudioStore 里用户自建/官方音色）；空 = 跟随全局选中音色
)

/** 会话：单聊（1 角色）或群聊（多角色）。 */
data class Session(
    val id: String,
    val title: String,
    val isGroup: Boolean,
    val characterIds: List<String>,
    val summary: String = "",       // M19：已折叠的「前情提要」（超出窗口的旧对话要点）；空 = 尚无
    val summarizedCount: Int = 0    // M19：已折入 summary 的旧消息条数（增量摘要游标）
)

/** 对话生成引擎：由接线层提供（包 LlmClient + 人设 prompt），ViewModel 只依赖此接口。 */
fun interface ReplyEngine {
    suspend fun reply(persona: CharacterPersona, history: List<ChatMessage>, userText: String): String
}
