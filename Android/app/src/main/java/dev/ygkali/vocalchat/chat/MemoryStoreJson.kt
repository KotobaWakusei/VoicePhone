package dev.ygkali.vocalchat.chat

import android.app.Application
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * M5 长期记忆存储的 JSON 文件实现（任务 B）。
 *
 * 每个角色一份文件：files/memories/<personaId>.json，
 * 内容为 JSON 数组，元素字段：id / text / timestamp(epoch ms)。
 * 所有读写走同一把锁（synchronized）；add 按 text 完全相同去重（重复不追加，返回原列表）。
 */
class MemoryStoreJson(private val app: Application) : MemoryStore {

    private val lock = Any()

    private fun fileFor(personaId: String): File =
        File(File(app.filesDir, "memories").apply { mkdirs() }, "$personaId.json")

    /** 无锁版读取：仅供已被锁保护的内部方法复用。 */
    private fun loadLocked(personaId: String): List<MemoryEntry> {
        val f = fileFor(personaId)
        if (!f.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                MemoryEntry(
                    id = o.getString("id"),
                    text = o.getString("text"),
                    timestamp = o.getLong("timestamp"),
                    // M9c：旧 JSON 无 keywords 字段 → 空列表（常驻记忆），向后兼容
                    keywords = o.optJSONArray("keywords")?.let { ka ->
                        (0 until ka.length()).map { ka.optString(it) }.filter { it.isNotBlank() }
                    } ?: emptyList(),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun saveLocked(personaId: String, entries: List<MemoryEntry>) {
        val arr = JSONArray()
        entries.forEach { e ->
            val o = JSONObject()
                .put("id", e.id)
                .put("text", e.text)
                .put("timestamp", e.timestamp)
            if (e.keywords.isNotEmpty()) {
                o.put("keywords", JSONArray(e.keywords))
            }
            arr.put(o)
        }
        fileFor(personaId).writeText(arr.toString())
    }

    override fun load(personaId: String): List<MemoryEntry> = synchronized(lock) {
        loadLocked(personaId)
    }

    override fun add(personaId: String, text: String): List<MemoryEntry> =
        add(personaId, text, emptyList())

    override fun add(personaId: String, text: String, keywords: List<String>): List<MemoryEntry> =
        synchronized(lock) {
            val current = loadLocked(personaId)
            if (current.any { it.text == text }) {
                current // 去重：完全相同的文本不追加，返回原列表
            } else {
                val next = current + MemoryEntry(
                    id = "m" + System.currentTimeMillis() + "-" + (0..999).random(),
                    text = text,
                    timestamp = System.currentTimeMillis(),
                    keywords = keywords.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
                )
                saveLocked(personaId, next)
                next
            }
        }

    override fun remove(personaId: String, memoryId: String) {
        synchronized(lock) {
            val current = loadLocked(personaId)
            if (current.any { it.id == memoryId }) {
                saveLocked(personaId, current.filter { it.id != memoryId })
            }
        }
    }

    override fun clear(personaId: String) {
        synchronized(lock) {
            fileFor(personaId).delete()
        }
    }
}
