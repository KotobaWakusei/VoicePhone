package dev.ygkali.vocalchat.chat

/**
 * M5 数据契约（Lead 定稿，M5 各模块共同依据，勿改动字段名）。
 */

/**
 * 长期记忆条目：由 LLM 从对话中提炼的「关于用户的稳定事实」。
 * 每个角色（personaId）独立维护一份记忆列表，跨会话共享该角色的视角。
 *
 * M9c 世界书机制：keywords 非空时为「触发式记忆」——仅当用户消息（及最近几条）
 * 命中任一关键词才注入 prompt；空列表 = 常驻记忆（总是注入）。
 */
data class MemoryEntry(
    val id: String,
    val text: String,          // 一句话事实，如「用户在准备考研」
    val timestamp: Long,       // epoch ms
    val keywords: List<String> = emptyList() // 触发关键词；空 = 常驻
)

/**
 * 记忆存储契约：实现类负责读写持久化（M5 用 JSON 文件，M9c 加 keywords）。
 */
interface MemoryStore {
    /** 读取某角色的全部长期记忆（按时间升序）。 */
    fun load(personaId: String): List<MemoryEntry>

    /** 追加一条记忆；返回去重后的全量列表（重复文本不追加）。 */
    fun add(personaId: String, text: String): List<MemoryEntry>

    /** M9c：追加带触发关键词的记忆；默认实现委托给无关键词版。 */
    fun add(personaId: String, text: String, keywords: List<String>): List<MemoryEntry> =
        add(personaId, text)

    /** 删除一条记忆。 */
    fun remove(personaId: String, memoryId: String)

    /** 清空某角色的记忆。 */
    fun clear(personaId: String)
}

/**
 * 记忆提炼契约：从一段对话中提炼值得长期记住的事实（可空 = 本次无可记）。
 */
fun interface MemoryExtractor {
    /** 提炼 0~N 条事实；实现方自行控制条数（建议 ≤3）。 */
    suspend fun extract(persona: CharacterPersona, recentMessages: List<ChatMessage>): List<String>
}
