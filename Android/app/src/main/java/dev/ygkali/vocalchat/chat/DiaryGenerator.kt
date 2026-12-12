package dev.ygkali.vocalchat.chat

import android.content.Context
import dev.ygkali.vocalchat.llm.LlmRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * M7b 秘密日记生成器（借鉴 MikuChat memory_service 思路）：
 * 以角色口吻、依据长期记忆 + 近期对话摘要，写一篇 200-400 字日记。
 * 优先本地 LLM（LlmRuntime）；失败回 null 由调用方提示。
 */
object DiaryGenerator {

    /** 结果回调（主线程）：成功给 entry，失败给错误信息。 */
    suspend fun generate(
        context: Context,
        personaId: String,
        personaName: String,
        personaPrompt: String?,
        memories: List<String>,
        recentTopics: String?,
        assistantMsgCount: Int,
    ): DiaryEntry? = withContext(Dispatchers.IO) {
        val dateStr = SimpleDateFormat("yyyy年M月d日", Locale.CHINA).format(Date())
        val memoryBlock = if (memories.isEmpty()) "（还没有记忆）"
        else memories.take(20).joinToString("\n") { "- $it" }

        val system = buildString {
            append("你是「$personaName」。")
            personaPrompt?.let { append(it) }
            append("\n现在请以你的口吻，写一篇只属于你和用户的私密日记。")
            append("要求：第一人称「我」称呼用户；温暖、生活化、有细节感；200-400 字。")
            append("只输出一个 JSON 对象：{\"title\":\"日记标题\",\"body\":\"日记正文\"}，不要输出其他任何内容。")
        }
        val user = buildString {
            append("今天是 $dateStr。\n")
            append("关于用户的记忆：\n$memoryBlock\n")
            recentTopics?.let { append("最近聊过的话题：$it\n") }
            append("请写今天的日记。")
        }

        val raw = LlmRuntime.chat(system, user, maxTokens = 700) ?: return@withContext null
        val cleaned = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val parsed = runCatching {
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            if (start < 0 || end <= start) error("no json")
            val o = JSONObject(cleaned.substring(start, end + 1))
            o.optString("title") to o.optString("body")
        }.getOrNull()

        val (title, body) = when {
            parsed != null && parsed.second.isNotBlank() ->
                parsed.first.ifBlank { "$dateStr 的日记" } to parsed.second
            else -> "$dateStr 的日记" to cleaned   // JSON 解析失败：整文当正文
        }
        if (body.isBlank()) return@withContext null

        val entry = DiaryEntry(
            id = DiaryStore.newId(),
            personaId = personaId,
            title = title,
            body = body,
            createdAt = System.currentTimeMillis(),
            baseMsgCount = assistantMsgCount,
        )
        DiaryStore.add(context, entry)
        entry
    }
}
