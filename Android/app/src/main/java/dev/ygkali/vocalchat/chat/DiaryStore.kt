package dev.ygkali.vocalchat.chat

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * M7b 秘密日记：每角色（personaId）一份日记列表，JSON 落 filesDir/diary/。
 * 解锁规则（借鉴 MikuChat 好感度解锁的简化版）：
 *  - 列表按创建时间倒序，最新 3 篇始终可读；
 *  - 更早的日记需「该篇写完之后，角色又新增说 >= 10 句话」才解锁
 *    （unlockProgress = 当前 assistant 消息数 - baseMsgCount）。
 */
data class DiaryEntry(
    val id: String,
    val personaId: String,
    val title: String,
    val body: String,
    val createdAt: Long,      // epoch ms
    val baseMsgCount: Int,    // 写这篇时的角色累计发言数基线
)

object DiaryStore {
    private const val UNLOCK_SENTENCES = 10
    private const val ALWAYS_VISIBLE = 3

    private fun fileFor(context: Context, personaId: String): File =
        File(File(context.filesDir, "diary").apply { mkdirs() }, "$personaId.json")

    fun load(context: Context, personaId: String): List<DiaryEntry> = synchronized(this) {
        val f = fileFor(context, personaId)
        if (!f.exists()) return emptyList()
        runCatching {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                DiaryEntry(
                    id = o.getString("id"),
                    personaId = o.getString("personaId"),
                    title = o.optString("title", ""),
                    body = o.optString("body", ""),
                    createdAt = o.getLong("createdAt"),
                    baseMsgCount = o.optInt("baseMsgCount", 0),
                )
            }
        }.getOrDefault(emptyList()).sortedByDescending { it.createdAt }
    }

    fun add(context: Context, entry: DiaryEntry): List<DiaryEntry> = synchronized(this) {
        val current = load(context, entry.personaId)
        val all = (current + entry).sortedByDescending { it.createdAt }
        val arr = JSONArray()
        all.forEach { e ->
            arr.put(JSONObject().apply {
                put("id", e.id); put("personaId", e.personaId)
                put("title", e.title); put("body", e.body)
                put("createdAt", e.createdAt); put("baseMsgCount", e.baseMsgCount)
            })
        }
        fileFor(context, entry.personaId).writeText(arr.toString())
        all
    }

    fun remove(context: Context, personaId: String, diaryId: String): List<DiaryEntry> = synchronized(this) {
        val all = load(context, personaId).filterNot { it.id == diaryId }
        val arr = JSONArray()
        all.forEach { e ->
            arr.put(JSONObject().apply {
                put("id", e.id); put("personaId", e.personaId)
                put("title", e.title); put("body", e.body)
                put("createdAt", e.createdAt); put("baseMsgCount", e.baseMsgCount)
            })
        }
        fileFor(context, personaId).writeText(arr.toString())
        all
    }

    /** 列表位置 index（0=最新）：前 ALWAYS_VISIBLE 篇始终可读；其余需发言增量达标。 */
    fun isUnlocked(entries: List<DiaryEntry>, index: Int, entry: DiaryEntry, currentAssistantCount: Int): Boolean =
        index < ALWAYS_VISIBLE || (currentAssistantCount - entry.baseMsgCount) >= UNLOCK_SENTENCES

    /** 距解锁还差几句（用于锁定态文案）。 */
    fun sentencesUntilUnlock(entry: DiaryEntry, currentAssistantCount: Int): Int =
        (UNLOCK_SENTENCES - (currentAssistantCount - entry.baseMsgCount)).coerceAtLeast(1)

    fun newId(): String = "d" + UUID.randomUUID().toString().take(12)
}
