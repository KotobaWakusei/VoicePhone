package dev.ygkali.vocalchat.chat

/**
 * 跨消息的全文搜索工具。
 *
 * 纯函数：不读写 IO、不产生副作用、不引入额外依赖，
 * 仅基于传入的数据结构在内存中完成匹配与排序。
 */
object ChatSearch {

    /**
     * 单条搜索命中结果。
     *
     * @property sessionId    命中消息所属会话的 id。
     * @property sessionTitle 命中消息所属会话的标题；按 [sessionId] 查不到对应 [Session] 时为「未知会话」。
     * @property text         命中消息的完整文本。
     * @property speakerName  说话者名称：本人消息为「我」，否则按 [senderId] 在 [CharacterPersona] 中解析 name，查不到时原样使用 senderId。
     * @property timestamp    命中消息的时间戳（毫秒）。
     * @property snippet      命中关键词所在片段：命中词首尾用「」包住，前后各约 12 个字符；上下文不足时就近取整。
     */
    data class Hit(
        val sessionId: String,
        val sessionTitle: String,
        val text: String,
        val speakerName: String,
        val timestamp: Long,
        val snippet: String,
    )

    /**
     * 在所有消息中做忽略大小写的全文搜索。
     *
     * 匹配规则：仅当 query 去首尾空白后非空才继续；一条消息满足以下任一条件即视为命中：
     * 1. 属于本人（[ChatMessage.isMine]）且文本非空；
     * 2. （任意发送者）文本包含关键词（忽略大小写 contains）。
     *
     * @param messages 待搜索的全部消息。
     * @param sessions 全部会话，用于把 [ChatMessage.sessionId] 解析成标题。
     * @param personas 全部角色，用于把 [ChatMessage.senderId] 解析成显示名。
     * @param query    搜索关键词；只做首尾空白裁剪，裁剪后为空则返回空列表。
     * @return 按 [ChatMessage.timestamp] 降序排列的命中结果，最多 50 条。
     */
    fun search(
        messages: List<ChatMessage>,
        sessions: List<Session>,
        personas: List<CharacterPersona>,
        query: String,
    ): List<Hit> {
        val keyword = query.trim()
        if (keyword.isEmpty()) return emptyList()

        val sessionById: Map<String, String> = sessions.associate { it.id to it.title }
        val personaById: Map<String, String> = personas.associate { it.id to it.name }

        return messages
            .filter { message ->
                val text = message.text ?: return@filter false
                (message.isMine && text.isNotEmpty()) || text.contains(keyword, ignoreCase = true)
            }
            .sortedByDescending { it.timestamp }
            .take(MAX_RESULTS)
            .map { message ->
                val text = message.text.orEmpty()
                Hit(
                    sessionId = message.sessionId,
                    sessionTitle = sessionById[message.sessionId] ?: FALLBACK_SESSION_TITLE,
                    text = text,
                    speakerName = if (message.isMine) SELF_NAME else (personaById[message.senderId] ?: message.senderId),
                    timestamp = message.timestamp,
                    snippet = snippetOf(text, keyword),
                )
            }
    }

    /**
     * 生成命中片段：定位 text 中第一次忽略大小写命中 keyword 的位置，
     * 命中词用「」包住，前后各保留约 [CONTEXT_CHARS] 个字符，截断处以省略号标记；
     * 上下文不足时就近取到位；文本未命中关键词（仅本人消息可能如此）时返回完整文本。
     */
    private fun snippetOf(text: String, keyword: String): String {
        val hitStart = text.indexOf(keyword, ignoreCase = true)
        if (hitStart < 0) return text

        val hitEnd = hitStart + keyword.length
        val from = (hitStart - CONTEXT_CHARS).coerceAtLeast(0)
        val to = (hitEnd + CONTEXT_CHARS).coerceAtMost(text.length)

        return buildString {
            if (from > 0) append(ELLIPSIS)
            append(text, from, hitStart)
            append(OPEN).append(text, hitStart, hitEnd).append(CLOSE)
            append(text, hitEnd, to)
            if (to < text.length) append(ELLIPSIS)
        }
    }

    private const val MAX_RESULTS = 50
    private const val CONTEXT_CHARS = 12
    private const val ELLIPSIS = "…"
    private const val OPEN = "「"
    private const val CLOSE = "」"
    private const val SELF_NAME = "我"
    private const val FALLBACK_SESSION_TITLE = "未知会话"
}